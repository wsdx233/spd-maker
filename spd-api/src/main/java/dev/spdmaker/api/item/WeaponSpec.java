package dev.spdmaker.api.item;

import static dev.spdmaker.api.item.EquipmentEffects.*;

/** Definition for a registered weapon. */
public final class WeaponSpec extends ItemSpec {
    public final int tier;
    public final int minDmg;
    public final int maxDmg;
    public final int minPerLvl;
    public final int maxPerLvl;
    public final float accuracy;
    public final float delay;
    public final int reach;
    public final int defenseFactor;
    public final int strReq;
    public final DuelistAbility duelistAbility;
    public final java.util.List<Action> customActions;
    public final AttackRoll onAttackRoll;
    public final Roll onDamage;
    public final Damage onProc;
    public final Damage onDefense;
    public final Effect onEquip;
    public final Effect onUnequip;
    public final Effect onUpgrade;
    public final ActionEffect onAction;
    public final CellEffect onDuelistAbility;

    private WeaponSpec(Builder b) {
        super(Kind.WEAPON, b);
        tier = b.tier;
        minDmg = b.minDmg;
        maxDmg = b.maxDmg;
        minPerLvl = b.minPerLvl;
        maxPerLvl = b.maxPerLvl;
        accuracy = b.accuracy;
        delay = b.delay;
        reach = b.reach;
        defenseFactor = b.defenseFactor;
        strReq = b.strReq;
        duelistAbility = b.duelistAbility;
        customActions = EquipmentEffects.actions(b.customActions);
        onAttackRoll = b.onAttackRoll;
        onDamage = b.onDamage;
        onProc = b.onProc;
        onDefense = b.onDefense;
        onEquip = b.onEquip;
        onUnequip = b.onUnequip;
        onUpgrade = b.onUpgrade;
        onAction = b.onAction;
        onDuelistAbility = b.onDuelistAbility;
        range(minDmg, maxDmg);
        if (delay <= 0 || reach <= 0) throw new IllegalArgumentException("Weapon delay and reach must be positive");
    }
    public static final class DuelistAbility {
        public final int charge;
        public final float time;
        public final String prompt;

        /** A null prompt activates without opening a cell selector. */
        public DuelistAbility(int charge, float time, String prompt) {
            this.charge = nonnegative(charge);
            this.time = nonnegative(time);
            this.prompt = prompt;
        }
    }

    public static final class Builder extends ItemSpec.Builder<Builder> {
        private int tier = 1;
        private int minDmg = -1;
        private int maxDmg = -1;
        private int minPerLvl = -1;
        private int maxPerLvl = -1;
        private float accuracy = 1;
        private float delay = 1;
        private int reach = 1;
        private int defenseFactor = 0;
        private int strReq = -1;
        private DuelistAbility duelistAbility;
        private java.util.List<Action> customActions = new java.util.ArrayList<>();
        private AttackRoll onAttackRoll;
        private Roll onDamage;
        private Damage onProc;
        private Damage onDefense;
        private Effect onEquip;
        private Effect onUnequip;
        private Effect onUpgrade;
        private ActionEffect onAction;
        private CellEffect onDuelistAbility;

        public Builder tier(int value) { tier = EquipmentEffects.tier(value); return this; }
        public Builder minDmg(int value) { minDmg = nonnegative(value); return this; }
        public Builder maxDmg(int value) { maxDmg = nonnegative(value); return this; }
        public Builder minPerLvl(int value) { minPerLvl = nonnegative(value); return this; }
        public Builder maxPerLvl(int value) { maxPerLvl = nonnegative(value); return this; }
        public Builder accuracy(float value) { accuracy = nonnegative(value); return this; }
        public Builder delay(float value) { delay = nonnegative(value); return this; }
        public Builder reach(int value) { reach = nonnegative(value); return this; }
        public Builder defenseFactor(int value) { defenseFactor = nonnegative(value); return this; }
        public Builder strReq(int value) { strReq = nonnegative(value); return this; }
        public Builder duelistAbility(DuelistAbility value) { duelistAbility = java.util.Objects.requireNonNull(value); return this; }
        public Builder onAttackRoll(AttackRoll value) { onAttackRoll = value; return this; }
        public Builder onDamage(Roll value) { onDamage = value; return this; }
        public Builder onProc(Damage value) { onProc = value; return this; }
        public Builder onDefense(Damage value) { onDefense = value; return this; }
        public Builder onEquip(Effect value) { onEquip = value; return this; }
        public Builder onUnequip(Effect value) { onUnequip = value; return this; }
        public Builder onUpgrade(Effect value) { onUpgrade = value; return this; }
        public Builder onAction(ActionEffect value) { onAction = value; return this; }
        public Builder onDuelistAbility(CellEffect value) { onDuelistAbility = value; return this; }
        public Builder customAction(Action action) { customActions.add(java.util.Objects.requireNonNull(action)); return this; }
        public Builder customActions(Action... actions) { for (Action action : actions) customAction(action); return this; }
        @Override protected Builder self() { return this; }
        @Override public WeaponSpec build() { return new WeaponSpec(this); }
    }
}
