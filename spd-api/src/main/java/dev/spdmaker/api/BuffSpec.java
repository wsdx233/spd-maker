package dev.spdmaker.api;

import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ActorHandle;
import dev.spdmaker.api.world.BuffHandle;

import java.util.Objects;

/** Immutable registered effect definition. */
public final class BuffSpec {
    public enum Type { POSITIVE, NEGATIVE, NEUTRAL }
    public enum Kind { TIMED, PERSISTENT, SHIELD, COUNTER }
    public enum StackMode { REFRESH, EXTEND, STACK, MAX }

    @FunctionalInterface public interface Effect { void run(ActionContext ctx, BuffHandle buff); }
    @FunctionalInterface public interface Damage { int apply(ActionContext ctx, BuffHandle buff, ActorHandle other, int damage); }
    @FunctionalInterface public interface Death { boolean prevent(ActionContext ctx, BuffHandle buff, ActorHandle source); }
    @FunctionalInterface public interface IconText { String text(BuffHandle buff); }

    public static final class Modifiers {
        public static final Modifiers NONE = new Modifiers(1, 1, 1, 1, 1, 0, 0, false, false, false, false);
        public final float speedMult, attackMult, defenseMult, damageMult, damageTakenMult;
        public final int flatProtection, viewBonus;
        public final boolean invisible, flying, paralyzed, rooted;

        public Modifiers(float speedMult, float attackMult, float defenseMult, float damageMult,
                         float damageTakenMult, int flatProtection, int viewBonus,
                         boolean invisible, boolean flying, boolean paralyzed, boolean rooted) {
            if (speedMult <= 0 || flatProtection < 0) throw new IllegalArgumentException("Invalid buff modifier");
            this.speedMult = nonnegative(speedMult);
            this.attackMult = nonnegative(attackMult);
            this.defenseMult = nonnegative(defenseMult);
            this.damageMult = nonnegative(damageMult);
            this.damageTakenMult = nonnegative(damageTakenMult);
            this.flatProtection = flatProtection;
            this.viewBonus = viewBonus;
            this.invisible = invisible;
            this.flying = flying;
            this.paralyzed = paralyzed;
            this.rooted = rooted;
        }
    }

    public final String id, icon;
    public final float duration, power;
    public final int meleeProtection, maxStacks;
    public final Integer tint;
    public final Type type;
    public final Kind kind;
    public final StackMode stackMode;
    public final Modifiers modifiers;
    public final Effect onAttach, onDetach, onTurn;
    public final Damage onMeleeAttack, onDamageTaken;
    public final Death onDeath;
    public final IconText iconText;

    BuffSpec(String id, float duration, int meleeProtection) {
        this(id, builder().duration(duration).meleeProtection(meleeProtection).stackMode(StackMode.MAX));
    }

    private BuffSpec(String id, Builder b) {
        this(id, b.duration, b.power, b.meleeProtection, b.maxStacks, b.tint, b.type, b.kind, b.stackMode,
                b.icon, b.modifiers, b.onAttach, b.onDetach, b.onTurn, b.onMeleeAttack, b.onDamageTaken, b.onDeath, b.iconText);
    }

    private BuffSpec(String id, float duration, float power, int meleeProtection, int maxStacks, Integer tint,
                     Type type, Kind kind, StackMode stackMode, String icon, Modifiers modifiers,
                     Effect onAttach, Effect onDetach, Effect onTurn, Damage onMeleeAttack, Damage onDamageTaken,
                     Death onDeath, IconText iconText) {
        this.id = id;
        this.duration = nonnegative(duration);
        this.power = nonnegative(power);
        if (meleeProtection < 0 || maxStacks < 1 || tint != null && (tint < 0 || tint > 0xffffff))
            throw new IllegalArgumentException("Invalid buff protection, stack limit, or tint");
        this.meleeProtection = meleeProtection;
        this.maxStacks = maxStacks;
        this.tint = tint;
        this.type = Objects.requireNonNull(type);
        this.kind = Objects.requireNonNull(kind);
        this.stackMode = Objects.requireNonNull(stackMode);
        this.icon = icon;
        this.modifiers = Objects.requireNonNull(modifiers);
        this.onAttach = onAttach;
        this.onDetach = onDetach;
        this.onTurn = onTurn;
        this.onMeleeAttack = onMeleeAttack;
        this.onDamageTaken = onDamageTaken;
        this.onDeath = onDeath;
        this.iconText = iconText;
    }

    public BuffSpec withId(String id) {
        return new BuffSpec(Objects.requireNonNull(id), duration, power, meleeProtection, maxStacks, tint,
                type, kind, stackMode, icon, modifiers, onAttach, onDetach, onTurn, onMeleeAttack, onDamageTaken, onDeath, iconText);
    }

    private static float nonnegative(float value) {
        if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException("Expected a finite nonnegative value");
        return value;
    }

    public static Builder builder() { return new Builder(); }
    public static final class Builder {
        private float duration = 5, power = 1;
        private int meleeProtection, maxStacks = Integer.MAX_VALUE;
        private Integer tint;
        private Type type = Type.POSITIVE;
        private Kind kind = Kind.TIMED;
        private StackMode stackMode = StackMode.REFRESH;
        private String icon;
        private Modifiers modifiers = Modifiers.NONE;
        private Effect onAttach, onDetach, onTurn;
        private Damage onMeleeAttack, onDamageTaken;
        private Death onDeath;
        private IconText iconText;

        public Builder duration(float value) { duration = value; return this; }
        public Builder power(float value) { power = value; return this; }
        public Builder meleeProtection(int value) { meleeProtection = value; return this; }
        public Builder maxStacks(int value) { maxStacks = value; return this; }
        public Builder tint(Integer value) { tint = value; return this; }
        public Builder type(Type value) { type = value; return this; }
        public Builder kind(Kind value) { kind = value; return this; }
        public Builder stackMode(StackMode value) { stackMode = value; return this; }
        /** Native BuffIndicator constant or a resolved virtual PNG resource. */
        public Builder icon(String value) { icon = value; return this; }
        public Builder modifiers(Modifiers value) { modifiers = value; return this; }
        public Builder onAttach(Effect value) { onAttach = value; return this; }
        public Builder onDetach(Effect value) { onDetach = value; return this; }
        public Builder onTurn(Effect value) { onTurn = value; return this; }
        public Builder onMeleeAttack(Damage value) { onMeleeAttack = value; return this; }
        public Builder onDamageTaken(Damage value) { onDamageTaken = value; return this; }
        public Builder onDeath(Death value) { onDeath = value; return this; }
        public Builder iconText(IconText value) { iconText = value; return this; }
        public BuffSpec build() { return new BuffSpec(null, this); }
    }
}
