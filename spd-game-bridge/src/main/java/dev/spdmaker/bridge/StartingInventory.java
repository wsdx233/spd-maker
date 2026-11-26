package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.QuickSlot;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import dev.spdmaker.api.HeroStart;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.world.ItemOptions;
import dev.spdmaker.lua.LuaProxyRuntime;

import java.util.IdentityHashMap;
import java.util.Map;

public final class StartingInventory {
    private StartingInventory() {}

    public static void grantTo(Hero hero) {
        ModRuntime.fireHeroStart(new HeroStart.Grant() {
            @Override public void accept(String id) { accept(id, ItemOptions.DEFAULT); }

            @Override public void accept(String id, ItemOptions options) {
                grant(hero.belongings.backpack, id, options);
            }
        }, LuaProxyRuntime::isItem);
    }

    static void grant(Bag backpack, String id, ItemOptions options) {
        checkQuickslot(options.quickslot);
        Item item = ContentBundles.newItem(id);
        if (item == null) throw new IllegalArgumentException("Unknown or non-grantable item: " + id);
        configure(item, options);
        collect(backpack, item, options.quickslot);
    }

    static void configure(Item item, ItemOptions options) {
        item.quantity(options.quantity);
        if (item.trueLevel() != options.level) item.level(options.level);
        if (options.cursed != null) item.cursed = options.cursed;
        if (Boolean.TRUE.equals(options.identified)) item.identify();
        else if (Boolean.FALSE.equals(options.identified)) {
            // Clearing per-item flags never forgets a globally known consumable type.
            item.levelKnown = false;
            item.cursedKnown = false;
        }
    }

    private static void checkQuickslot(int slot) {
        if (slot < -1 || slot >= QuickSlot.SIZE) {
            throw new IllegalArgumentException("Quickslot out of range: " + slot);
        }
    }

    static Item collect(Bag backpack, Item item, int slot) {
        checkQuickslot(slot);
        Map<Item, Integer> stacks = null;
        if (item.stackable) {
            for (Item existing : backpack) {
                if (!item.isSimilar(existing)) continue;
                if (stacks == null) stacks = new IdentityHashMap<>();
                stacks.put(existing, existing.quantity());
            }
        }
        if (!item.collect(backpack)) return null;
        Item collected = item.quantity() > 0 ? item : null;
        if (collected == null && stacks != null) {
            for (Map.Entry<Item, Integer> entry : stacks.entrySet()) {
                if (entry.getKey().quantity() > entry.getValue()) {
                    collected = entry.getKey();
                    break;
                }
            }
        }
        if (collected != null && slot >= 0) Dungeon.quickslot.setSlot(slot, collected);
        return collected;
    }
}
