package dev.spdmaker.api;

import java.util.Objects;

/** Presentation for a named, opt-in run modifier. Registration supplies its local ID. */
public final class ChallengeSpec {
    public final String name, desc, icon;

    public ChallengeSpec(String name, String desc, String icon) {
        this.name = requireName(name);
        this.desc = Objects.requireNonNull(desc, "description");
        this.icon = requireIcon(icon);
    }

    public static Builder builder(String name) { return new Builder(name); }

    public static final class Builder {
        private final String name;
        private String desc = "", icon;
        private Builder(String name) { this.name = name; }
        public Builder description(String value) { desc = value; return this; }
        public Builder icon(String png) { icon = png; return this; }
        public ChallengeSpec build() { return new ChallengeSpec(name, desc, icon); }
    }

    static String requireName(String value) {
        Objects.requireNonNull(value, "name");
        if (value.trim().isEmpty()) throw new IllegalArgumentException("Empty display name");
        return value;
    }

    static String requireIcon(String path) {
        if (path != null && (!Names.isResourcePath(path) || !path.endsWith(".png"))) {
            throw new IllegalArgumentException("Icon must be a mod-relative PNG path: " + path);
        }
        return path;
    }
}
