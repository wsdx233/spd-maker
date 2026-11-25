package dev.spdmaker.android.compiler;

import com.android.tools.r8.ByteDataView;
import com.android.tools.r8.CompilationMode;
import com.android.tools.r8.D8;
import com.android.tools.r8.D8Command;
import com.android.tools.r8.DexIndexedConsumer;
import com.android.tools.r8.DiagnosticsHandler;
import com.android.tools.r8.origin.Origin;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.json.JSONArray;
import org.json.JSONObject;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;
import org.objectweb.asm.commons.SimpleRemapper;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.service.MixinService;

/** Isolated offline transformer. This class and its dependencies are not in the game loader. */
public final class Compiler {
    private static final String MIXIN = "org/spongepowered/asm/mixin/";
    private static final String GAME = "com/shatteredpixel/shatteredpixeldungeon/";
    private static final String WATABOU = "com/watabou/";
    private static final String SPD = "dev/spdmaker/";
    private static final String COMPILER = SPD + "android/compiler/";
    private static final String CALLBACK = MIXIN + "injection/callback/";
    private static final int MIN_API = 28;

    private Compiler() { }

    public static void compile(File program, File classpath, File androidJar, File desugar,
                               File[] mods, String[][] configs, OutputStream dex) throws Exception {
        Map<String, byte[]> game = new TreeMap<>();
        Map<String, byte[]> helpers = new TreeMap<>();
        Map<String, byte[]> resources = new TreeMap<>();
        List<String> configNames = new ArrayList<>();
        Map<String, Set<String>> targets = new TreeMap<>();
        Set<String> absent = new HashSet<>();
        Set<String> applyingMixins = new HashSet<>();
        Set<String> accessorMixins = new TreeSet<>();
        Set<String> parentNames = new HashSet<>();
        Set<String> allMixins = new HashSet<>();
        try (ZipFile library = new ZipFile(androidJar); ZipFile parent = new ZipFile(classpath)) {
            byte[] index = read(parent, parent.getEntry("spd-parent-classes.txt"));
            java.util.Collections.addAll(parentNames, new String(index, StandardCharsets.UTF_8).split("\n"));
            try (ZipFile base = new ZipFile(program)) { readClasses(base, game); }
            for (int i = 0; i < mods.length; i++) {
                try (ZipFile mod = new ZipFile(mods[i])) {
                    Map<String, byte[]> owned = new TreeMap<>();
                    readClasses(mod, owned);
                    Set<String> mixins = new HashSet<>();
                    for (String filename : configs[i]) {
                        byte[] config = read(mod, mod.getEntry(filename), 65536);
                        String configName = "spd-tier3/" + i + "/" + filename;
                        configNames.add(configName);
                        resources.put(configName, config);
                        JSONObject json = new JSONObject(new String(config, StandardCharsets.UTF_8));
                        String pkg = json.getString("package");
                        JSONArray list = json.getJSONArray("mixins");
                        for (int j = 0; j < list.length(); j++) {
                            String relativeName = list.getString(j);
                            String name = (pkg + "." + relativeName).replace('.', '/');
                            byte[] bytes = owned.get(name);
                            if (bytes == null || !mixins.add(name)) throw bad("Missing or repeated Mixin: " + name);
                            if (!allMixins.add(name)) throw bad("Duplicate Mixin: " + name);
                            ClassNode node = parse(bytes);
                            Set<String> declared = targets(node, game, parentNames, library, absent);
                            // The Mixin audit SPI reports "config:relativeMixinName".
                            for (String target : declared) {
                                targets.computeIfAbsent(target, key -> new HashSet<>()).add(configName + ':' + relativeName);
                            }
                            if (!declared.isEmpty()) {
                                applyingMixins.add(name);
                                if (isAccessorInterface(node)) accessorMixins.add(name);
                            }
                        }
                    }
                    for (Map.Entry<String, byte[]> cls : owned.entrySet()) {
                        String name = cls.getKey();
                        if (game.containsKey(name) || parentNames.contains(name + ".class")
                                || library.getEntry(name + ".class") != null || reserved(name)
                                || helpers.put(name, cls.getValue()) != null) {
                            throw bad("Duplicate or reserved class: " + name);
                        }
                        if (!mixins.contains(name) && mixin(parse(cls.getValue())) != null) throw bad("Undeclared Mixin: " + name);
                    }
                }
            }
            for (String target : absent) if (helpers.containsKey(target)) throw bad("Target is not part of the pinned kernel: " + target);
            Map<String, byte[]> classes = new HashMap<>(game);
            classes.putAll(helpers);
            OfflineService.classes = classes;
            OfflineService.resources = resources;
            OfflineService.classpath = parent;
            OfflineService.platform = library;
            try {
                MixinBootstrap.init();
                MixinEnvironment env = MixinEnvironment.getDefaultEnvironment().setSide(MixinEnvironment.Side.CLIENT);
                env.setOption(MixinEnvironment.Option.DISABLE_REFMAP, true);
                OfflineService service = (OfflineService) MixinService.getService();
                IMixinTransformer transformer = service.transformer();
                for (String config : configNames) {
                    int before = Mixins.getUnvisitedCount();
                    Mixins.addConfiguration(config);
                    if (Mixins.getUnvisitedCount() != before + 1) throw bad("Mixin configuration could not be registered: " + config);
                }
                // Even a set containing only absent @Pseudo targets must reach config selection.
                if (targets.isEmpty()) targets.put(game.keySet().iterator().next(), java.util.Collections.emptySet());
                Map<String, ClassNode> wovenClasses = new TreeMap<>();
                for (Map.Entry<String, Set<String>> target : targets.entrySet()) {
                    String name = target.getKey();
                    String dotted = name.replace('/', '.');
                    ClassNode node = parse(game.get(name));
                    service.appliedMixins.clear();
                    if (transformer.transformClass(env, dotted, node)) wovenClasses.put(name, node);
                    if (!service.appliedMixins.equals(target.getValue())) throw bad("Not all declared Mixins applied to " + dotted
                            + " (expected " + target.getValue() + ", applied " + service.appliedMixins + ")");
                }
                // Mixin's accessor postprocessor rewrites static interface proxies after
                // their implementations have been conformed and merged into the targets.
                for (String accessor : accessorMixins) {
                    ClassNode node = parse(helpers.get(accessor));
                    transformer.transformClass(env, accessor.replace('/', '.'), node);
                    wovenClasses.put(accessor, node);
                }
                for (String mixin : applyingMixins) {
                    ClassNode owner = parse(helpers.get(mixin));
                    for (org.objectweb.asm.tree.InnerClassNode inner : owner.innerClasses) {
                        byte[] bytes = helpers.get(inner.name);
                        if (bytes == null || !inner.name.startsWith(mixin + '$') || allMixins.contains(inner.name)) continue;
                        ClassNode node = parse(bytes);
                        if ((node.access & Opcodes.ACC_SYNTHETIC) != 0 && node.fields.stream().noneMatch(field -> field.name.startsWith("this$"))) {
                            // Mixin may reference the original synthetic class (e.g. an enum switch map).
                            if (transformer.transformClass(env, inner.name.replace('/', '.'), node)) {
                                if (!accessorMixins.contains(mixin)) node.nestHostClass = null;
                                wovenClasses.put(inner.name, node);
                            }
                        }
                    }
                }
                materializeSyntheticClasses(transformer, env, wovenClasses, classes);
                amendNestHosts(wovenClasses, game);
                for (ClassNode node : wovenClasses.values()) game.put(node.name, portable(node));
                if (Mixins.getUnvisitedCount() != 0) throw bad("Mixin configuration was not applied");
            } finally {
                OfflineService.classes = null;
                OfflineService.resources = null;
                OfflineService.classpath = null;
                OfflineService.platform = null;
            }
        }
        helpers.keySet().removeAll(allMixins);
        for (Map.Entry<String, byte[]> helper : helpers.entrySet()) {
            if (!game.containsKey(helper.getKey())) {
                ClassNode node = parse(helper.getValue());
                if (allMixins.contains(node.nestHostClass) && !accessorMixins.contains(node.nestHostClass)) node.nestHostClass = null;
                game.put(helper.getKey(), portable(node));
            }
        }
        D8Command.Builder command = D8Command.builder().setMode(CompilationMode.DEBUG).setMinApiLevel(MIN_API)
                .addLibraryFiles(androidJar.toPath()).addClasspathFiles(classpath.toPath())
                .addDesugaredLibraryConfiguration(new String(Files.readAllBytes(desugar.toPath()), StandardCharsets.UTF_8));
        for (byte[] bytes : game.values()) command.addClassProgramData(bytes, Origin.unknown());
        // D8 writes DEX bytes directly to the caller's already-read-only file descriptor.
        try (ZipOutputStream output = new ZipOutputStream(dex)) {
            DexOutput writer = new DexOutput(output);
            ExecutorService worker = Executors.newFixedThreadPool(Math.min(2, Runtime.getRuntime().availableProcessors()));
            try { D8.run(command.setProgramConsumer(writer).build(), worker); }
            finally { worker.shutdownNow(); }
            if (writer.failure != null) throw writer.failure;
            if (writer.indexes.isEmpty() || !writer.indexes.contains(0)) throw bad("D8 produced no primary DEX");
            writeResources(mods, output);
        }
    }

    private static final class DexOutput implements DexIndexedConsumer {
        final ZipOutputStream out;
        final Set<Integer> indexes = new HashSet<>();
        IOException failure;
        DexOutput(ZipOutputStream out) { this.out = out; }
        @Override public synchronized void accept(int index, ByteDataView bytes, Set<String> names, DiagnosticsHandler handler) {
            if (failure != null) return;
            try {
                if (!indexes.add(index)) throw bad("Duplicate DEX output index");
                out.putNextEntry(new ZipEntry(index == 0 ? "classes.dex" : "classes" + (index + 1) + ".dex"));
                out.write(bytes.getBuffer(), bytes.getOffset(), bytes.getLength());
                out.closeEntry();
            } catch (IOException ex) { failure = ex; }
        }
        @Override public void finished(DiagnosticsHandler handler) { }
    }

    private static Set<String> targets(ClassNode cls, Map<String, byte[]> game, Set<String> parents, ZipFile platform,
                                       Set<String> absent) throws IOException {
        AnnotationNode mixin = mixin(cls);
        if (mixin == null) throw bad("Missing @Mixin on " + cls.name);
        Set<String> result = new HashSet<>();
        Object classes = value(mixin, "value"), names = value(mixin, "targets");
        if (classes instanceof List<?>) for (Object t : (List<?>) classes) result.add(((Type) t).getInternalName());
        if (names instanceof List<?>) for (Object t : (List<?>) names) result.add(((String) t).replace('.', '/'));
        if (result.isEmpty()) throw bad("Mixin declares no targets: " + cls.name);
        String pseudo = "L" + MIXIN + "Pseudo;";
        boolean optional = annotation(cls.visibleAnnotations, pseudo) != null || annotation(cls.invisibleAnnotations, pseudo) != null;
        Set<String> pinned = new HashSet<>();
        for (String target : result) {
            if (game.containsKey(target)) {
                if ((target.startsWith(GAME) || target.startsWith(WATABOU) || target.startsWith(SPD)) && !target.startsWith(COMPILER)) {
                    pinned.add(target);
                    continue;
                }
            } else if (optional && !target.startsWith(COMPILER) && !parents.contains(target + ".class")
                    && platform.getEntry(target + ".class") == null) {
                absent.add(target);
                continue;
            }
            throw bad("Unsupported or missing pinned target: " + target);
        }
        return pinned;
    }

    private static boolean isAccessorInterface(ClassNode node) {
        if ((node.access & Opcodes.ACC_INTERFACE) == 0) return false;
        return node.methods.stream().filter(method -> !method.name.equals("<clinit>") && (method.access & Opcodes.ACC_SYNTHETIC) == 0)
                .allMatch(method -> annotation(method.visibleAnnotations, "L" + MIXIN + "gen/Accessor;") != null
                        || annotation(method.visibleAnnotations, "L" + MIXIN + "gen/Invoker;") != null);
    }

    private static void materializeSyntheticClasses(IMixinTransformer transformer, MixinEnvironment env,
                                                    Map<String, ClassNode> woven, Map<String, byte[]> classes) throws IOException {
        List<ClassNode> pending = new ArrayList<>(woven.values());
        Set<String> references = new TreeSet<>();
        for (int i = 0; i < pending.size(); i++) {
            pending.get(i).accept(new ClassRemapper(new ClassWriter(0), new Remapper() {
                @Override public String map(String name) {
                    if (name != null && !woven.containsKey(name)
                            && transformer.getExtensions().getSyntheticClassRegistry().findSyntheticClass(name) != null) references.add(name);
                    return name;
                }
            }));
            for (String name : references) {
                if (classes.containsKey(name)) throw bad("Duplicate generated Mixin class: " + name);
                byte[] bytes = transformer.generateClass(env, name.replace('/', '.'));
                if (bytes == null) throw bad("Cannot generate Mixin class: " + name);
                ClassNode generated = parse(bytes);
                pending.add(generated);
                woven.put(name, generated);
            }
            references.clear();
        }
    }

    private static void amendNestHosts(Map<String, ClassNode> woven, Map<String, byte[]> pinned) {
        for (ClassNode member : new ArrayList<>(woven.values())) {
            String hostName = member.nestHostClass;
            if (hostName == null || !pinned.containsKey(hostName)) continue;
            // Mixin's live coprocessor would revisit the nest host when the
            // JVM loads it; an offline build may have already woven that host.
            ClassNode host = woven.computeIfAbsent(hostName, name -> parse(pinned.get(name)));
            if (host.nestMembers == null) host.nestMembers = new ArrayList<>();
            if (!host.nestMembers.contains(member.name)) host.nestMembers.add(member.name);
            host.version = Math.max(host.version, Opcodes.V11);
        }
    }

    private static void writeResources(File[] mods, ZipOutputStream output) throws IOException {
        Set<String> written = new HashSet<>();
        byte[] buffer = new byte[32768];
        for (File file : mods) try (ZipFile zip = new ZipFile(file)) {
            for (Enumeration<? extends ZipEntry> entries = zip.entries(); entries.hasMoreElements();) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (entry.isDirectory() || name.endsWith(".class") || name.matches("classes[0-9]*\\.dex")) continue;
                // The game loader offers a deterministic first match, while each sealed
                // input preserves every resource for the mod-scoped ResourceSource.
                if (!written.add(name)) continue;
                output.putNextEntry(new ZipEntry(name));
                try (InputStream in = zip.getInputStream(entry)) {
                    int count;
                    while ((count = in.read(buffer)) != -1) output.write(buffer, 0, count);
                }
                output.closeEntry();
            }
        }
    }

    private static boolean reserved(String name) {
        return name.startsWith(GAME) || name.startsWith(WATABOU) || name.startsWith(COMPILER)
                || name.startsWith("java/") || name.startsWith("javax/") || name.startsWith("android/")
                || name.startsWith("dalvik/") || name.startsWith("j$/") || name.startsWith("sun/")
                || name.startsWith("org/spongepowered/") || name.startsWith("org/objectweb/asm/")
                || name.startsWith("com/android/") || name.startsWith("net/fabricmc/");
    }

    private static ClassNode parse(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        return node;
    }

    private static AnnotationNode mixin(ClassNode cls) {
        AnnotationNode found = annotation(cls.invisibleAnnotations, "L" + MIXIN + "Mixin;");
        return found != null ? found : annotation(cls.visibleAnnotations, "L" + MIXIN + "Mixin;");
    }

    private static AnnotationNode annotation(List<AnnotationNode> annotations, String descriptor) {
        if (annotations != null) for (AnnotationNode ann : annotations) if (descriptor.equals(ann.desc)) return ann;
        return null;
    }

    private static Object value(AnnotationNode ann, String key) {
        if (ann.values != null) for (int i = 0; i < ann.values.size(); i += 2) {
            if (key.equals(ann.values.get(i))) return ann.values.get(i + 1);
        }
        return null;
    }

    private static byte[] portable(ClassNode cls) throws IOException {
        strip(cls.visibleAnnotations);
        strip(cls.invisibleAnnotations);
        cls.fields.forEach(field -> { strip(field.visibleAnnotations); strip(field.invisibleAnnotations); });
        cls.methods.forEach(method -> { strip(method.visibleAnnotations); strip(method.invisibleAnnotations); });
        Map<String, String> callbacks = new HashMap<>();
        for (String name : new String[]{"CallbackInfo", "CallbackInfoReturnable", "Cancellable", "CancellationException"}) {
            callbacks.put(CALLBACK + name, "dev/spdmaker/android/callback/" + name);
        }
        ClassWriter writer = new ClassWriter(0);
        cls.accept(new ClassRemapper(writer, new SimpleRemapper(callbacks)));
        byte[] result = writer.toByteArray();
        String pool = new String(result, StandardCharsets.ISO_8859_1);
        if (pool.contains("org/spongepowered/") || pool.contains("org/objectweb/asm/")
                || pool.contains("net/fabricmc/") || pool.contains("com/llamalad7/mixinextras/")) {
            throw bad("Class still requires a desktop transformer: " + cls.name);
        }
        return result;
    }

    private static void strip(List<AnnotationNode> annotations) {
        if (annotations != null) annotations.removeIf(a -> a.desc.startsWith("L" + MIXIN));
    }

    private static void readClasses(ZipFile jar, Map<String, byte[]> dest) throws IOException {
        for (Enumeration<? extends ZipEntry> entries = jar.entries(); entries.hasMoreElements();) {
            ZipEntry entry = entries.nextElement();
            String name = entry.getName();
            if (entry.isDirectory() || !name.endsWith(".class")) continue;
            byte[] bytes = read(jar, entry);
            ClassReader reader = new ClassReader(bytes);
            if (reader.readShort(6) > Opcodes.V17 || reader.readShort(4) != 0
                    || !(reader.getClassName() + ".class").equals(name)
                    || dest.put(reader.getClassName(), bytes) != null) throw bad("Unsupported or repeated class: " + name);
        }
    }

    private static byte[] read(ZipFile jar, ZipEntry entry) throws IOException { return read(jar, entry, 128 * 1024 * 1024); }

    private static byte[] read(ZipFile jar, ZipEntry entry, int limit) throws IOException {
        if (entry == null || entry.getSize() < 0 || entry.getSize() > limit) throw bad("Invalid class/config size");
        try (InputStream in = jar.getInputStream(entry); ByteArrayOutputStream out = new ByteArrayOutputStream((int) entry.getSize())) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) {
                if (out.size() + count > entry.getSize()) throw bad("Unexpected class/config size");
                out.write(buffer, 0, count);
            }
            if (out.size() != entry.getSize()) throw bad("Truncated class/config");
            return out.toByteArray();
        }
    }

    private static IOException bad(String message) { return new IOException(message); }
}
