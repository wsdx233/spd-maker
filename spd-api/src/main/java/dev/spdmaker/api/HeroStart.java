package dev.spdmaker.api;

import dev.spdmaker.api.world.ItemOptions;

/** Fired after vanilla has created a new hero's inventory (not on save load). */
public interface HeroStart {
    void onStart(Grant inventory);

    interface Grant {
        void accept(String weaponId);

        /** Grants a registered item or a vanilla item with the supplied overrides. */
        default void accept(String itemId, ItemOptions options) {
            if (options.quantity != 1 || options.level != 0 || options.identified != null
                    || options.cursed != null || options.quickslot != -1) {
                throw new UnsupportedOperationException("This grant does not support item options");
            }
            accept(itemId);
        }
    }
}
