package dev.spdmaker.api.item;

import static dev.spdmaker.api.item.EquipmentEffects.*;

/** Definition for a registered missile. */
public final class MissileSpec extends ItemSpec {
    public final int tier;
    public final int minDmg;
    public final int maxDmg;
    public final int perLvl;
    public final float durability;
    public final int minQuantity;
    public final int maxQuantity;
    public final boolean stickToEnemy;
    public final CellEffect onThrow;
    public final MissileHit onHit;
    public final CellEffect onMiss;
    public final CellEffect onBreak;

    private MissileSpec(Builder b) {
        super(Kind.MISSILE, b);
        tier = b.tier;
        minDmg = b.minDmg;
        maxDmg = b.maxDmg;
        perLvl = b.perLvl;
        durability = b.durability;
        minQuantity = b.minQuantity;
        maxQuantity = b.maxQuantity;
        stickToEnemy = b.stickToEnemy;
        onThrow = b.onThrow;
        onHit = b.onHit;
        onMiss = b.onMiss;
        onBreak = b.onBreak;
        range(minDmg, maxDmg);
        if (durability <= 0) throw new IllegalArgumentException("Missile durability must be positive");
    }

    public static final class Builder extends ItemSpec.Builder<Builder> {
        private int tier = 1;
        private int minDmg = -1;
        private int maxDmg = -1;
        private int perLvl = -1;
        private float durability = 8;
        private int minQuantity = 1;
        private int maxQuantity = 1;
        private boolean stickToEnemy = true;
        private CellEffect onThrow;
        private MissileHit onHit;
        private CellEffect onMiss;
        private CellEffect onBreak;

        public Builder tier(int value) { tier = EquipmentEffects.tier(value); return this; }
        public Builder minDmg(int value) { minDmg = nonnegative(value); return this; }
        public Builder maxDmg(int value) { maxDmg = nonnegative(value); return this; }
        public Builder perLvl(int value) { perLvl = nonnegative(value); return this; }
        public Builder durability(float value) { durability = nonnegative(value); return this; }
        public Builder stickToEnemy(boolean value) { stickToEnemy = value; return this; }
        public Builder onThrow(CellEffect value) { onThrow = value; return this; }
        public Builder onHit(MissileHit value) { onHit = value; return this; }
        public Builder onMiss(CellEffect value) { onMiss = value; return this; }
        public Builder onBreak(CellEffect value) { onBreak = value; return this; }
        public Builder quantityRange(int min, int max) {
            if (min <= 0 || max < min) throw new IllegalArgumentException("Invalid missile quantity range");
            minQuantity = min;
            maxQuantity = max;
            return this;
        }
        @Override protected Builder self() { return this; }
        @Override public MissileSpec build() { return new MissileSpec(this); }
    }
}
