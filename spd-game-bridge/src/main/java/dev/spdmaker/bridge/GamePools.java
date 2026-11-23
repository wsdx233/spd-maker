package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.watabou.utils.Random;
import com.watabou.utils.Reflection;
import dev.spdmaker.api.EventBus;
import dev.spdmaker.api.Events;
import dev.spdmaker.api.MobSpec;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.WeaponSpec;

/** Additive pools don't change the lengths or saved indexes of vanilla's seeded decks. */
public final class GamePools {
    private GamePools() { }

    public static Item weapon(Generator.Category category, boolean defaults) {
        Item item = defaults ? Generator.randomUsingDefaults(category) : Generator.random(category);
        int tier = category.ordinal() - Generator.Category.WEP_T1.ordinal() + 1;
        // Daily seeds keep the vanilla contents and RNG sequence.
        WeaponSpec replacement = Dungeon.daily || Dungeon.dailyReplay ? null : ModRuntime.rollWeapon(tier, Random::Int);
        if (replacement != null) item = new RegisteredWeapon(replacement.id).random();
        EventBus events = ModRuntime.events();
        if (events.hasListeners(Events.LootRolled.class)) events.post(new Events.LootRolled(tier, ContentBundles.id(item)));
        return item;
    }

    public static Mob mob(Class<?> vanillaType) {
        int depth = Dungeon.depth;
        MobSpec replacement = Dungeon.daily || Dungeon.dailyReplay || Dungeon.branch != 0 || Dungeon.bossLevel(depth)
                ? null : ModRuntime.rollMob(depth, Random::Int);
        Mob mob = replacement == null ? (Mob) Reflection.newInstance(vanillaType) : new RegisteredMob(replacement);
        EventBus events = ModRuntime.events();
        if (events.hasListeners(Events.MobRolled.class)) events.post(new Events.MobRolled(depth, ContentBundles.id(mob)));
        return mob;
    }
}
