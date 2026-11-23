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
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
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
    private static final String CALLBACK = MIXIN + "injection/callback/";
    private static final int MIN_API = 28;

    private Compiler() { }

    public static void compile(File program, File classpath, File androidJar, File desugar,
                               File[] mods, String[][] configs, OutputStream dex) throws Exception {
        Map<String, byte[]> game = new TreeMap<>();
        Map<String, byte[]> helpers = new TreeMap<>();
        Map<String, byte[]> resources = new TreeMap<>();
        Map<String, Set<String>> targets = new TreeMap<>();
        Set<String> parentNames = new HashSet<>();
        Set<String> mixinPackages = new HashSet<>();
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
                    Set<String> packages = new HashSet<>();
                    for (String filename : configs[i]) {
                        byte[] config = read(mod, mod.getEntry(filename));
                        if (resources.put(filename, config) != null) throw bad("Duplicate Mixin config: " + filename);
                        JSONObject json = new JSONObject(new String(config, StandardCharsets.UTF_8));
                        String pkg = json.getString("package");
                        String packagePath = pkg.replace('.', '/') + "/";
                        for (String used : mixinPackages) {
                            if (used.startsWith(packagePath) || packagePath.startsWith(used)) throw bad("Overlapping Mixin packages: " + pkg);
                        }
                        mixinPackages.add(packagePath);
                        packages.add(packagePath);
                        JSONArray list = json.getJSONArray("mixins");
                        for (int j = 0; j < list.length(); j++) {
                            String name = (pkg + "." + list.getString(j)).replace('.', '/');
                            byte[] bytes = owned.get(name);
                            if (bytes == null || !mixins.add(name)) throw bad("Missing or repeated Mixin: " + name);
                            allMixins.add(name);
                            Set<String> declared = targets(parse(bytes), game);
                            for (String target : declared) {
                                targets.computeIfAbsent(target, ignored -> new HashSet<>()).add(name.replace('/', '.'));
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
                        if (!mixins.contains(name)) {
                            for (String pkg : packages) {
                                if (name.startsWith(pkg)) throw bad("Only declared Mixin classes may use Mixin packages: " + name);
                            }
                            if (mixin(parse(cls.getValue())) != null) throw bad("Undeclared Mixin: " + name);
                        }
                    }
                }
            }
            for (String helper : helpers.keySet()) if (!allMixins.contains(helper)) {
                for (String pkg : mixinPackages) {
                    if (helper.startsWith(pkg)) throw bad("Helper in a declared Mixin package: " + helper);
                }
            }
            Map<String, byte[]> classes = new HashMap<>(game);
            classes.putAll(helpers);
            OfflineService.classes = classes;
            OfflineService.resources = resources;
            OfflineService.classpath = parent;
            OfflineService.platform = library;
            try {
                if (targets.isEmpty()) throw bad("No Mixin targets");
                MixinBootstrap.init();
                MixinEnvironment env = MixinEnvironment.getDefaultEnvironment().setSide(MixinEnvironment.Side.CLIENT);
                env.setOption(MixinEnvironment.Option.DISABLE_REFMAP, true);
                IMixinTransformer transformer = ((OfflineService) MixinService.getService()).transformer();
                for (String[] set : configs) for (String config : set) Mixins.addConfiguration(config);
                for (Map.Entry<String, Set<String>> entry : targets.entrySet()) {
                    String name = entry.getKey();
                    String dotted = name.replace('/', '.');
                    byte[] base = game.get(name);
                    byte[] woven = transformer.transformClass(env, dotted, base);
                    if (woven == base) throw bad("No Mixins applied to " + dotted);
                    ClassNode node = parse(woven);
                    // Require a merged implementation from each declared Mixin; a silently skipped
                    // target, optional injection, or an unsupported accessor-only config is an error.
                    Set<String> merged = new HashSet<>();
                    node.methods.forEach(method -> {
                        AnnotationNode ann = annotation(method.visibleAnnotations, "L" + MIXIN + "transformer/meta/MixinMerged;");
                        if (ann != null) merged.add((String) value(ann, "mixin"));
                    });
                    if (!merged.equals(entry.getValue())) throw bad("Unexpected Mixin implementations in " + dotted
                            + ": expected " + entry.getValue() + ", merged " + merged);
                    game.put(name, portable(node));
                }
                if (Mixins.getUnvisitedCount() != 0) throw bad("Mixin configuration was not applied");
            } finally {
                OfflineService.classes = null;
                OfflineService.resources = null;
                OfflineService.classpath = null;
                OfflineService.platform = null;
            }
        }
        helpers.keySet().removeAll(allMixins);
        for (Map.Entry<String, byte[]> helper : helpers.entrySet()) game.put(helper.getKey(), portable(parse(helper.getValue())));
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

    private static Set<String> targets(ClassNode cls, Map<String, byte[]> game) throws IOException {
        AnnotationNode mixin = mixin(cls);
        if (mixin == null) throw bad("Missing @Mixin on " + cls.name);
        Set<String> result = new HashSet<>();
        Object classes = value(mixin, "value"), names = value(mixin, "targets");
        if (classes instanceof List<?>) for (Object t : (List<?>) classes) result.add(((Type) t).getInternalName());
        if (names instanceof List<?>) for (Object t : (List<?>) names) result.add(((String) t).replace('.', '/'));
        if (result.isEmpty()) throw bad("Mixin declares no targets: " + cls.name);
        if (annotation(cls.visibleAnnotations, "L" + MIXIN + "Pseudo;") != null
                || annotation(cls.invisibleAnnotations, "L" + MIXIN + "Pseudo;") != null) throw bad("@Pseudo is unsupported");
        for (String target : result) {
            if ((!target.startsWith(GAME) && !target.startsWith(WATABOU)) || target.startsWith(GAME + "android/")
                    || !game.containsKey(target)) throw bad("Unsupported or missing pinned target: " + target);
        }
        for (org.objectweb.asm.tree.MethodNode method : cls.methods) {
            for (List<AnnotationNode> list : java.util.Arrays.asList(method.visibleAnnotations, method.invisibleAnnotations)) {
                if (list == null) continue;
                for (AnnotationNode ann : list) {
                    if (ann.desc.startsWith("L" + MIXIN + "injection/") && Integer.valueOf(0).equals(value(ann, "require"))) {
                        throw bad("Optional injectors are unsupported: " + cls.name + '.' + method.name);
                    }
                }
            }
        }
        return result;
    }

    private static boolean reserved(String name) {
        return name.startsWith(GAME) || name.startsWith(WATABOU) || name.startsWith("dev/spdmaker/")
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
            if (reader.readShort(6) > Opcodes.V11 || reader.readShort(4) != 0
                    || !(reader.getClassName() + ".class").equals(name)
                    || dest.put(reader.getClassName(), bytes) != null) throw bad("Unsupported or repeated class: " + name);
        }
    }

    private static byte[] read(ZipFile jar, ZipEntry entry) throws IOException {
        if (entry == null || entry.getSize() < 0 || entry.getSize() > 2 * 1024 * 1024) throw bad("Invalid class/config size");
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
