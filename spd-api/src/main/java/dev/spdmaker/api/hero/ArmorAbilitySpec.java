package dev.spdmaker.api.hero;

import dev.spdmaker.api.world.Targeting;

import java.util.List;
import java.util.Objects;

/** An ID-bound class armor action and its associated fourth-tier talents. */
public final class ArmorAbilitySpec {
    public final String icon;
    public final float chargeCost;
    public final Targeting targeting;
    public final List<String> tier4Talents;
    /** Non-cell activations receive the hero's own cell. */
    public final HeroEffects.Activate onActivate;

    private ArmorAbilitySpec(Builder b) {
        icon = b.icon; chargeCost = b.chargeCost; targeting = b.targeting;
        tier4Talents = b.tier4Talents; onActivate = Objects.requireNonNull(b.onActivate, "onActivate");
    }

    public static final class Builder {
        private String icon;
        private float chargeCost = 35;
        private Targeting targeting = Targeting.NONE;
        private List<String> tier4Talents = List.of();
        private HeroEffects.Activate onActivate;
        public Builder icon(String v) { icon = HeroSpec.icon(v); return this; }
        public Builder chargeCost(float v) {
            if (!(v >= 0 && v <= 100)) throw new IllegalArgumentException("Invalid armor ability charge cost");
            chargeCost = v; return this;
        }
        public Builder targeting(Targeting v) {
            if (Objects.requireNonNull(v) == Targeting.ITEM) throw new IllegalArgumentException("Armor abilities cannot target items");
            targeting = v; return this;
        }
        public Builder tier4Talents(List<String> v) { tier4Talents = HeroSpec.ids(List.copyOf(v), 3); return this; }
        public Builder onActivate(HeroEffects.Activate v) { onActivate = v; return this; }
        public ArmorAbilitySpec build() { return new ArmorAbilitySpec(this); }
    }
}
