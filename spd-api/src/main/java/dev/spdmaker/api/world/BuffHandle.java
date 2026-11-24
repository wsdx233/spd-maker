package dev.spdmaker.api.world;

import dev.spdmaker.api.ModState;

public interface BuffHandle {
    String contentId();
    /** Remaining turns, or positive infinity for an untimed effect. */
    float duration();
    boolean setDuration(float duration);
    boolean postpone(float duration);
    int stacks();
    boolean setStacks(int stacks);
    void detach();
    /** Instance state of a registered effect, or null. */
    ModState state();
}
