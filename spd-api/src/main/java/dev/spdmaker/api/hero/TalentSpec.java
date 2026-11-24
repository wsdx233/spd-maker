package dev.spdmaker.api.hero;

import static dev.spdmaker.api.hero.HeroEffects.*;

/** A namespaced talent shared by tree layouts, with callbacks receiving its trained rank. */
public final class TalentSpec {
    public final int tier, maxPoints;
    public final String icon;
    public final Points onUpgrade, onTurn;
    public final Damage onMeleeAttack, onDamageTaken;
    public final ItemEffect onFoodEaten, onPotionUsed, onScrollUsed, onItemIdentified, onWandZap, onArtifactUsed;
    public final Kill onKill;
    public final Description description;
    public final Skill activeSkill;

    private TalentSpec(Builder b) {
        tier = b.tier; maxPoints = b.maxPoints; icon = b.icon;
        onUpgrade = b.onUpgrade; onTurn = b.onTurn; onMeleeAttack = b.onMeleeAttack; onDamageTaken = b.onDamageTaken;
        onFoodEaten = b.onFoodEaten; onPotionUsed = b.onPotionUsed; onScrollUsed = b.onScrollUsed;
        onItemIdentified = b.onItemIdentified; onWandZap = b.onWandZap; onArtifactUsed = b.onArtifactUsed;
        onKill = b.onKill; description = b.description; activeSkill = b.activeSkill;
    }

    public static final class Builder {
        private int tier = 1, maxPoints = 2;
        private String icon;
        private Points onUpgrade, onTurn;
        private Damage onMeleeAttack, onDamageTaken;
        private ItemEffect onFoodEaten, onPotionUsed, onScrollUsed, onItemIdentified, onWandZap, onArtifactUsed;
        private Kill onKill;
        private Description description;
        private Skill activeSkill;
        public Builder tier(int v) { tier = HeroSpec.integer(v, 1, 4, "tier"); return this; }
        public Builder maxPoints(int v) { maxPoints = HeroSpec.integer(v, 1, 4, "maxPoints"); return this; }
        public Builder icon(String v) { icon = HeroSpec.icon(v); return this; }
        public Builder onUpgrade(Points v) { onUpgrade = v; return this; }
        public Builder onTurn(Points v) { onTurn = v; return this; }
        public Builder onMeleeAttack(Damage v) { onMeleeAttack = v; return this; }
        public Builder onDamageTaken(Damage v) { onDamageTaken = v; return this; }
        public Builder onFoodEaten(ItemEffect v) { onFoodEaten = v; return this; }
        public Builder onPotionUsed(ItemEffect v) { onPotionUsed = v; return this; }
        public Builder onScrollUsed(ItemEffect v) { onScrollUsed = v; return this; }
        public Builder onItemIdentified(ItemEffect v) { onItemIdentified = v; return this; }
        public Builder onWandZap(ItemEffect v) { onWandZap = v; return this; }
        public Builder onArtifactUsed(ItemEffect v) { onArtifactUsed = v; return this; }
        public Builder onKill(Kill v) { onKill = v; return this; }
        public Builder description(Description v) { description = v; return this; }
        public Builder activeSkill(Skill v) { activeSkill = v; return this; }
        public TalentSpec build() { return new TalentSpec(this); }
    }
}
