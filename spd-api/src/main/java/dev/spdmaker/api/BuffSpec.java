package dev.spdmaker.api;

/** A timed positive effect that absorbs a fixed amount of damage per melee hit. */
public final class BuffSpec {
    public final String id;
    public final float duration;
    public final int meleeProtection;

    BuffSpec(String id, float duration, int meleeProtection) {
        this.id = id;
        this.duration = duration;
        this.meleeProtection = meleeProtection;
    }
}
