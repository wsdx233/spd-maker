package dev.spdmaker.api;

/** Defines the optional playable hero. Its combat rules and progression are Warrior-derived. */
public final class HeroArchetype {
    private final String id;
    private final String starterWeaponId;

    public HeroArchetype(String id, String starterWeaponId) {
        this.id = requireQualified(id);
        this.starterWeaponId = requireQualified(starterWeaponId);
    }

    /** Qualified content ID persisted in saves; translations use {@code id + ".name"} and {@code id + ".desc"}. */
    public String id() {
        return id;
    }

    /** Qualified ID of the registered starting melee weapon. */
    public String starterWeaponId() {
        return starterWeaponId;
    }

    private static String requireQualified(String id) {
        int separator = id == null ? -1 : id.indexOf(':');
        if (separator < 0 || !Names.isModId(id.substring(0, separator))
                || !Names.isContentKey(id.substring(separator + 1))) {
            throw new IllegalArgumentException("Invalid qualified content ID: " + id);
        }
        return id;
    }
}
