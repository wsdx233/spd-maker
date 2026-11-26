package dev.spdmaker.instrumentation;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

/** Shared adapters for the typed Java bytecode / Object[] runtime boundary. */
final class Bytecode implements Opcodes {
    static final String OBJECT = "Ljava/lang/Object;";
    static final String ARRAY = "[Ljava/lang/Object;";

    private Bytecode() { }

    static void pushInt(InsnList code, int value) {
        code.add(value >= -1 && value <= 5 ? new InsnNode(ICONST_0 + value) : new LdcInsnNode(value));
    }

    static void pack(InsnList code, Type[] arguments, int slot) {
        pushInt(code, arguments.length);
        code.add(new TypeInsnNode(ANEWARRAY, "java/lang/Object"));
        for (int i = 0; i < arguments.length; i++) {
            Type type = arguments[i];
            code.add(new InsnNode(DUP));
            pushInt(code, i);
            code.add(new VarInsnNode(type.getOpcode(ILOAD), slot));
            box(code, type);
            code.add(new InsnNode(AASTORE));
            slot += type.getSize();
        }
    }

    static void typed(InsnList code, Type type) {
        if (type.getSort() == Type.VOID) {
            code.add(new InsnNode(POP));
        } else if (type.getSort() == Type.OBJECT || type.getSort() == Type.ARRAY) {
            if (!type.getDescriptor().equals(OBJECT)) code.add(new TypeInsnNode(CHECKCAST, type.getInternalName()));
        } else {
            String boxed = wrapper(type);
            code.add(new TypeInsnNode(CHECKCAST, boxed));
            code.add(new MethodInsnNode(INVOKEVIRTUAL, boxed, type.getClassName() + "Value", "()" + type.getDescriptor(), false));
        }
    }

    static void box(InsnList code, Type type) {
        if (type.getSort() == Type.VOID) {
            code.add(new InsnNode(ACONST_NULL));
        } else if (type.getSort() >= Type.BOOLEAN && type.getSort() <= Type.DOUBLE) {
            String boxed = wrapper(type);
            code.add(new MethodInsnNode(INVOKESTATIC, boxed, "valueOf", "(" + type.getDescriptor() + ")L" + boxed + ';', false));
        }
    }

    static void defaultValue(InsnList code, Type type) {
        switch (type.getSort()) {
            case Type.VOID: return;
            case Type.OBJECT: case Type.ARRAY: code.add(new InsnNode(ACONST_NULL)); return;
            case Type.LONG: code.add(new InsnNode(LCONST_0)); return;
            case Type.FLOAT: code.add(new InsnNode(FCONST_0)); return;
            case Type.DOUBLE: code.add(new InsnNode(DCONST_0)); return;
            default: code.add(new InsnNode(ICONST_0));
        }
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
            default: throw new IllegalArgumentException(type.toString());
        }
    }
}
