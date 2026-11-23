package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import dev.spdmaker.api.ModRuntime;

public final class StartingInventory {
    private StartingInventory() {}

    public static void grantTo(Hero hero) {
        ModRuntime.fireHeroStart(id -> new RegisteredWeapon(id).collect(hero.belongings.backpack));
    }
}
