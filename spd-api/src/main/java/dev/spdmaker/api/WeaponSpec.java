package dev.spdmaker.api;

/** A fixed melee weapon definition; runtime sprite IDs are never written to saves. */
public final class WeaponSpec {
    public final String id;
    public final String texture;
    public final int tier;
    public final int imageId;

    WeaponSpec(String id, String texture, int tier, int imageId) {
        this.id = id;
        this.texture = texture;
        this.tier = tier;
        this.imageId = imageId;
    }
}
