package dev.spdmaker.api;

import java.util.Objects;

/** Presentation for an achievement tracked independently of vanilla badges. */
public final class BadgeSpec {
    public final String name, desc, icon;
    public final int tier;

    public BadgeSpec(String name, String desc, String icon, int tier) {
        this.name = ChallengeSpec.requireName(name);
        this.desc = Objects.requireNonNull(desc, "description");
        this.icon = ChallengeSpec.requireIcon(icon);
        if (tier < 1) throw new IllegalArgumentException("Badge tier must be positive");
        this.tier = tier;
    }

    public static Builder builder(String name) { return new Builder(name); }

    public static final class Builder {
        private final String name;
        private String desc = "", icon;
        private int tier = 1;
        private Builder(String name) { this.name = name; }
        public Builder description(String value) { desc = value; return this; }
        public Builder icon(String png) { icon = png; return this; }
        public Builder tier(int value) { tier = value; return this; }
        public BadgeSpec build() { return new BadgeSpec(name, desc, icon, tier); }
    }
}
