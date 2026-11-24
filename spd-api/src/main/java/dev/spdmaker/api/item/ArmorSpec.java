package dev.spdmaker.api.item;

import static dev.spdmaker.api.item.EquipmentEffects.*;

/** Definition for a registered armor. */
public final class ArmorSpec extends ItemSpec {
    public final int tier;
    public final int minDr;
    public final int maxDr;
    public final int drPerLvl;
    public final int strReq;
    public final float evasionFactor;
    public final float stealthFactor;
    public final java.util.List<Action> customActions;
    public final Damage onDefenseProc;
    public final Damage onDamageTaken;
    public final Effect onTurn;
    public final Effect onEquip;
    public final Effect onUnequip;
    public final ActionEffect onAction;

    private ArmorSpec(Builder b) {
        super(Kind.ARMOR, b);
        tier = b.tier;
        minDr = b.minDr;
        maxDr = b.maxDr;
        drPerLvl = b.drPerLvl;
        strReq = b.strReq;
        evasionFactor = b.evasionFactor;
        stealthFactor = b.stealthFactor;
        customActions = EquipmentEffects.actions(b.customActions);
        onDefenseProc = b.onDefenseProc;
        onDamageTaken = b.onDamageTaken;
        onTurn = b.onTurn;
        onEquip = b.onEquip;
        onUnequip = b.onUnequip;
        onAction = b.onAction;
        range(minDr, maxDr);
    }

    public static final class Builder extends ItemSpec.Builder<Builder> {
        private int tier = 1;
        private int minDr = -1;
        private int maxDr = -1;
        private int drPerLvl = -1;
        private int strReq = -1;
        private float evasionFactor = 1;
        private float stealthFactor = 1;
        private java.util.List<Action> customActions = new java.util.ArrayList<>();
        private Damage onDefenseProc;
        private Damage onDamageTaken;
        private Effect onTurn;
        private Effect onEquip;
        private Effect onUnequip;
        private ActionEffect onAction;

        public Builder tier(int value) { tier = EquipmentEffects.tier(value); return this; }
        public Builder minDr(int value) { minDr = nonnegative(value); return this; }
        public Builder maxDr(int value) { maxDr = nonnegative(value); return this; }
        public Builder drPerLvl(int value) { drPerLvl = nonnegative(value); return this; }
        public Builder strReq(int value) { strReq = nonnegative(value); return this; }
        public Builder evasionFactor(float value) { evasionFactor = nonnegative(value); return this; }
        public Builder stealthFactor(float value) { stealthFactor = nonnegative(value); return this; }
        public Builder onDefenseProc(Damage value) { onDefenseProc = value; return this; }
        public Builder onDamageTaken(Damage value) { onDamageTaken = value; return this; }
        public Builder onTurn(Effect value) { onTurn = value; return this; }
        public Builder onEquip(Effect value) { onEquip = value; return this; }
        public Builder onUnequip(Effect value) { onUnequip = value; return this; }
        public Builder onAction(ActionEffect value) { onAction = value; return this; }
        public Builder customAction(Action action) { customActions.add(java.util.Objects.requireNonNull(action)); return this; }
        public Builder customActions(Action... actions) { for (Action action : actions) customAction(action); return this; }
        @Override protected Builder self() { return this; }
        @Override public ArmorSpec build() { return new ArmorSpec(this); }
    }
}
