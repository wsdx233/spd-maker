package dev.spdmaker.api.hero;

import java.util.List;

import static dev.spdmaker.api.hero.HeroEffects.*;

/** Namespaced subclass, normally chosen with a Tengus Mask. */
public final class SubclassSpec {
    public final String icon;
    public final List<String> tier3Talents;
    public final Effect onChoose, onTurn;
    public final Damage onMeleeAttack, onDamageTaken;
    public final Kill onKill;
    public final Skill activeSkill;

    private SubclassSpec(Builder b) {
        icon = b.icon; tier3Talents = b.tier3Talents;
        onChoose = b.onChoose; onTurn = b.onTurn; onMeleeAttack = b.onMeleeAttack;
        onDamageTaken = b.onDamageTaken; onKill = b.onKill; activeSkill = b.activeSkill;
    }

    public static final class Builder {
        private String icon;
        private List<String> tier3Talents = List.of();
        private Effect onChoose, onTurn;
        private Damage onMeleeAttack, onDamageTaken;
        private Kill onKill;
        private Skill activeSkill;
        public Builder icon(String v) { icon = HeroSpec.icon(v); return this; }
        public Builder tier3Talents(List<String> v) { tier3Talents = HeroSpec.ids(List.copyOf(v), 3); return this; }
        public Builder onChoose(Effect v) { onChoose = v; return this; }
        public Builder onTurn(Effect v) { onTurn = v; return this; }
        public Builder onMeleeAttack(Damage v) { onMeleeAttack = v; return this; }
        public Builder onDamageTaken(Damage v) { onDamageTaken = v; return this; }
        public Builder onKill(Kill v) { onKill = v; return this; }
        public Builder activeSkill(Skill v) { activeSkill = v; return this; }
        public SubclassSpec build() { return new SubclassSpec(this); }
    }
}
