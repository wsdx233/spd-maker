package dev.spdmaker.instrumentation;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.util.CheckClassAdapter;

/** Build entry point. The overlay is for GamePatch/tests, never a Fabric mod or an Android D8 input. */
public final class GenerateLuaBytecode {
    private static final String HASHES = "META-INF/spd-universal-base.tsv";

    private GenerateLuaBytecode() { }

    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("Usage: GenerateLuaBytecode game.jar overlay-dir generated-dir");
        Path overlay = Path.of(args[1]), generated = Path.of(args[2]);
        try (JarFile game = new JarFile(args[0], false)) {
            ClassHierarchy hierarchy = new ClassHierarchy(game);
            Map<String, ClassNode> classes = new TreeMap<>();
            Map<String, String> hashes = new TreeMap<>();
            List<UniversalMethodIndex.Entry> methods = new ArrayList<>();
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (JarEntry file : java.util.Collections.list(game.entries())) {
                String path = file.getName();
                if (!path.endsWith(".class")) continue;
                String owner = path.substring(0, path.length() - 6);
                if (!UniversalMethodInstrumenter.eligibleClass(owner)) continue;
                byte[] original;
                try (InputStream bytes = game.getInputStream(file)) { original = bytes.readAllBytes(); }
                ClassNode type = new ClassNode();
                new ClassReader(original).accept(type, 0);
                if (!owner.equals(type.name)) throw new IOException("Wrong internal class name for " + path);
                if ((type.access & (Opcodes.ACC_SYNTHETIC | Opcodes.ACC_ANNOTATION)) != 0) continue;
                for (MethodNode method : type.methods) {
                    if (!UniversalMethodInstrumenter.eligible(owner, method)) continue;
                    methods.add(new UniversalMethodIndex.Entry(owner, method));
                    if (classes.putIfAbsent(owner, type) == null) hashes.put(owner, hex(digest.digest(original)));
                }
            }
            if (methods.isEmpty()) throw new IOException("No eligible methods in game JAR " + args[0]);
            StringBuilder index = new StringBuilder(), hashIndex = new StringBuilder();
            for (Map.Entry<String, List<UniversalMethodIndex.Entry>> group : UniversalMethodIndex.assign(methods).entrySet()) {
                String owner = group.getKey();
                for (UniversalMethodIndex.Entry method : group.getValue()) {
                    UniversalMethodInstrumenter.weave(method.method, method.id);
                    method.appendTo(index);
                }
                writeClass(overlay, classes.get(owner), hierarchy);
                hashIndex.append(owner).append('\t').append(hashes.get(owner)).append('\n');
            }
            write(overlay, HASHES, utf8(hashIndex));
            write(generated, UniversalMethodIndex.RESOURCE, utf8(index));
            ProxyGenerator.generate(hierarchy, generated);
        }
    }

    static void writeClass(Path output, ClassNode node, ClassHierarchy hierarchy) throws IOException {
        ClassWriter writer = hierarchy.writer();
        node.accept(writer);
        byte[] bytes = writer.toByteArray();
        // Verify stack/local categories without SimpleVerifier loading the game or its dependencies.
        try {
            new ClassReader(bytes).accept(new CheckClassAdapter(null, true), ClassReader.EXPAND_FRAMES);
        } catch (RuntimeException e) {
            throw new IllegalStateException("Invalid generated frames for " + node.name, e);
        }
        write(output, node.name + ".class", bytes);
    }

    static void write(Path output, String name, byte[] bytes) throws IOException {
        Path target = output.resolve(name);
        Files.createDirectories(target.getParent());
        Files.write(target, bytes);
    }

    static byte[] utf8(StringBuilder value) { return value.toString().getBytes(StandardCharsets.UTF_8); }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            result.append(Character.forDigit((value >>> 4) & 15, 16)).append(Character.forDigit(value & 15, 16));
        }
        return result.toString();
    }
}
