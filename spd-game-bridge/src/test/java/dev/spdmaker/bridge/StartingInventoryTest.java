package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.QuickSlot;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import dev.spdmaker.api.world.ItemOptions;
import org.junit.Test;

import static org.junit.Assert.*;

public class StartingInventoryTest {
    @Test public void grantsOptionsAndQuickslotsTheSurvivingStack() {
        QuickSlot previous = Dungeon.quickslot;
        Dungeon.quickslot = new QuickSlot();
        try {
            Bag backpack = new Bag();
            StartingInventory.grant(backpack, "vanilla:cloth_armor", new ItemOptions(1, 3, true, true, 0));
            Item armor = Dungeon.quickslot.getItem(0);
            assertEquals(3, armor.trueLevel());
            assertTrue(armor.isIdentified());
            assertTrue(armor.cursed);

            StartingInventory.grant(backpack, "vanilla:food_ration", new ItemOptions(2, 0, null, null, 1));
            Item food = Dungeon.quickslot.getItem(1);
            StartingInventory.grant(backpack, "vanilla:food_ration", new ItemOptions(3, 0, null, null, 2));
            assertSame(food, Dungeon.quickslot.getItem(2));
            assertEquals(5, food.quantity());
            assertEquals(2, backpack.items.size());
        } finally {
            Dungeon.quickslot = previous;
        }
    }
}
