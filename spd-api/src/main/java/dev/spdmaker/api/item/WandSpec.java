package dev.spdmaker.api.item;

import static dev.spdmaker.api.item.EquipmentEffects.*;

/** Definition for a registered wand. */
public final class WandSpec extends ItemSpec {
    public final int initialCharges;
    public final int maxCharges;
    public final int minDmg;
    public final int maxDmg;
    public final int perLvl;
    public final String zapVfx;
    public final int zapColor;
    public final CollisionFlags collisionFlags;
    public final CellEffect onZap;
    public final BattlemageHit onBattlemageHit;
    public final CellEffect onCursedZap;

    private WandSpec(Builder b) {
        super(Kind.WAND, b);
        initialCharges = b.initialCharges;
        maxCharges = b.maxCharges;
        minDmg = b.minDmg;
        maxDmg = b.maxDmg;
        perLvl = b.perLvl;
        zapVfx = b.zapVfx;
        zapColor = b.zapColor;
        collisionFlags = b.collisionFlags;
        onZap = b.onZap;
        onBattlemageHit = b.onBattlemageHit;
        onCursedZap = b.onCursedZap;
        range(minDmg, maxDmg);
        if (initialCharges == 0 || maxCharges < initialCharges || zapColor > 0xFFFFFF) {
            throw new IllegalArgumentException("Invalid wand charges or RGB color");
        }
    }
    public enum CollisionFlags { PROJECTILE, STOP_TARGET, STOP_SOLID, MAGIC_BOLT }

    public static final class Builder extends ItemSpec.Builder<Builder> {
        private int initialCharges = 2;
        private int maxCharges = 10;
        private int minDmg = 0;
        private int maxDmg = 0;
        private int perLvl = 0;
        private String zapVfx = "magic_missile";
        private int zapColor = 0xFFFFFF;
        private CollisionFlags collisionFlags = CollisionFlags.MAGIC_BOLT;
        private CellEffect onZap;
        private BattlemageHit onBattlemageHit;
        private CellEffect onCursedZap;

        public Builder initialCharges(int value) { initialCharges = nonnegative(value); return this; }
        public Builder maxCharges(int value) { maxCharges = nonnegative(value); return this; }
        public Builder minDmg(int value) { minDmg = nonnegative(value); return this; }
        public Builder maxDmg(int value) { maxDmg = nonnegative(value); return this; }
        public Builder perLvl(int value) { perLvl = nonnegative(value); return this; }
        public Builder zapVfx(String value) { zapVfx = java.util.Objects.requireNonNull(value); return this; }
        public Builder zapColor(int value) { zapColor = nonnegative(value); return this; }
        public Builder collisionFlags(CollisionFlags value) { collisionFlags = java.util.Objects.requireNonNull(value); return this; }
        public Builder onZap(CellEffect value) { onZap = value; return this; }
        public Builder onBattlemageHit(BattlemageHit value) { onBattlemageHit = value; return this; }
        public Builder onCursedZap(CellEffect value) { onCursedZap = value; return this; }
        @Override protected Builder self() { return this; }
        @Override public WandSpec build() { return new WandSpec(this); }
    }
}
