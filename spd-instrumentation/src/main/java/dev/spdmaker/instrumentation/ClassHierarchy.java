package dev.spdmaker.instrumentation;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;

/** Class-file hierarchy only: even classes with native/graphics dependencies are never linked. */
final class ClassHierarchy {
    private static final String OBJECT = "java/lang/Object";
    private final JarFile game;
    private final Map<String, ClassNode> types = new HashMap<>();

    ClassHierarchy(JarFile game) { this.game = game; }

    ClassNode type(String internalName) {
        return types.computeIfAbsent(internalName, name -> {
            JarEntry entry = game.getJarEntry(name + ".class");
            try (InputStream bytes = entry == null
                    ? ClassLoader.getSystemResourceAsStream(name + ".class") : game.getInputStream(entry)) {
                if (bytes == null) throw new IllegalStateException("Missing class hierarchy metadata for " + name);
                ClassNode type = new ClassNode();
                new ClassReader(bytes).accept(type, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                return type;
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read hierarchy for " + name, e);
            }
        });
    }

    ClassWriter writer() {
        return new ClassWriter(ClassWriter.COMPUTE_FRAMES) {
            @Override protected String getCommonSuperClass(String left, String right) {
                return common(left, right);
            }
        };
    }

    boolean assignable(String target, String source) {
        if (target.equals(source) || target.equals(OBJECT)) return true;
        if (source.startsWith("[")) {
            if (target.startsWith("[")) {
                String left = component(target), right = component(source);
                return left != null && right != null && assignable(left, right);
            }
            return target.equals("java/lang/Cloneable") || target.equals("java/io/Serializable");
        }
        if (target.startsWith("[")) return false;
        ClassNode value = type(source);
        if (value.superName != null && assignable(target, value.superName)) return true;
        for (String implemented : value.interfaces) if (assignable(target, implemented)) return true;
        return false;
    }

    private String common(String left, String right) {
        if (assignable(left, right)) return left;
        if (assignable(right, left)) return right;
        if (left.startsWith("[") || right.startsWith("[")) {
            if (!left.startsWith("[") || !right.startsWith("[")) return OBJECT;
            String a = component(left), b = component(right);
            if (a == null || b == null) return OBJECT;
            String element = common(a, b);
            return element.startsWith("[") ? '[' + element : "[L" + element + ';';
        }
        if ((type(left).access & Opcodes.ACC_INTERFACE) != 0 || (type(right).access & Opcodes.ACC_INTERFACE) != 0) return OBJECT;
        do { left = type(left).superName; } while (!assignable(left, right));
        return left;
    }

    /** Internal name or array descriptor; null represents a primitive component. */
    private static String component(String array) {
        switch (array.charAt(1)) {
            case '[': return array.substring(1);
            case 'L': return array.substring(2, array.length() - 1);
            default: return null;
        }
    }
}
