package dev.spdmaker.loader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;

import net.fabricmc.loader.impl.game.patch.GamePatch;
import net.fabricmc.loader.impl.game.patch.GameTransformer;
import net.fabricmc.loader.impl.launch.FabricLauncher;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

/** Pinned SPD enum and rule consumers. Runs before Knot's ordinary class transforms and Mixins. */
final class HeroClassPatch extends GamePatch implements Opcodes {
    private static final String SPD = "com/shatteredpixel/shatteredpixeldungeon/";
    private static final String HERO_CLASS = SPD + "actors/hero/HeroClass";
    private static final String HERO_DESC = "L" + HERO_CLASS + ";";
    private static final String HERO_SUBCLASS = SPD + "actors/hero/HeroSubClass";
    private static final String HERO_SUBCLASS_DESC = "L" + HERO_SUBCLASS + ";";
    private static final String BRIDGE = "dev/spdmaker/bridge/HeroArchetypes";
    private static final String BUNDLE_DESC = "Lcom/watabou/utils/Bundle;";
    private static final String BASE_DESC = "(" + HERO_DESC + ")" + HERO_DESC;
    private static final String VALUES_DESC = "()[" + HERO_DESC;
    private static final String SLOT = "SPD_MODDED";
    private static final int TALENT_SLOTS = 64;
    private static final int NO_SUBCLASS_ICON = 127; // HeroIcon.NONE in the pinned game

    private final Set<String> patched = new LinkedHashSet<>();

    @Override
    public void process(FabricLauncher launcher, Function<String, ClassNode> source, Consumer<ClassNode> emit) {
        patch(source, emit, "actors/hero/HeroClass", node -> {
            extendEnum(node, 6, 1, slot -> SLOT, "(Ljava/lang/String;I[" + HERO_SUBCLASS_DESC + ")V", 8,
                    args -> {
                        args.add(new InsnNode(ICONST_2));
                        args.add(new TypeInsnNode(ANEWARRAY, HERO_SUBCLASS));
                        appendSubclass(args, ICONST_0, "BERSERKER");
                        appendSubclass(args, ICONST_1, "GLADIATOR");
                    });
            mapSwitches(node, "masteryBadge");
        });
        patch(source, emit, "actors/hero/HeroSubClass", node ->
                extendEnum(node, 13, 1, slot -> SLOT, "(Ljava/lang/String;II)V", 5,
                        args -> args.add(pushInt(NO_SUBCLASS_ICON))));

        // The real, shared desktop/mobile scene and both random-selection routes.
        patch(source, emit, "scenes/HeroSelectScene", node -> {
            replaceValues(node, "selectable", 1);
            resizeSelection(node);
        });
        patch(source, emit, "scenes/HeroSelectScene$GameOptions", node -> replaceValues(node, "selectable", 1));
        patch(source, emit, "scenes/HeroSelectScene$GameOptions$4", node -> replaceValues(node, "selectable", 1));
        patch(source, emit, "scenes/HeroSelectScene$GameOptions$WndRandomize$5", node -> replaceValues(node, "selectable", 1));

        // Don't change save slot capacity, disguise RNG, or the pool of vanilla talents.
        patch(source, emit, "GamesInProgress", node -> replaceValues(node, "builtins", 1));
        patch(source, emit, "actors/buffs/HeroDisguise", node -> {
            replaceValues(node, "builtins", 1);
            mapHeroReads(node, "fx", false, 2);
        });
        patch(source, emit, "items/scrolls/exotic/ScrollOfMetamorphosis$WndMetamorphReplace",
                node -> replaceValues(node, "builtins", 1));

        patch(source, emit, "Badges", node -> {
            mapSwitches(node, "validateMastery");
            mapHeroReads(node, "validateBossSlain", false, 1);
            mapHeroReads(node, "validateVictory", false, 1);
            replaceValues(node, "builtins", 2);
        });
        // Bones only choose a vanilla remains item. Rankings retain the ID in their nested Hero snapshot.
        patch(source, emit, "Bones", node -> mapClassField(node, "leave", GETSTATIC));
        patch(source, emit, "Rankings$Record", HeroClassPatch::patchRankingRecord);

        // Preserve the actual seventh enum on Hero. Only normalize individual Warrior-rule reads.
        patch(source, emit, "actors/hero/Hero", node -> mapHeroReads(node, "rest", true, 1));
        patch(source, emit, "actors/hero/Talent", node -> {
            extendEnum(node, 160, TALENT_SLOTS, slot -> "SPD_MOD_TALENT_" + slot, "(Ljava/lang/String;III)V", 6,
                    args -> {
                        args.add(new InsnNode(ICONST_0)); // Valid fallback icon until bound.
                        args.add(new InsnNode(ICONST_0)); // Unbound slots cannot be upgraded.
                    });
            mapHeroReads(node, "onTalentUpgraded", true, 1);
        });
        patch(source, emit, "actors/buffs/HoldFast", node -> mapHeroReads(node, "armorBonus", true, 1));
        patch(source, emit, "items/BrokenSeal$WarriorShield", node -> mapHeroReads(node, "maxShield", true, 1));
        patch(source, emit, "items/armor/Armor", node -> mapHeroReads(node, null, true, 2));
        patch(source, emit, "windows/WndUpgrade", node -> mapHeroReads(node, null, true, 1));
        patch(source, emit, "items/armor/ClassArmor", node -> mapSwitches(node, "upgrade"));
        patch(source, emit, "actors/mobs/npcs/Blacksmith", node -> mapSwitches(node, null));
        patch(source, emit, "actors/mobs/npcs/Wandmaker", node -> mapSwitches(node, null));
        patch(source, emit, "actors/mobs/npcs/Shopkeeper", node -> mapHeroReads(node, "chatText", false, 1));
        patch(source, emit, "actors/mobs/npcs/VaultMirror", node -> mapSwitches(node, "createReward"));
        patch(source, emit, "actors/mobs/npcs/VaultMirror$1", node -> mapSwitches(node, "call"));
        patch(source, emit, "ui/Icons", node -> mapSwitches(node, "get"));
    }

    void export(Path output, GameTransformer transformer) throws IOException {
        for (String internalName : patched) {
            Path target = output.resolve(internalName + ".class");
            Files.createDirectories(target.getParent());
            Files.write(target, transformer.transform(internalName.replace('/', '.')));
        }
    }

    private void patch(Function<String, ClassNode> source, Consumer<ClassNode> emit,
            String relativeName, Consumer<ClassNode> action) {
        ClassNode node = source.apply((SPD + relativeName).replace('/', '.'));
        if (node == null) throw new IllegalStateException("Missing SPD hero patch target: " + relativeName);
        action.accept(node);
        emit.accept(node);
        patched.add(node.name);
    }

    private static void extendEnum(ClassNode node, int builtins, int slots, IntFunction<String> slotName,
            String constructorDesc, int constructorStack, Consumer<InsnList> arguments) {
        check(node.name, "built-in enum count", (int) node.fields.stream().filter(f -> (f.access & ACC_ENUM) != 0).count(), builtins);
        String enumDesc = "L" + node.name + ";";
        String valuesDesc = "()[" + enumDesc;
        method(node, "<init>", constructorDesc);
        MethodNode init = method(node, "<clinit>", "()V");
        MethodNode values = method(node, "$values", valuesDesc);
        InsnList constructors = new InsnList();
        InsnList append = new InsnList();
        // Leave the original constants and array entries intact; ordinal equals the appended index.
        for (int slot = 0; slot < slots; slot++) {
            String name = slotName.apply(slot);
            int ordinal = builtins + slot;
            node.fields.add(new FieldNode(ACC_PUBLIC | ACC_STATIC | ACC_FINAL | ACC_ENUM, name, enumDesc, null, null));
            constructors.add(new TypeInsnNode(NEW, node.name));
            constructors.add(new InsnNode(DUP));
            constructors.add(new LdcInsnNode(name));
            constructors.add(pushInt(ordinal));
            arguments.accept(constructors);
            constructors.add(new MethodInsnNode(INVOKESPECIAL, node.name, "<init>", constructorDesc, false));
            constructors.add(new FieldInsnNode(PUTSTATIC, node.name, name, enumDesc));

            append.add(new InsnNode(DUP));
            append.add(pushInt(ordinal));
            append.add(new FieldInsnNode(GETSTATIC, node.name, name, enumDesc));
            append.add(new InsnNode(AASTORE));
        }

        int factories = 0;
        for (AbstractInsnNode insn : init.instructions.toArray()) {
            if (!call(insn, INVOKESTATIC, node.name, "$values", valuesDesc)) continue;
            init.instructions.insertBefore(insn, constructors);
            factories++;
        }
        check(node.name, "enum factory", factories, 1);
        init.maxStack = Math.max(init.maxStack, constructorStack);

        int capacities = 0;
        int returns = 0;
        for (AbstractInsnNode insn : values.instructions.toArray()) {
            AbstractInsnNode next = nextInstruction(insn);
            if ((insn.getOpcode() == BIPUSH || insn.getOpcode() == SIPUSH) && ((IntInsnNode) insn).operand == builtins
                    && next instanceof TypeInsnNode
                    && next.getOpcode() == ANEWARRAY && ((TypeInsnNode) next).desc.equals(node.name)) {
                values.instructions.set(insn, pushInt(builtins + slots));
                capacities++;
            } else if (insn.getOpcode() == ARETURN) {
                values.instructions.insertBefore(insn, append);
                returns++;
            }
        }
        check(node.name, "enum values capacity", capacities, 1);
        check(node.name, "enum values return", returns, 1);
        values.maxStack = Math.max(values.maxStack, 4);
    }

    private static AbstractInsnNode pushInt(int value) {
        if (value >= -1 && value <= 5) return new InsnNode(ICONST_0 + value);
        if (value >= Byte.MIN_VALUE && value <= Byte.MAX_VALUE) return new IntInsnNode(BIPUSH, value);
        if (value >= Short.MIN_VALUE && value <= Short.MAX_VALUE) return new IntInsnNode(SIPUSH, value);
        return new LdcInsnNode(value);
    }

    private static void appendSubclass(InsnList constructor, int index, String name) {
        constructor.add(new InsnNode(DUP));
        constructor.add(new InsnNode(index));
        constructor.add(new FieldInsnNode(GETSTATIC, HERO_SUBCLASS, name, HERO_SUBCLASS_DESC));
        constructor.add(new InsnNode(AASTORE));
    }

    private static void replaceValues(ClassNode node, String replacement, int expected) {
        int changes = 0;
        for (MethodNode method : node.methods) {
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (!call(insn, INVOKESTATIC, HERO_CLASS, "values", VALUES_DESC)) continue;
                method.instructions.set(insn, bridge(replacement, VALUES_DESC));
                changes++;
            }
        }
        check(node.name, "enum value consumers", changes, expected);
    }

    private static void mapSwitches(ClassNode node, String methodName) {
        int changes = 0;
        for (MethodNode method : node.methods) {
            if (methodName != null && !method.name.equals(methodName)) continue;
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (!call(insn, INVOKEVIRTUAL, HERO_CLASS, "ordinal", "()I")) continue;
                method.instructions.insertBefore(insn, bridge("base", BASE_DESC));
                changes++;
            }
        }
        check(node.name, "Warrior switch " + methodName, changes, 1);
    }

    private static void mapHeroReads(ClassNode node, String methodName, boolean comparisonOnly, int expected) {
        int changes = 0;
        for (MethodNode method : node.methods) {
            if (methodName != null && !method.name.equals(methodName)) continue;
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (!field(insn, GETFIELD, SPD + "actors/hero/Hero", "heroClass", HERO_DESC)) continue;
                if (comparisonOnly && !field(nextInstruction(insn), GETSTATIC, HERO_CLASS, "WARRIOR", HERO_DESC)) continue;
                method.instructions.insert(insn, bridge("base", BASE_DESC));
                changes++;
            }
        }
        check(node.name, "Warrior rule reads " + methodName, changes, expected);
    }

    private static void mapClassField(ClassNode node, String target, int opcode) {
        int changes = 0;
        for (MethodNode method : node.methods) {
            if (!method.name.equals(target)) continue;
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (!field(insn, opcode, node.name, "heroClass", HERO_DESC)) continue;
                method.instructions.insert(insn, bridge("base", BASE_DESC));
                changes++;
            }
        }
        check(node.name, "serialized enum read " + target, changes, 1);
    }

    private static void patchRankingRecord(ClassNode node) {
        mapClassField(node, "storeInBundle", GETFIELD);
        MethodNode restore = method(node, "restoreFromBundle", "(" + BUNDLE_DESC + ")V");
        int returns = 0;
        for (AbstractInsnNode insn : restore.instructions.toArray()) {
            if (insn.getOpcode() != RETURN) continue;
            InsnList resolve = new InsnList();
            resolve.add(new VarInsnNode(ALOAD, 0));
            resolve.add(new InsnNode(DUP));
            resolve.add(new FieldInsnNode(GETFIELD, node.name, "heroClass", HERO_DESC));
            resolve.add(new VarInsnNode(ALOAD, 0));
            resolve.add(new FieldInsnNode(GETFIELD, node.name, "gameData", BUNDLE_DESC));
            resolve.add(bridge("restoreRankingClass", "(" + HERO_DESC + BUNDLE_DESC + ")" + HERO_DESC));
            resolve.add(new FieldInsnNode(PUTFIELD, node.name, "heroClass", HERO_DESC));
            restore.instructions.insertBefore(insn, resolve);
            returns++;
        }
        check(node.name, "ranking restore return", returns, 1);
        restore.maxStack = Math.max(restore.maxStack, 3);
    }

    private static void resizeSelection(ClassNode node) {
        MethodNode create = method(node, "create", "()V");
        int portrait = 0;
        int landscape = 0;
        for (AbstractInsnNode insn : create.instructions.toArray()) {
            if (!(insn instanceof IntInsnNode) || insn.getOpcode() != BIPUSH
                    || nextInstruction(insn).getOpcode() != ISTORE) continue;
            int pixels = ((IntInsnNode) insn).operand;
            if (pixels == 20) portrait++;
            else if (pixels == 35) landscape++;
            else continue;
            InsnList fit = new InsnList();
            fit.add(new VarInsnNode(FLOAD, 1)); // create()'s width after display insets
            fit.add(bridge("selectionWidth", "(IF)I"));
            create.instructions.insert(insn, fit);
        }
        check(node.name, "portrait hero button width", portrait, 1);
        check(node.name, "landscape hero button width", landscape, 1);
        create.maxStack = Math.max(create.maxStack, 2);
    }

    private static AbstractInsnNode nextInstruction(AbstractInsnNode insn) {
        do { insn = insn.getNext(); } while (insn != null && insn.getOpcode() < 0);
        return insn;
    }

    private static MethodInsnNode bridge(String name, String descriptor) {
        return new MethodInsnNode(INVOKESTATIC, BRIDGE, name, descriptor, false);
    }

    private static MethodNode method(ClassNode node, String name, String descriptor) {
        return node.methods.stream().filter(m -> name.equals(m.name) && descriptor.equals(m.desc)).findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing SPD hero patch method: " + node.name + '.' + name + descriptor));
    }

    private static boolean call(AbstractInsnNode insn, int opcode, String owner, String name, String desc) {
        if (!(insn instanceof MethodInsnNode) || insn.getOpcode() != opcode) return false;
        MethodInsnNode method = (MethodInsnNode) insn;
        return method.owner.equals(owner) && method.name.equals(name) && method.desc.equals(desc);
    }

    private static boolean field(AbstractInsnNode insn, int opcode, String owner, String name, String desc) {
        if (!(insn instanceof FieldInsnNode) || insn.getOpcode() != opcode) return false;
        FieldInsnNode field = (FieldInsnNode) insn;
        return field.owner.equals(owner) && field.name.equals(name) && field.desc.equals(desc);
    }

    private static void check(String owner, String target, int found, int expected) {
        if (found != expected) throw new IllegalStateException("Unsupported SPD bytecode: " + owner + ' ' + target
                + " (expected " + expected + ", found " + found + ')');
    }
}
