package dev.spdmaker.instrumentation;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import static dev.spdmaker.instrumentation.Bytecode.*;

/** Concrete, statically linked adapter subclasses for the portable Lua runtime. */
final class ProxyGenerator implements Opcodes {
    private static final String PACKAGE = "dev/spdmaker/lua/generated/";
    private static final String RUNTIME = "dev/spdmaker/lua/LuaProxyRuntime";
    private static final String INSTANCE = "L" + RUNTIME + "$Instance;";
    private static final String STATE = "L" + RUNTIME + "$State;";
    private static final String BINDING = "L" + RUNTIME + "$Binding;";
    private static final String STATE_FIELD = "spdLuaState";
    private static final String BUNDLE = "Lcom/watabou/utils/Bundle;";
    private static final String BUNDLE_OWNER = "com/watabou/utils/Bundle";
    private static final String BUNDLE_CALLBACK = "(" + BUNDLE + ")V";
    private static final String GAME = UniversalMethodInstrumenter.GAME;
    private static final String ITEM = "L" + GAME + "items/Item;";
    private static final String HERO = "L" + GAME + "actors/hero/Hero;";
    private static final String ITEM_EXECUTE = "(" + HERO + "Ljava/lang/String;)V";
    private static final String ITEM_DEFAULT_EXECUTE = "(" + HERO + ")V";
    private static final String NATIVE_PLAY = "dev/spdmaker/bridge/NativePlay";
    private static final String ARMOR = GAME + "items/armor/Armor";
    private static final String ARMOR_TIER = "spd.lua.armor_tier";
    private static final List<String> BASES = List.of(
            "actors/blobs/Blob", "actors/buffs/Buff", "actors/buffs/FlavourBuff", "actors/mobs/Mob",
            "items/Item", "items/armor/Armor", "items/artifacts/Artifact", "items/rings/Ring", "items/wands/Wand",
            "items/weapon/melee/MeleeWeapon", "items/weapon/missiles/MissileWeapon", "levels/traps/Trap",
            "plants/Plant", "scenes/CellSelector$Listener", "ui/Window", "windows/WndBag$ItemSelector");

    private ProxyGenerator() { }

    static void generate(ClassHierarchy hierarchy, Path output) throws IOException {
        StringBuilder index = new StringBuilder();
        for (String relative : BASES) {
            ClassNode base = hierarchy.type(GAME + relative);
            if ((base.access & (ACC_PUBLIC | ACC_FINAL | ACC_INTERFACE)) != ACC_PUBLIC || base.permittedSubclasses != null) {
                throw new IllegalStateException("Cannot subclass " + base.name);
            }
            ClassNode proxy = new ClassNode();
            proxy.version = V11;
            proxy.access = ACC_PUBLIC | ACC_SUPER;
            proxy.name = PACKAGE + relative.substring(Math.max(relative.lastIndexOf('/'), relative.lastIndexOf('$')) + 1) + "Proxy";
            proxy.superName = base.name;
            proxy.interfaces.add(RUNTIME + "$Instance");
            proxy.fields.add(new FieldNode(ACC_PRIVATE, STATE_FIELD, STATE, null, null));
            addStateAccessors(proxy);
            for (MethodNode member : base.methods) {
                if (!member.name.equals("<init>") || !visible(member)) continue;
                MethodNode constructor = method(member.desc.equals("()V") ? ACC_PUBLIC : access(member), member);
                InsnList code = constructor.instructions;
                code.add(new VarInsnNode(ALOAD, 0));
                loadArguments(code, Type.getArgumentTypes(member.desc));
                code.add(new MethodInsnNode(INVOKESPECIAL, base.name, "<init>", member.desc, false));
                code.add(new InsnNode(RETURN));
                proxy.methods.add(constructor);
            }
            if (base.name.equals(ARMOR) && proxy.methods.stream().noneMatch(m -> m.name.equals("<init>") && m.desc.equals("()V"))) {
                // Bundle, Item.virtual(), and grant/loot factories instantiate items without arguments.
                MethodNode constructor = new MethodNode(ACC_PUBLIC, "<init>", "()V", null, null);
                constructor.instructions.add(new VarInsnNode(ALOAD, 0));
                constructor.instructions.add(new InsnNode(ICONST_1));
                constructor.instructions.add(new MethodInsnNode(INVOKESPECIAL, proxy.name, "<init>", "(I)V", false));
                constructor.instructions.add(new InsnNode(RETURN));
                proxy.methods.add(constructor);
            }
            if (proxy.methods.stream().noneMatch(method -> method.name.equals("<init>"))) {
                throw new IllegalStateException("No accessible constructor for " + base.name);
            }

            List<MethodNode> slots = new ArrayList<>(virtuals(hierarchy, base).values());
            boolean item = hierarchy.assignable(GAME + "items/Item", base.name);
            for (int slot = 0; slot < slots.size(); slot++) {
                MethodNode member = slots.get(slot);
                proxy.methods.add(override(proxy, member, slot, item));
                index.append(base.name.replace('/', '.')).append('\t').append(proxy.name.replace('/', '.')).append('\t')
                        .append(member.name).append('\t').append(member.desc).append('\t').append(hasSuper(member)).append('\t')
                        .append(slot).append('\n');
            }
            proxy.methods.add(superDispatch(proxy, slots));
            GenerateLuaBytecode.writeClass(output, proxy, hierarchy);
        }
        GenerateLuaBytecode.write(output, "dev/spdmaker/lua/proxies.tsv", GenerateLuaBytecode.utf8(index));
    }

    private static void addStateAccessors(ClassNode proxy) {
        MethodNode get = new MethodNode(ACC_PUBLIC | ACC_FINAL, "spdLuaState", "()" + STATE, null, null);
        get.instructions.add(new VarInsnNode(ALOAD, 0));
        get.instructions.add(new FieldInsnNode(GETFIELD, proxy.name, STATE_FIELD, STATE));
        get.instructions.add(new InsnNode(ARETURN));
        proxy.methods.add(get);
        MethodNode set = new MethodNode(ACC_PUBLIC | ACC_FINAL, "spdLuaState", "(" + STATE + ")V", null, null);
        set.instructions.add(new VarInsnNode(ALOAD, 0));
        set.instructions.add(new VarInsnNode(ALOAD, 1));
        set.instructions.add(new FieldInsnNode(PUTFIELD, proxy.name, STATE_FIELD, STATE));
        set.instructions.add(new InsnNode(RETURN));
        proxy.methods.add(set);
    }

    private static Map<String, MethodNode> virtuals(ClassHierarchy hierarchy, ClassNode base) {
        Map<String, MethodNode> declared = new TreeMap<>();
        Set<String> interfaces = new LinkedHashSet<>();
        for (ClassNode type = base; type != null; type = type.superName == null ? null : hierarchy.type(type.superName)) {
            for (MethodNode member : type.methods) {
                if (virtual(member)) declared.putIfAbsent(key(member), member);
            }
            for (String name : type.interfaces) addInterface(hierarchy, interfaces, name);
        }
        Map<String, Map<String, MethodNode>> inherited = new TreeMap<>();
        for (String name : interfaces) {
            for (MethodNode member : hierarchy.type(name).methods) {
                if (!virtual(member) || declared.containsKey(key(member))) continue;
                inherited.computeIfAbsent(key(member), ignored -> new TreeMap<>()).put(name, member);
            }
        }
        inherited.forEach((key, candidates) -> {
            MethodNode best = null;
            for (Map.Entry<String, MethodNode> candidate : candidates.entrySet()) {
                String owner = candidate.getKey();
                if (candidates.keySet().stream().anyMatch(other -> !other.equals(owner) && hierarchy.assignable(owner, other))) continue;
                MethodNode member = candidate.getValue();
                if (best != null && hasSuper(best) && hasSuper(member)) {
                    throw new IllegalStateException("Conflicting interface defaults for " + base.name + '.' + key);
                }
                if (best == null || hasSuper(member)) best = member;
            }
            if (best != null) declared.put(key, best);
        });
        declared.values().removeIf(method -> {
            // A covariant/generic bridge already forwards virtually to the canonical proxy override.
            if ((method.access & (ACC_FINAL | ACC_BRIDGE | ACC_SYNTHETIC)) != 0) return true;
            for (Type arg : Type.getArgumentTypes(method.desc)) {
                if (!accessible(hierarchy, arg)) return inaccessible(base, method);
            }
            return !accessible(hierarchy, Type.getReturnType(method.desc)) && inaccessible(base, method);
        });
        return declared;
    }

    private static boolean inaccessible(ClassNode base, MethodNode method) {
        if (!hasSuper(method)) throw new IllegalStateException("Inaccessible abstract slot: " + base.name + '.' + key(method));
        return true;
    }

    private static boolean accessible(ClassHierarchy hierarchy, Type type) {
        if (type.getSort() == Type.ARRAY) type = type.getElementType();
        return type.getSort() != Type.OBJECT || (hierarchy.type(type.getInternalName()).access & ACC_PUBLIC) != 0;
    }

    private static void addInterface(ClassHierarchy hierarchy, Set<String> interfaces, String owner) {
        if (interfaces.add(owner)) for (String parent : hierarchy.type(owner).interfaces) addInterface(hierarchy, interfaces, parent);
    }

    private static boolean visible(MethodNode member) { return (member.access & (ACC_PUBLIC | ACC_PROTECTED)) != 0; }
    private static int access(MethodNode member) { return member.access & (ACC_PUBLIC | ACC_PROTECTED | ACC_VARARGS); }
    private static boolean hasSuper(MethodNode member) { return (member.access & ACC_ABSTRACT) == 0; }
    private static String key(MethodNode member) { return member.name + member.desc; }

    private static boolean virtual(MethodNode member) {
        return visible(member) && !member.name.startsWith("<") && (member.access & (ACC_STATIC | ACC_PRIVATE)) == 0
                && !(member.name.equals("finalize") && member.desc.equals("()V"));
    }

    private static MethodNode method(int access, MethodNode member) {
        return new MethodNode(access, member.name, member.desc, null, member.exceptions.toArray(new String[0]));
    }

    private static MethodNode override(ClassNode proxy, MethodNode member, int slot, boolean item) {
        MethodNode method = method(access(member), member);
        InsnList code = method.instructions;
        Type[] arguments = Type.getArgumentTypes(member.desc);
        Type result = Type.getReturnType(member.desc);
        LabelNode noBinding = new LabelNode(), complete = new LabelNode();
        if (item && member.name.equals("isSimilar") && member.desc.equals("(" + ITEM + ")Z")) {
            LabelNode same = new LabelNode();
            loadSelfAndFirst(code);
            call(code, "differentIds", "(" + INSTANCE + OBJECT + ")Z");
            code.add(new JumpInsnNode(IFEQ, same));
            code.add(new InsnNode(ICONST_0));
            code.add(new InsnNode(IRETURN));
            code.add(same);
        }
        if (item && member.name.equals("execute")) {
            boolean useDefault = member.desc.equals(ITEM_DEFAULT_EXECUTE);
            if (useDefault || member.desc.equals(ITEM_EXECUTE)) forwardMirrorUse(code, useDefault);
        }
        // Bundle belongs to the game loader (child on Tier 3); the persistence runtime is loader-neutral.
        if (member.name.equals("restoreFromBundle") && member.desc.equals(BUNDLE_CALLBACK)) {
            loadSelfAndFirst(code);
            call(code, "readBundle", "(" + INSTANCE + OBJECT + ")V");
            if (proxy.superName.equals(ARMOR)) restoreArmorTier(code);
        }
        code.add(new VarInsnNode(ALOAD, 0));
        pushInt(code, slot);
        call(code, "override", "(" + INSTANCE + "I)" + BINDING);
        code.add(new InsnNode(DUP));
        code.add(new JumpInsnNode(IFNULL, noBinding));
        code.add(new VarInsnNode(ALOAD, 0));
        pushInt(code, slot);
        pack(code, arguments, 1);
        call(code, "invoke", "(" + BINDING + INSTANCE + "I" + ARRAY + ")" + OBJECT);
        code.add(new InsnNode(DUP));
        code.add(new FieldInsnNode(GETSTATIC, RUNTIME, "FALLBACK", OBJECT));
        code.add(new JumpInsnNode(IF_ACMPEQ, noBinding));
        typed(code, result);
        code.add(new JumpInsnNode(GOTO, complete));
        code.add(noBinding);
        code.add(new InsnNode(POP));
        if (hasSuper(member)) {
            code.add(new VarInsnNode(ALOAD, 0));
            loadArguments(code, arguments);
            invokeSuper(code, proxy, member);
        } else {
            defaultValue(code, result);
        }
        code.add(complete);
        if (member.name.equals("storeInBundle") && member.desc.equals(BUNDLE_CALLBACK)) {
            loadSelfAndFirst(code);
            call(code, "writeBundle", "(" + INSTANCE + OBJECT + ")V");
            if (proxy.superName.equals(ARMOR)) {
                code.add(new VarInsnNode(ALOAD, 1));
                code.add(new LdcInsnNode(ARMOR_TIER));
                code.add(new VarInsnNode(ALOAD, 0));
                code.add(new FieldInsnNode(GETFIELD, ARMOR, "tier", "I"));
                code.add(new MethodInsnNode(INVOKEVIRTUAL, BUNDLE_OWNER, "put", "(Ljava/lang/String;I)V", false));
            }
        }
        if (item && member.name.equals("virtual") && member.desc.equals("()" + ITEM)) {
            code.add(new InsnNode(DUP));
            code.add(new VarInsnNode(ALOAD, 0));
            code.add(new InsnNode(SWAP));
            call(code, "copyState", "(" + INSTANCE + OBJECT + ")V");
        }
        code.add(new InsnNode(result.getOpcode(IRETURN)));
        return method;
    }

    private static void restoreArmorTier(InsnList code) {
        LabelNode absent = new LabelNode();
        code.add(new VarInsnNode(ALOAD, 1));
        code.add(new LdcInsnNode(ARMOR_TIER));
        code.add(new MethodInsnNode(INVOKEVIRTUAL, BUNDLE_OWNER, "contains", "(Ljava/lang/String;)Z", false));
        code.add(new JumpInsnNode(IFEQ, absent));
        loadSelfAndFirst(code);
        code.add(new LdcInsnNode(ARMOR_TIER));
        code.add(new MethodInsnNode(INVOKEVIRTUAL, BUNDLE_OWNER, "getInt", "(Ljava/lang/String;)I", false));
        code.add(new FieldInsnNode(PUTFIELD, ARMOR, "tier", "I"));
        code.add(absent);
    }

    private static MethodNode superDispatch(ClassNode proxy, List<MethodNode> slots) {
        MethodNode dispatch = new MethodNode(ACC_PUBLIC | ACC_FINAL, "spdLuaSuper", "(I" + ARRAY + ")" + OBJECT, null, null);
        InsnList code = dispatch.instructions;
        LabelNode invalid = new LabelNode();
        LabelNode[] entries = new LabelNode[slots.size()];
        for (int i = 0; i < entries.length; i++) entries[i] = hasSuper(slots.get(i)) ? new LabelNode() : invalid;
        if (entries.length > 0) {
            code.add(new VarInsnNode(ILOAD, 1));
            code.add(new TableSwitchInsnNode(0, entries.length - 1, invalid, entries));
        }
        for (int slot = 0; slot < entries.length; slot++) {
            if (entries[slot] == invalid) continue;
            MethodNode member = slots.get(slot);
            code.add(entries[slot]);
            code.add(new VarInsnNode(ALOAD, 0));
            Type[] arguments = Type.getArgumentTypes(member.desc);
            for (int i = 0; i < arguments.length; i++) {
                code.add(new VarInsnNode(ALOAD, 2));
                pushInt(code, i);
                code.add(new InsnNode(AALOAD));
                typed(code, arguments[i]);
            }
            invokeSuper(code, proxy, member);
            box(code, Type.getReturnType(member.desc));
            code.add(new InsnNode(ARETURN));
        }
        code.add(invalid);
        code.add(new TypeInsnNode(NEW, "java/lang/IllegalArgumentException"));
        code.add(new InsnNode(DUP));
        code.add(new LdcInsnNode("No concrete super implementation for the proxy slot"));
        code.add(new MethodInsnNode(INVOKESPECIAL, "java/lang/IllegalArgumentException", "<init>", "(Ljava/lang/String;)V", false));
        code.add(new InsnNode(ATHROW));
        return dispatch;
    }

    private static void invokeSuper(InsnList code, ClassNode proxy, MethodNode member) {
        // Class method resolution through the direct parent also finds inherited interface defaults.
        code.add(new MethodInsnNode(INVOKESPECIAL, proxy.superName, member.name, member.desc, false));
    }

    private static void loadArguments(InsnList code, Type[] arguments) {
        int slot = 1;
        for (Type type : arguments) {
            code.add(new VarInsnNode(type.getOpcode(ILOAD), slot));
            slot += type.getSize();
        }
    }

    private static void loadSelfAndFirst(InsnList code) {
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new VarInsnNode(ALOAD, 1));
    }

    private static void forwardMirrorUse(InsnList code, boolean useDefault) {
        LabelNode local = new LabelNode(), done = new LabelNode();
        code.add(new VarInsnNode(ALOAD, 0));
        call(code, "isMirror", "(" + INSTANCE + ")Z");
        code.add(new JumpInsnNode(IFEQ, local));
        code.add(new MethodInsnNode(INVOKESTATIC, NATIVE_PLAY, "roomRender", "()Z", false));
        code.add(new JumpInsnNode(IFEQ, done));
        loadSelfAndFirst(code);
        if (useDefault) {
            code.add(new VarInsnNode(ALOAD, 0));
            code.add(new MethodInsnNode(INVOKEVIRTUAL, GAME + "items/Item", "defaultAction", "()Ljava/lang/String;", false));
        } else code.add(new VarInsnNode(ALOAD, 2));
        code.add(new MethodInsnNode(INVOKESTATIC, NATIVE_PLAY, "useItem", "(" + ITEM + HERO + "Ljava/lang/String;)Z", false));
        code.add(new InsnNode(POP));
        code.add(done);
        code.add(new InsnNode(RETURN)); // Neither Lua's execute nor the vanilla gameplay body may run on a mirror.
        code.add(local);
    }

    private static void call(InsnList code, String name, String descriptor) {
        code.add(new MethodInsnNode(INVOKESTATIC, RUNTIME, name, descriptor, false));
    }
}
