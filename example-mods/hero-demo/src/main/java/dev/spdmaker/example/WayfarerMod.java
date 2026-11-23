package dev.spdmaker.example;

import dev.spdmaker.api.ModContext;
import dev.spdmaker.api.SpdMod;

/** Adds a playable Warrior-derived hero using only the shared mod API. */
public final class WayfarerMod implements SpdMod {
    @Override
    public void register(ModContext context) {
        context.meleeWeapon("wayfarer_spear", 1, "textures/wayfarer_spear.png");
        context.messages("en", "lang/wayfarer.properties");
        context.messages("zh", "lang/wayfarer_zh.properties");
        context.heroArchetype("wayfarer", context.id("wayfarer_spear"));
    }
}
