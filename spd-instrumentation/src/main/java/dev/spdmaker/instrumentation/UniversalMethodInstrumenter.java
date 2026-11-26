package dev.spdmaker.instrumentation;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import static dev.spdmaker.instrumentation.Bytecode.*;

/** Inserts a guarded prologue and successful-exit advice without moving vanilla code. */
final class UniversalMethodInstrumenter implements Opcodes {
    static final String GAME = "com/shatteredpixel/shatteredpixeldungeon/";
    private static final String DISPATCHER = "dev/spdmaker/lua/LuaUniversalHooks";
    private static final String CONTEXT = DISPATCHER + "$Context";
    private static final String CONTEXT_DESC = "L" + CONTEXT + ';';

    private UniversalMethodInstrumenter() { }

    static boolean eligibleClass(String owner) {
        if (!owner.startsWith(GAME)) return false;
        String relative = owner.substring(GAME.length());
        return relative.startsWith("actors/") || relative.startsWith("items/") || relative.startsWith("levels/")
                || relative.startsWith("plants/") || relative.startsWith("effects/") || relative.startsWith("windows/")
                || relative.startsWith("scenes/") || relative.equals("ui/Window")
                || relative.startsWith("mechanics/") && !relative.startsWith("mechanics/ShadowCaster");
    }

    static boolean eligible(String owner, MethodNode method) {
        if (method.name.startsWith("<") || (method.access & (ACC_ABSTRACT | ACC_NATIVE | ACC_BRIDGE | ACC_SYNTHETIC)) != 0) return false;
        if (method.name.equals("draw") || method.name.equals("render") ||
                (method.name.equals("update") && method.desc.equals("()V") &&
                        (owner.startsWith(GAME + "effects/") || owner.startsWith(GAME + "scenes/") || owner.startsWith(GAME + "windows/")))) return false;
        if (owner.equals(GAME + "levels/Level")) {
            switch (method.name) {
                case "distance": case "trueDistance": case "insideMap": case "adjacent": return false;
                default: break;
            }
        }
        return true;
    }

    static void weave(MethodNode method, int id) {
        Type[] arguments = Type.getArgumentTypes(method.desc);
        Type result = Type.getReturnType(method.desc);
        int returnOpcode = result.getOpcode(IRETURN);
        int firstArgument = (method.access & ACC_STATIC) == 0 ? 1 : 0;
        int contextSlot = method.maxLocals++;
        LabelNode body = new LabelNode();
        LabelNode cancelled = new LabelNode();
        LabelNode tail = null;
        InsnList exits = new InsnList();

        for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (instruction.getOpcode() != returnOpcode) continue;
            tail = new LabelNode();
            LabelNode runAfter = new LabelNode();
            InsnList branch = new InsnList();
            branch.add(new VarInsnNode(ALOAD, contextSlot));
            branch.add(new JumpInsnNode(IFNULL, tail));
            branch.add(new JumpInsnNode(GOTO, runAfter));
            branch.add(tail);
            method.instructions.insertBefore(instruction, branch);

            // Keep each original return, in order (including Mixin RETURN ordinals and TAIL).
            // Advice lives beyond the original exception ranges: vanilla catch blocks do not catch hook failures.
            exits.add(runAfter);
            box(exits, result);
            exits.add(new VarInsnNode(ALOAD, contextSlot));
            exits.add(new InsnNode(SWAP));
            exits.add(new MethodInsnNode(INVOKESTATIC, DISPATCHER, "after", "(" + CONTEXT_DESC + OBJECT + ")" + OBJECT, false));
            typed(exits, result);
            exits.add(new JumpInsnNode(GOTO, tail));
        }
        exits.add(cancelled);
        if (result.getSort() != Type.VOID) {
            exits.add(new VarInsnNode(ALOAD, contextSlot));
            exits.add(new FieldInsnNode(GETFIELD, CONTEXT, "returnValue", OBJECT));
            typed(exits, result);
        }
        // A throw-only body has no vanilla return to preserve but can still be cancelled.
        exits.add(tail == null ? new InsnNode(returnOpcode) : new JumpInsnNode(GOTO, tail));
        method.instructions.add(exits);

        InsnList entry = new InsnList();
        entry.add(new InsnNode(ACONST_NULL));
        entry.add(new VarInsnNode(ASTORE, contextSlot));
        entry.add(new FieldInsnNode(GETSTATIC, DISPATCHER, "ACTIVE", "[Z"));
        pushInt(entry, id);
        entry.add(new InsnNode(BALOAD));
        entry.add(new JumpInsnNode(IFEQ, body));
        pushInt(entry, id);
        entry.add(firstArgument == 0 ? new InsnNode(ACONST_NULL) : new VarInsnNode(ALOAD, 0));
        pack(entry, arguments, firstArgument);
        entry.add(new MethodInsnNode(INVOKESTATIC, DISPATCHER, "before", "(I" + OBJECT + ARRAY + ")" + CONTEXT_DESC, false));
        entry.add(new VarInsnNode(ASTORE, contextSlot));
        entry.add(new VarInsnNode(ALOAD, contextSlot));
        entry.add(new JumpInsnNode(IFNULL, body));
        entry.add(new VarInsnNode(ALOAD, contextSlot));
        entry.add(new FieldInsnNode(GETFIELD, CONTEXT, "cancelled", "Z"));
        entry.add(new JumpInsnNode(IFNE, cancelled));
        int slot = firstArgument;
        for (int i = 0; i < arguments.length; i++) {
            Type type = arguments[i];
            entry.add(new VarInsnNode(ALOAD, contextSlot));
            entry.add(new FieldInsnNode(GETFIELD, CONTEXT, "args", ARRAY));
            pushInt(entry, i);
            entry.add(new InsnNode(AALOAD));
            typed(entry, type);
            entry.add(new VarInsnNode(type.getOpcode(ISTORE), slot));
            slot += type.getSize();
        }
        entry.add(body);
        method.instructions.insert(entry);
    }
}
