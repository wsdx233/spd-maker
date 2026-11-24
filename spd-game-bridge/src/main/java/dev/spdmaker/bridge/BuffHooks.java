package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Hunger;
import dev.spdmaker.api.BuffSpec.Modifiers;
import dev.spdmaker.api.ModRuntime;

import java.util.function.ToDoubleFunction;

/** Native hook entry points. Modifiers multiply (or add) once per stack. */
public final class BuffHooks {
    private BuffHooks() {}

    private static double multiplier(Char target, ToDoubleFunction<Modifiers> get) {
        if (!ModRuntime.hasBuffs()) return 1;
        double factor = 1;
        for (RegisteredBuff buff : target.buffs(RegisteredBuff.class)) {
            var spec = buff.spec();
            if (spec == null) continue;
            double value = get.applyAsDouble(spec.modifiers);
            if (value == 0) return 0;
            factor = Math.max(Double.MIN_NORMAL, Math.min(Double.MAX_VALUE, factor * Math.pow(value, buff.worldStacks())));
        }
        return factor;
    }

    public static float speed(Char target, float base) {
        return base <= 0 ? base : (float) Math.max(0.000001, Math.min(1e6, base * multiplier(target, m -> m.speedMult)));
    }
    public static int attack(Char target, int base) {
        return base >= Char.INFINITE_ACCURACY ? base : scale(base, multiplier(target, m -> m.attackMult));
    }
    public static int defense(Char target, int base) {
        return base >= Char.INFINITE_EVASION ? base : scale(base, multiplier(target, m -> m.defenseMult));
    }
    private static int scale(int base, double factor) {
        return base <= 0 ? base : (int) Math.min(Integer.MAX_VALUE, Math.round(base * factor));
    }
    public static int view(Char target) {
        if (!ModRuntime.hasBuffs()) return target.viewDistance;
        double distance = target.viewDistance;
        for (RegisteredBuff buff : target.buffs(RegisteredBuff.class)) {
            var spec = buff.spec();
            if (spec != null) distance += (double) spec.modifiers.viewBonus * buff.worldStacks();
        }
        // Native shadow casting accepts at most its precomputed maximum radius.
        return distance == target.viewDistance ? target.viewDistance : (int) Math.max(1, Math.min(12, distance));
    }
    static int melee(Char attacker, Char defender, int damage) {
        if (damage < 0 || !ModRuntime.hasBuffs()) return damage;
        damage = scale(damage, multiplier(attacker, m -> m.damageMult));
        for (RegisteredBuff buff : attacker.buffs(RegisteredBuff.class)) {
            var spec = buff.spec();
            if (spec != null && buff.attached()) damage = buff.damage(spec.onMeleeAttack, defender, damage);
        }
        return damage;
    }
    static int damageTaken(Char target, Char source, int damage) {
        if (damage < 0 || !ModRuntime.hasBuffs()) return damage;
        damage = scale(damage, multiplier(target, m -> m.damageTakenMult));
        for (RegisteredBuff buff : target.buffs(RegisteredBuff.class)) {
            var spec = buff.spec();
            if (spec == null || !buff.attached()) continue;
            damage = (int) Math.max(0, damage - (long) spec.modifiers.flatProtection * buff.worldStacks());
            damage = buff.damage(spec.onDamageTaken, source, damage);
        }
        return damage;
    }
    private static final ThreadLocal<Char> DEATH_CHECK = new ThreadLocal<>();

    static boolean preventDeath(Char target, Char source) {
        if (!ModRuntime.hasBuffs()) return false;
        Char previous = DEATH_CHECK.get();
        if (previous == target) return true;
        DEATH_CHECK.set(target);
        int hp = target.HP;
        boolean prevented = false;
        try {
            for (RegisteredBuff buff : target.buffs(RegisteredBuff.class)) {
                var spec = buff.spec();
                if (spec == null || spec.onDeath == null || !buff.attached()) continue;
                // Permit existing heal/setHp APIs during a provisional resurrection.
                target.HP = Math.max(1, hp);
                if (buff.preventDeath(source)) {
                    prevented = true;
                    return true;
                }
                target.HP = hp;
            }
            return false;
        } finally {
            if (!prevented) target.HP = hp;
            if (previous == null) DEATH_CHECK.remove();
            else DEATH_CHECK.set(previous);
        }
    }
    public static int shielding(Char target, int vanilla) {
        if (!ModRuntime.hasBuffs()) return vanilla;
        long bonus = vanilla;
        for (RegisteredBuff buff : target.buffs(RegisteredBuff.class)) bonus += buff.shielding();
        return (int) Math.min(Integer.MAX_VALUE, bonus);
    }
    public static int absorb(Char target, int damage, Object source) {
        if (damage <= 0 || source instanceof Hunger || !ModRuntime.hasBuffs()) return damage;
        for (RegisteredBuff buff : target.buffs(RegisteredBuff.class)) {
            if (buff.attached()) damage = buff.absorb(damage);
            if (damage == 0) break;
        }
        return damage;
    }
    public static void preserveFlags(Char target) {
        if (target == null || !ModRuntime.hasBuffs()) return;
        for (RegisteredBuff buff : target.buffs(RegisteredBuff.class)) {
            target.rooted |= buff.flagRooted();
            target.flying |= buff.flagFlying();
        }
    }
}
