package dev.spdmaker.api.item;

import static dev.spdmaker.api.item.EquipmentEffects.*;

/** Definition for a registered ring. */
public final class RingSpec extends ItemSpec {
    public final boolean identifiedByDefault;
    public final java.util.Map<Stat, Float> statModifiers;
    public final Effect onPassiveTurn;
    public final Damage onMeleeDamage;
    public final Damage onDamageTaken;
    public final Effect onEquip;
    public final Effect onUnequip;

    private RingSpec(Builder b) {
        super(Kind.RING, b);
        identifiedByDefault = b.identifiedByDefault;
        statModifiers = java.util.Map.copyOf(b.statModifiers);
        onPassiveTurn = b.onPassiveTurn;
        onMeleeDamage = b.onMeleeDamage;
        onDamageTaken = b.onDamageTaken;
        onEquip = b.onEquip;
        onUnequip = b.onUnequip;
    }
    public enum Stat {
        SPEED, EVASION, ACCURACY, ATTACK_SPEED, STRENGTH, MAX_HEALTH, MELEE_DAMAGE,
        MISSILE_LEVEL, MISSILE_DURABILITY, CHARGE, WAND_CHARGE, ARTIFACT_CHARGE, ARMOR_CHARGE,
        DAMAGE_TAKEN, ELEMENTAL_RESISTANCE, LOOT, ARCANA
    }

    public static final class Builder extends ItemSpec.Builder<Builder> {
        private boolean identifiedByDefault = false;
        private java.util.Map<Stat, Float> statModifiers = new java.util.EnumMap<>(Stat.class);
        private Effect onPassiveTurn;
        private Damage onMeleeDamage;
        private Damage onDamageTaken;
        private Effect onEquip;
        private Effect onUnequip;

        public Builder identifiedByDefault(boolean value) { identifiedByDefault = value; return this; }
        public Builder onPassiveTurn(Effect value) { onPassiveTurn = value; return this; }
        public Builder onMeleeDamage(Damage value) { onMeleeDamage = value; return this; }
        public Builder onDamageTaken(Damage value) { onDamageTaken = value; return this; }
        public Builder onEquip(Effect value) { onEquip = value; return this; }
        public Builder onUnequip(Effect value) { onUnequip = value; return this; }
        /** Additive strength/max-level damage; other values are fractional changes per effective level. */
        public Builder statModifier(Stat stat, float perLevel) {
            if (!Float.isFinite(perLevel)) throw new IllegalArgumentException("Invalid ring stat modifier");
            statModifiers.put(stat, perLevel);
            return this;
        }
        public Builder statModifiers(java.util.Map<Stat, Float> modifiers) {
            modifiers.forEach(this::statModifier);
            return this;
        }
        @Override protected Builder self() { return this; }
        @Override public RingSpec build() { return new RingSpec(this); }
    }
}
