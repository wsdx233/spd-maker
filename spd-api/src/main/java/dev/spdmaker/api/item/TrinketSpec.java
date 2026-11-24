package dev.spdmaker.api.item;

import static dev.spdmaker.api.item.EquipmentEffects.*;

/** Definition for a registered trinket. */
public final class TrinketSpec extends ItemSpec {
    public final int levelCap;
    public final int upgradeEnergy;
    public final int upgradeEnergyPerLvl;
    public final Effect onPassiveTurn;
    public final LootEffect onLootRolled;
    public final MobEffect onMobSpawned;
    public final Text descExtra;
    public final TextEffect onDescExtra;

    private TrinketSpec(Builder b) {
        super(Kind.TRINKET, b);
        levelCap = b.levelCap;
        upgradeEnergy = b.upgradeEnergy;
        upgradeEnergyPerLvl = b.upgradeEnergyPerLvl;
        onPassiveTurn = b.onPassiveTurn;
        onLootRolled = b.onLootRolled;
        onMobSpawned = b.onMobSpawned;
        descExtra = b.descExtra;
        onDescExtra = b.onDescExtra;
    }

    public static final class Builder extends ItemSpec.Builder<Builder> {
        private int levelCap = 3;
        private int upgradeEnergy = 6;
        private int upgradeEnergyPerLvl = 6;
        private Effect onPassiveTurn;
        private LootEffect onLootRolled;
        private MobEffect onMobSpawned;
        private Text descExtra;
        private TextEffect onDescExtra;

        public Builder levelCap(int value) { levelCap = nonnegative(value); return this; }
        public Builder onPassiveTurn(Effect value) { onPassiveTurn = value; return this; }
        public Builder onLootRolled(LootEffect value) { onLootRolled = value; return this; }
        public Builder onMobSpawned(MobEffect value) { onMobSpawned = value; return this; }
        public Builder descExtra(Text value) { descExtra = value; return this; }
        public Builder onDescExtra(TextEffect value) { onDescExtra = value; return this; }
        public Builder upgradeEnergy(int base, int perLevel) {
            upgradeEnergy = nonnegative(base);
            upgradeEnergyPerLvl = nonnegative(perLevel);
            return this;
        }
        @Override protected Builder self() { return this; }
        @Override public TrinketSpec build() { return new TrinketSpec(this); }
    }
}
