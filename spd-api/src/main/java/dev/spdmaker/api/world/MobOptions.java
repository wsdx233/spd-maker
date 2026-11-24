package dev.spdmaker.api.world;

/** Overrides for a spawned mob; null fields preserve native defaults. */
public final class MobOptions {
    public static final MobOptions DEFAULT = new MobOptions(null, null);
    public final Integer hp;
    public final ActorHandle.Alignment alignment;

    public MobOptions(Integer hp, ActorHandle.Alignment alignment) {
        if (hp != null && hp < 1) throw new IllegalArgumentException("Mob health must be positive");
        this.hp = hp;
        this.alignment = alignment;
    }
}
