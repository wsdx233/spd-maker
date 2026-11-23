package dev.spdmaker.api;

/** Fired after vanilla has created a new hero's inventory (not on save load). */
public interface HeroStart {
    void onStart(Grant inventory);

    interface Grant {
        void accept(String weaponId);
    }
}
