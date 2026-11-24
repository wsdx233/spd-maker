package dev.spdmaker.api.world;

import dev.spdmaker.api.ModState;

/** Overrides for a buff application; unset fields preserve native defaults. */
public final class BuffOptions {
    public static final BuffOptions DEFAULT = new BuffOptions(null, null, null, null);
    public final Float duration, power;
    public final Integer stacks;
    public final ModState state;

    public BuffOptions(Float duration, Float power, Integer stacks, ModState state) {
        if (duration != null && (!Float.isFinite(duration) || duration < 0))
            throw new IllegalArgumentException("Invalid buff duration");
        if (power != null && !Float.isFinite(power)) throw new IllegalArgumentException("Invalid buff power");
        if (stacks != null && stacks < 1) throw new IllegalArgumentException("Invalid buff stacks");
        this.duration = duration;
        this.power = power;
        this.stacks = stacks;
        this.state = state;
    }

    public static BuffOptions duration(float duration) { return DEFAULT.withDuration(duration); }
    public BuffOptions withDuration(float value) { return new BuffOptions(value, power, stacks, state); }
    public BuffOptions withPower(float value) { return new BuffOptions(duration, value, stacks, state); }
    public BuffOptions withStacks(int value) { return new BuffOptions(duration, power, value, state); }
    public BuffOptions withState(ModState value) { return new BuffOptions(duration, power, stacks, value); }
}
