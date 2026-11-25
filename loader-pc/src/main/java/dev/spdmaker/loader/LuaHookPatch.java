package dev.spdmaker.loader;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import net.fabricmc.loader.impl.game.patch.GamePatch;
import net.fabricmc.loader.impl.launch.FabricLauncher;
import net.fabricmc.loader.impl.lib.gson.JsonReader;
import net.fabricmc.loader.impl.lib.gson.JsonToken;
import net.fabricmc.loader.impl.util.log.Log;
import net.fabricmc.loader.impl.util.log.LogCategory;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.CodeSizeEvaluator;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

/** Adds opt-in, startup-only dispatch sites; Lua code is never loaded in the provider. */
final class LuaHookPatch extends GamePatch implements Opcodes {
    private static final int MAX_MANIFEST_BYTES = 8 * 1024 * 1024;
    private static final long MAX_LUA_BYTES = 16 * 1024 * 1024;
    private static final long MAX_PACK_BYTES = 128 * 1024 * 1024;
    private static final int MAX_PATH_DEPTH = 32;
    private static final String METADATA = "spd.mod.json";
    private static final String GAME_PACKAGE = "com.shatteredpixel.shatteredpixeldungeon.";
    private static final String IDENTIFIER = "[A-Za-z_$][A-Za-z0-9_$]*";
    private static final Pattern BINARY_NAME = Pattern.compile(IDENTIFIER + "(?:\\." + IDENTIFIER + ")++");
    private static final Pattern INTERNAL_NAME = Pattern.compile(IDENTIFIER + "(?:/" + IDENTIFIER + ")*+");
    private static final Pattern METHOD_NAME = Pattern.compile(IDENTIFIER);
    private static final Pattern MOD_ID = Pattern.compile("[a-z][a-z0-9_-]*");
    private static final Pattern HOOK_KEY = Pattern.compile("[a-z][a-z0-9_.-]*");
    private static final String OBJECT_ARRAY = "[Ljava/lang/Object;";
    private static final String DISPATCHER = "dev/spdmaker/lua/LuaMods";
    private static final String DISPATCH_DESC = "(Ljava/lang/String;Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;";

    private final Path mods;

    LuaHookPatch(Path mods) {
        this.mods = mods;
    }

    @Override
    public void process(FabricLauncher launcher, Function<String, ClassNode> source, Consumer<ClassNode> emit) {
        Map<String, List<Hook>> byClass = new TreeMap<>();
        for (Manifest manifest : scan().values()) {
            for (Hook hook : manifest.hooks) {
                if (!hook.valid()) {
                    reject(hook, "invalid or unsafe class, method or descriptor");
                    continue;
                }
                byClass.computeIfAbsent(hook.owner.replace('.', '/'), ignored -> new ArrayList<>()).add(hook);
            }
        }
        byClass.forEach((name, hooks) -> {
            // Fabric caches earlier GamePatch nodes by ClassNode.name (internal name).
            // Dotted lookup would read vanilla bytes again and replace the Hero patch.
            ClassNode node = source.apply(name);
            if (node == null || !name.equals(node.name) || (node.access & ACC_SYNTHETIC) != 0) {
                hooks.forEach(hook -> reject(hook, "target is not a game class in the desktop jar"));
                return;
            }
            hooks.sort(Comparator.comparing(hook -> hook.id));
            Map<MethodNode, List<String>> byMethod = new LinkedHashMap<>();
            for (Hook hook : hooks) {
                MethodNode target = node.methods.stream()
                        .filter(method -> hook.method.equals(method.name) && hook.descriptor.equals(method.desc))
                        .findFirst().orElse(null);
                if (target == null || (target.access & (ACC_ABSTRACT | ACC_NATIVE | ACC_BRIDGE
                        | ACC_SYNTHETIC | ACC_SYNCHRONIZED)) != 0) {
                    reject(hook, "target is not a declared, concrete, non-synthetic, unsynchronized method");
                } else {
                    byMethod.computeIfAbsent(target, ignored -> new ArrayList<>()).add(hook.id);
                }
            }
            boolean changed = false;
            for (Map.Entry<MethodNode, List<String>> entry : byMethod.entrySet()) {
                MethodNode method = entry.getKey();
                if (weave(node.name, method, entry.getValue())) {
                    changed = true;
                } else {
                    Log.warn(LogCategory.GAME_PATCH, "Skipping Lua hooks %s: no normal return or JVM method limit in %s.%s%s",
                            entry.getValue(), node.name, method.name, method.desc);
                }
            }
            if (changed) emit.accept(node);
        });
    }

    private Map<String, Manifest> scan() {
        Map<String, Manifest> manifests = new TreeMap<>();
        Set<String> duplicates = new HashSet<>();
        if (!Files.isDirectory(mods)) return manifests;
        List<Path> packages;
        try (Stream<Path> children = Files.list(mods)) {
            packages = children.filter(path -> !path.getFileName().toString().startsWith("."))
                    .sorted().collect(Collectors.toList());
        } catch (IOException | UncheckedIOException e) {
            Log.warn(LogCategory.GAME_PATCH, "Cannot scan Lua hook manifests in " + mods, e);
            return manifests;
        }
        for (Path path : packages) {
            try {
                Manifest manifest = installedManifest(path);
                if (manifest != null && manifests.putIfAbsent(manifest.id, manifest) != null
                        && duplicates.add(manifest.id)) {
                    Log.warn(LogCategory.GAME_PATCH, "Ignoring hooks for duplicate Lua mod ID %s", manifest.id);
                }
            } catch (IOException | IllegalArgumentException | IllegalStateException e) {
                Log.warn(LogCategory.GAME_PATCH, "Ignoring Lua hooks in %s: %s", path, e.getMessage());
            }
        }
        duplicates.forEach(manifests::remove);
        return manifests;
    }

    private static Manifest installedManifest(Path path) throws IOException {
        BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
        if (attributes.isDirectory()) {
            Path dir = path.toRealPath();
            Path file = dir.resolve(METADATA);
            if (!Files.isRegularFile(file)) return null;
            try (InputStream input = Files.newInputStream(file)) {
                return readManifest(input, entry -> isLuaEntry(dir, entry));
            }
        }
        if (!attributes.isRegularFile() || !path.getFileName().toString().endsWith(".jar")) return null;
        if (attributes.size() > MAX_PACK_BYTES) throw new IOException("Lua JAR exceeds 128 MiB");
        try (ZipFile zip = new ZipFile(path.toFile())) {
            ZipEntry file = archiveFile(zip, METADATA);
            if (file == null) return null;
            try (InputStream input = zip.getInputStream(file)) {
                return readManifest(input, entry -> {
                    ZipEntry script = archiveFile(zip, entry);
                    return script != null && script.getSize() <= MAX_LUA_BYTES;
                });
            }
        }
    }

    private static ZipEntry archiveFile(ZipFile zip, String name) throws IOException {
        ZipEntry entry = zip.getEntry(name);
        if (entry == null || entry.isDirectory() || !name.equals(entry.getName())) return null;
        if (zip.stream().filter(file -> name.equals(file.getName())).limit(2).count() > 1) {
            throw new IOException("Duplicate JAR entry " + name);
        }
        return entry;
    }

    private interface EntryCheck {
        boolean check(String entry) throws IOException;
    }

    private static Manifest readManifest(InputStream input, EntryCheck entries) throws IOException {
        byte[] bytes = input.readNBytes(MAX_MANIFEST_BYTES + 1);
        if (bytes.length > MAX_MANIFEST_BYTES) throw new IOException("manifest exceeds 8 MiB");
        String id = null, entry = null, environment = null, platform = null, version = null;
        Map<String, Hook> hooks = new TreeMap<>();
        Set<String> fields = new HashSet<>();
        try (JsonReader json = new JsonReader(new InputStreamReader(new ByteArrayInputStream(bytes),
                StandardCharsets.UTF_8.newDecoder()))) {
            json.beginObject();
            while (json.hasNext()) {
                String field = json.nextName();
                if (!fields.add(field)) throw new IOException("duplicate manifest field " + field);
                switch (field) {
                    case "id": id = readString(json); break;
                    case "lua_entry": entry = readString(json); break;
                    case "environment": environment = readString(json); break;
                    case "platform": platform = readString(json); break;
                    case "version": version = readString(json); break;
                    case "lua_hooks": readHooks(json, hooks); break;
                    default: json.skipValue();
                }
            }
            json.endObject();
            if (json.peek() != JsonToken.END_DOCUMENT) throw new IOException("trailing manifest content");
        }
        if (!fields.contains("lua_entry")) return null;
        if ((!"client".equals(environment) && !"both".equals(environment))
                || (!"pc".equals(platform) && !"universal".equals(platform))) return null;
        if (id == null || id.length() > 64 || !MOD_ID.matcher(id).matches()) throw new IOException("invalid mod ID");
        if (version == null) throw new IOException("missing Lua mod version");
        if (!validEntryPath(entry) || !entries.check(entry)) {
            throw new IOException("lua_entry must name a .lua file in the mod package");
        }
        List<Hook> qualified = new ArrayList<>(hooks.size());
        for (Hook target : hooks.values()) {
            qualified.add(new Hook(id + ':' + target.key, target.key, target.owner, target.method, target.descriptor));
        }
        return new Manifest(id, qualified);
    }

    private static void readHooks(JsonReader json, Map<String, Hook> hooks) throws IOException {
        json.beginObject();
        while (json.hasNext()) {
            String key = json.nextName();
            if (!HOOK_KEY.matcher(key).matches()) throw new IOException("invalid Lua hook key " + key);
            String owner = null, method = null, descriptor = null;
            Set<String> fields = new HashSet<>();
            json.beginObject();
            while (json.hasNext()) {
                String field = json.nextName();
                if (!fields.add(field)) throw new IOException("duplicate Lua hook field " + field);
                switch (field) {
                    case "class": owner = readString(json); break;
                    case "method": method = readString(json); break;
                    case "descriptor": descriptor = readString(json); break;
                    default: throw new IOException("unexpected Lua hook field " + field);
                }
            }
            json.endObject();
            if (owner == null || method == null || descriptor == null) {
                throw new IOException("Lua hook " + key + " must specify class, method and descriptor strings");
            }
            Hook hook = new Hook(null, key, owner, method, descriptor);
            if (hooks.putIfAbsent(key, hook) != null) throw new IOException("duplicate Lua hook key " + key);
        }
        json.endObject();
    }

    private static String readString(JsonReader json) throws IOException {
        if (json.peek() == JsonToken.STRING) {
            String value = json.nextString();
            return value.trim().isEmpty() ? null : value;
        }
        json.skipValue();
        return null;
    }

    private static boolean validEntryPath(String entry) {
        if (entry == null || entry.length() > 1024 || !entry.endsWith(".lua") || entry.indexOf(':') >= 0
                || entry.indexOf('\\') >= 0 || entry.chars().anyMatch(Character::isISOControl)) return false;
        String[] parts = entry.split("/", -1);
        if (parts.length > MAX_PATH_DEPTH) return false;
        for (String part : parts) if (part.isEmpty() || part.startsWith(".")) return false;
        return true;
    }

    private static boolean isLuaEntry(Path dir, String entry) throws IOException {
        Set<Path> ancestors = new HashSet<>();
        ancestors.add(dir);
        String[] parts = entry.split("/");
        for (int i = 0; i + 1 < parts.length; i++) {
            dir = dir.resolve(parts[i]).toRealPath();
            if (!ancestors.add(dir)) throw new IOException("Cyclic Lua entry directory: " + dir);
            if (!Files.isDirectory(dir)) return false;
        }
        BasicFileAttributes script = Files.readAttributes(dir.resolve(parts[parts.length - 1]), BasicFileAttributes.class);
        return script.isRegularFile() && script.size() <= MAX_LUA_BYTES;
    }

    private static boolean validDescriptor(String descriptor) {
        if (descriptor == null || !descriptor.startsWith("(")) return false;
        int cursor = 1, slots = 0;
        while (cursor < descriptor.length() && descriptor.charAt(cursor) != ')') {
            char first = descriptor.charAt(cursor);
            slots += first == 'J' || first == 'D' ? 2 : 1;
            if (slots > 255 || (cursor = fieldEnd(descriptor, cursor)) < 0) return false;
        }
        if (++cursor >= descriptor.length()) return false;
        return descriptor.charAt(cursor) == 'V' ? cursor + 1 == descriptor.length()
                : fieldEnd(descriptor, cursor) == descriptor.length();
    }

    private static int fieldEnd(String descriptor, int start) {
        int cursor = start;
        while (cursor < descriptor.length() && descriptor.charAt(cursor) == '[') cursor++;
        if (cursor == descriptor.length() || cursor - start > 255) return -1;
        char type = descriptor.charAt(cursor++);
        if ("ZBCSIJFD".indexOf(type) >= 0) return cursor;
        if (type != 'L') return -1;
        int semi = descriptor.indexOf(';', cursor);
        return semi >= 0 && INTERNAL_NAME.matcher(descriptor).region(cursor, semi).matches() ? semi + 1 : -1;
    }

    private static boolean weave(String owner, MethodNode method, List<String> ids) {
        Type[] args = Type.getArgumentTypes(method.desc);
        Type result = Type.getReturnType(method.desc);
        int opcode = result.getOpcode(IRETURN);
        AbstractInsnNode[] insns = method.instructions.toArray();
        int returns = 0;
        for (AbstractInsnNode insn : insns) {
            if (insn.getOpcode() == opcode) returns++;
        }
        if (returns == 0 || method.maxLocals == 65535 || method.maxStack > 65532) return false;

        // Argument slots can be reassigned or recycled by vanilla code. Capture the actual
        // incoming values once, before any original instruction or exception region.
        int arraySlot = method.maxLocals;
        InsnList entry = new InsnList();
        entry.add(new LdcInsnNode(args.length));
        entry.add(new TypeInsnNode(ANEWARRAY, "java/lang/Object"));
        int slot = (method.access & ACC_STATIC) != 0 ? 0 : 1;
        for (int i = 0; i < args.length; i++) {
            Type arg = args[i];
            entry.add(new InsnNode(DUP));
            entry.add(new LdcInsnNode(i));
            entry.add(new VarInsnNode(arg.getOpcode(ILOAD), slot));
            if (primitive(arg)) box(entry, arg);
            entry.add(new InsnNode(AASTORE));
            slot += arg.getSize();
        }
        entry.add(new VarInsnNode(ASTORE, arraySlot));
        InsnList exit = dispatch(ids, result, opcode, arraySlot);
        // With many overlapping hooks, adding a dispatch to every return could exceed the JVM's code limit.
        if (maxCodeSize(method.instructions) + maxCodeSize(entry) + (long) returns * maxCodeSize(exit) > 65535) {
            return false;
        }

        method.maxLocals++;
        extendFrames(owner, method.access, args, insns, arraySlot, entry);
        method.instructions.insert(entry);

        for (AbstractInsnNode insn : insns) {
            if (insn.getOpcode() != opcode) continue;
            if (--returns == 0) {
                method.instructions.insertBefore(insn, exit);
            } else {
                InsnList copy = new InsnList();
                for (AbstractInsnNode instruction : exit) copy.add(instruction.clone(Collections.emptyMap()));
                method.instructions.insertBefore(insn, copy);
            }
        }
        method.maxStack = Math.max(5, method.maxStack + 3);
        return true;
    }

    private static int maxCodeSize(InsnList instructions) {
        CodeSizeEvaluator evaluator = new CodeSizeEvaluator(null);
        instructions.accept(evaluator);
        return evaluator.getMaxSize();
    }

    private static InsnList dispatch(List<String> ids, Type result, int opcode, int arraySlot) {
        boolean replace = primitive(result);
        InsnList exit = new InsnList();
        if (replace) box(exit, result);
        for (String id : ids) {
            if (replace || opcode == ARETURN) {
                if (!replace) exit.add(new InsnNode(DUP));
                exit.add(new LdcInsnNode(id));
                exit.add(new InsnNode(SWAP));
            } else {
                exit.add(new LdcInsnNode(id));
                exit.add(new InsnNode(ACONST_NULL));
            }
            exit.add(new VarInsnNode(ALOAD, arraySlot));
            exit.add(new MethodInsnNode(INVOKESTATIC, DISPATCHER, "hook", DISPATCH_DESC, false));
            if (!replace) exit.add(new InsnNode(POP));
        }
        if (replace) unbox(exit, result);
        return exit;
    }

    private static void extendFrames(String owner, int access, Type[] args, AbstractInsnNode[] insns,
            int arraySlot, InsnList entry) {
        List<Object> locals = new ArrayList<>();
        if ((access & ACC_STATIC) == 0) locals.add(owner);
        for (Type arg : args) locals.add(frameType(arg));
        boolean atStart = true;
        boolean entryFrame = false;
        List<Object> initial = withArrayLocal(locals, arraySlot);
        for (AbstractInsnNode insn : insns) {
            if (insn instanceof FrameNode) {
                FrameNode frame = (FrameNode) insn;
                if (atStart) entryFrame = true;
                switch (frame.type) {
                    case F_NEW:
                    case F_FULL:
                        locals.clear();
                        if (frame.local != null) locals.addAll(frame.local);
                        break;
                    case F_APPEND:
                        locals.addAll(frame.local);
                        break;
                    case F_CHOP:
                        locals.subList(locals.size() - frame.local.size(), locals.size()).clear();
                        break;
                    default: // F_SAME and F_SAME1 retain the previous frame's locals.
                }
                frame.type = F_FULL;
                frame.local = withArrayLocal(locals, arraySlot);
                if (frame.stack == null) frame.stack = Collections.emptyList();
            } else if (insn.getOpcode() >= 0) {
                atStart = false;
            }
        }
        // Relocating the original entry can move a backedge target away from the implicit frame.
        if (!entryFrame) entry.add(new FrameNode(F_FULL, initial.size(), initial.toArray(), 0, null));
    }

    private static List<Object> withArrayLocal(List<Object> locals, int arraySlot) {
        List<Object> frame = new ArrayList<>(locals);
        int slots = 0;
        for (Object local : locals) slots += LONG.equals(local) || DOUBLE.equals(local) ? 2 : 1;
        for (; slots < arraySlot; slots++) frame.add(TOP);
        frame.add(OBJECT_ARRAY);
        return frame;
    }

    private static Object frameType(Type type) {
        switch (type.getSort()) {
            case Type.OBJECT: return type.getInternalName();
            case Type.ARRAY: return type.getDescriptor();
            case Type.FLOAT: return FLOAT;
            case Type.DOUBLE: return DOUBLE;
            case Type.LONG: return LONG;
            default: return INTEGER;
        }
    }

    private static boolean primitive(Type type) {
        return type.getSort() >= Type.BOOLEAN && type.getSort() <= Type.DOUBLE;
    }

    private static String wrapper(Type type) {
        switch (type.getSort()) {
            case Type.BOOLEAN: return "java/lang/Boolean";
            case Type.BYTE: return "java/lang/Byte";
            case Type.CHAR: return "java/lang/Character";
            case Type.SHORT: return "java/lang/Short";
            case Type.INT: return "java/lang/Integer";
            case Type.LONG: return "java/lang/Long";
            case Type.FLOAT: return "java/lang/Float";
            case Type.DOUBLE: return "java/lang/Double";
            default: throw new IllegalArgumentException("Not a primitive: " + type);
        }
    }

    private static void box(InsnList out, Type type) {
        String wrapper = wrapper(type);
        out.add(new MethodInsnNode(INVOKESTATIC, wrapper, "valueOf", "(" + type.getDescriptor() + ")L" + wrapper + ';', false));
    }

    private static void unbox(InsnList out, Type type) {
        String wrapper = wrapper(type);
        out.add(new TypeInsnNode(CHECKCAST, wrapper));
        out.add(new MethodInsnNode(INVOKEVIRTUAL, wrapper, type.getClassName() + "Value", "()" + type.getDescriptor(), false));
    }

    private static void reject(Hook hook, String reason) {
        Log.warn(LogCategory.GAME_PATCH, "Skipping Lua hook %s (%s.%s%s): %s",
                hook.id, hook.owner, hook.method, hook.descriptor, reason);
    }

    private static final class Manifest {
        final String id;
        final List<Hook> hooks;

        Manifest(String id, List<Hook> hooks) {
            this.id = id;
            this.hooks = hooks;
        }
    }

    private static final class Hook {
        final String id, key, owner, method, descriptor;

        Hook(String id, String key, String owner, String method, String descriptor) {
            this.id = id;
            this.key = key;
            this.owner = owner;
            this.method = method;
            this.descriptor = descriptor;
        }

        boolean valid() {
            return BINARY_NAME.matcher(owner).matches() && owner.startsWith(GAME_PACKAGE)
                    && !owner.startsWith(GAME_PACKAGE + "desktop.")
                    && !owner.startsWith(GAME_PACKAGE + "android.")
                    && METHOD_NAME.matcher(method).matches()
                    && !method.equals("main") && !method.equals("finalize") && validDescriptor(descriptor);
        }
    }
}
