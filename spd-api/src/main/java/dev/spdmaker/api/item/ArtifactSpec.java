package dev.spdmaker.api.item;

import static dev.spdmaker.api.item.EquipmentEffects.*;

/** Definition for a registered artifact. */
public final class ArtifactSpec extends ItemSpec {
    public final int levelCap;
    public final int chargeCap;
    public final int chargeCapPerLvl;
    public final float chargeRate;
    public final float chargeRatePerLvl;
    public final float chargeOnExp;
    public final float chargeOnKill;
    public final int cooldown;
    public final boolean unique;
    public final String activeAction;
    public final int activeCost;
    public final float activeTime;
    public final java.util.List<Action> customActions;
    public final Activate onActivate;
    public final ActionEffect onAction;
    public final Effect onPassiveTurn;
    public final Effect onEquip;
    public final Effect onUnequip;
    public final Effect onUpgrade;
    public final Effect onCursedEffect;
    public final Text statusText;
    public final Text descExtra;
    public final TextEffect onStatusText;
    public final TextEffect onDescExtra;

    private ArtifactSpec(Builder b) {
        super(Kind.ARTIFACT, b);
        levelCap = b.levelCap;
        chargeCap = b.chargeCap;
        chargeCapPerLvl = b.chargeCapPerLvl;
        chargeRate = b.chargeRate;
        chargeRatePerLvl = b.chargeRatePerLvl;
        chargeOnExp = b.chargeOnExp;
        chargeOnKill = b.chargeOnKill;
        cooldown = b.cooldown;
        unique = b.unique;
        activeAction = b.activeAction;
        activeCost = b.activeCost;
        activeTime = b.activeTime;
        customActions = EquipmentEffects.actions(b.customActions);
        onActivate = b.onActivate;
        onAction = b.onAction;
        onPassiveTurn = b.onPassiveTurn;
        onEquip = b.onEquip;
        onUnequip = b.onUnequip;
        onUpgrade = b.onUpgrade;
        onCursedEffect = b.onCursedEffect;
        statusText = b.statusText;
        descExtra = b.descExtra;
        onStatusText = b.onStatusText;
        onDescExtra = b.onDescExtra;
        if (levelCap == 0) throw new IllegalArgumentException("Artifact level cap must be positive");
        for (Action action : customActions) {
            if (action.key.equals(activeAction)) throw new IllegalArgumentException("Duplicate artifact action: " + activeAction);
        }
    }

    public static final class Builder extends ItemSpec.Builder<Builder> {
        private int levelCap = 10;
        private int chargeCap = 0;
        private int chargeCapPerLvl = 0;
        private float chargeRate = 0;
        private float chargeRatePerLvl = 0;
        private float chargeOnExp = 0;
        private float chargeOnKill = 0;
        private int cooldown = 0;
        private boolean unique = true;
        private String activeAction;
        private int activeCost;
        private float activeTime = 1;
        private java.util.List<Action> customActions = new java.util.ArrayList<>();
        private Activate onActivate;
        private ActionEffect onAction;
        private Effect onPassiveTurn;
        private Effect onEquip;
        private Effect onUnequip;
        private Effect onUpgrade;
        private Effect onCursedEffect;
        private Text statusText;
        private Text descExtra;
        private TextEffect onStatusText;
        private TextEffect onDescExtra;

        public Builder levelCap(int value) { levelCap = nonnegative(value); return this; }
        public Builder chargeOnExp(float value) { chargeOnExp = nonnegative(value); return this; }
        public Builder chargeOnKill(float value) { chargeOnKill = nonnegative(value); return this; }
        public Builder cooldown(int value) { cooldown = nonnegative(value); return this; }
        public Builder unique(boolean value) { unique = value; return this; }
        public Builder onActivate(Activate value) { onActivate = value; return this; }
        public Builder onAction(ActionEffect value) { onAction = value; return this; }
        public Builder onPassiveTurn(Effect value) { onPassiveTurn = value; return this; }
        public Builder onEquip(Effect value) { onEquip = value; return this; }
        public Builder onUnequip(Effect value) { onUnequip = value; return this; }
        public Builder onUpgrade(Effect value) { onUpgrade = value; return this; }
        public Builder onCursedEffect(Effect value) { onCursedEffect = value; return this; }
        public Builder statusText(Text value) { statusText = value; return this; }
        public Builder descExtra(Text value) { descExtra = value; return this; }
        public Builder onStatusText(TextEffect value) { onStatusText = value; return this; }
        public Builder onDescExtra(TextEffect value) { onDescExtra = value; return this; }
        public Builder customAction(Action action) { customActions.add(java.util.Objects.requireNonNull(action)); return this; }
        public Builder customActions(Action... actions) { for (Action action : actions) customAction(action); return this; }
        public Builder chargeCap(int base, int perLevel) {
            chargeCap = nonnegative(base);
            chargeCapPerLvl = nonnegative(perLevel);
            return this;
        }
        public Builder chargeRate(float base, float perLevel) {
            chargeRate = nonnegative(base);
            chargeRatePerLvl = nonnegative(perLevel);
            return this;
        }
        public Builder activeAction(String key, int cost, float time) {
            Action action = new Action(key, time);
            EquipmentEffects.actions(java.util.Collections.singletonList(action));
            activeAction = action.key;
            activeCost = nonnegative(cost);
            activeTime = action.time;
            return this;
        }
        @Override protected Builder self() { return this; }
        @Override public ArtifactSpec build() { return new ArtifactSpec(this); }
    }
}
