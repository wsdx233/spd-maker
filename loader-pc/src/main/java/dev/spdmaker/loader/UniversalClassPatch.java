package dev.spdmaker.loader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import net.fabricmc.loader.impl.game.patch.GamePatch;
import net.fabricmc.loader.impl.game.patch.GameTransformer;
import net.fabricmc.loader.impl.launch.FabricLauncher;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

/** Registers the build's overlay with Knot before Hero, legacy Lua and Mixins see the bytecode. */
final class UniversalClassPatch extends GamePatch {
    private static final String ROOT = "/META-INF/spd-overlay/";
    private final Path gameJar;
    private final Set<String> patched = new LinkedHashSet<>();

    UniversalClassPatch(Path gameJar) { this.gameJar = gameJar; }

    @Override
    public void process(FabricLauncher launcher, Function<String, ClassNode> source, Consumer<ClassNode> emit) {
        try (JarFile game = new JarFile(gameJar.toFile(), false);
             BufferedReader index = new BufferedReader(new InputStreamReader(
                     resource("META-INF/spd-universal-base.tsv"), StandardCharsets.UTF_8))) {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            for (String row; (row = index.readLine()) != null; ) {
                String[] columns = row.split("\t", -1);
                if (columns.length != 2 || !patched.add(columns[0])) throw new IOException("Invalid overlay manifest row: " + row);
                String name = columns[0];
                String path = name + ".class";
                JarEntry original = game.getJarEntry(path);
                if (original == null) throw incompatible(name);
                try (InputStream bytes = game.getInputStream(original)) {
                    if (!matches(columns[1], sha256.digest(bytes.readAllBytes()))) throw incompatible(name);
                }
                try (InputStream bytes = resource(path)) {
                    ClassNode node = new ClassNode();
                    new ClassReader(bytes).accept(node, 0);
                    if (!name.equals(node.name)) throw new IOException("Wrong overlay class at " + path);
                    emit.accept(node);
                }
            }
            if (patched.isEmpty()) throw new IOException("Empty universal overlay manifest");
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("Cannot apply the universal Lua overlay to " + gameJar + ": " + e.getMessage(), e);
        }
    }

    void export(Path output, GameTransformer transformer, Set<String> heroTargets) throws IOException {
        Files.createDirectories(output);
        Files.write(output.resolve("universal-classes.txt"), patched, StandardCharsets.UTF_8);
        Set<String> targets = new LinkedHashSet<>(patched);
        targets.addAll(heroTargets);
        for (String internalName : targets) {
            Path target = output.resolve(internalName + ".class");
            Files.createDirectories(target.getParent());
            byte[] bytes = transformer.transform(internalName.replace('/', '.'));
            if (bytes == null) throw new IOException("No composed overlay for " + internalName);
            Files.write(target, bytes);
        }
    }

    private static boolean matches(String expected, byte[] actual) {
        if (expected.length() != actual.length * 2) return false;
        for (int i = 0; i < actual.length; i++) {
            if (expected.charAt(2 * i) != Character.forDigit((actual[i] >>> 4) & 15, 16)
                    || expected.charAt(2 * i + 1) != Character.forDigit(actual[i] & 15, 16)) return false;
        }
        return true;
    }

    private static InputStream resource(String path) throws IOException {
        InputStream bytes = UniversalClassPatch.class.getResourceAsStream(ROOT + path);
        if (bytes == null) throw new IOException("Missing build overlay resource " + path);
        return bytes;
    }

    private static IOException incompatible(String owner) {
        return new IOException("Vanilla class SHA-256 mismatch for " + owner + "; rebuild against the same pinned game JAR");
    }
}
