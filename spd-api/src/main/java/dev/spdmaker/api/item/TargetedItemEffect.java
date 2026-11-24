package dev.spdmaker.api.item;

import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.HeroHandle;
import dev.spdmaker.api.world.ItemHandle;

/** Target is an Integer cell, ItemHandle, HeroHandle (SELF), or null (NONE). */
@FunctionalInterface
public interface TargetedItemEffect {
    void run(ActionContext ctx, HeroHandle hero, Object target, ItemHandle item);
}
