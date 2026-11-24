package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.Recipe;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import dev.spdmaker.api.level.PlantSpec;

import java.util.ArrayList;

/** Three seeds of the same registered plant, whether supplied as stacks or individually. */
public final class SeedPotionRecipe extends Recipe {
    public static final SeedPotionRecipe INSTANCE = new SeedPotionRecipe();
    private SeedPotionRecipe() { }

    private Potion result(ArrayList<Item> ingredients) {
        String id = null;
        PlantSpec spec = null;
        int quantity = 0;
        for (Item item : ingredients) {
            if (!(item instanceof RegisteredSeed) || item.quantity() < 1 || item.quantity() > 3 - quantity) return null;
            RegisteredSeed seed = (RegisteredSeed) item;
            if (id == null) {
                id = seed.contentId();
                spec = seed.spec();
            }
            if (id == null || !id.equals(seed.contentId())) return null;
            quantity += item.quantity();
        }
        if (quantity != 3 || spec == null || spec.alchemyPotion == null) return null;
        Item output = ContentBundles.newItem(spec.alchemyPotion);
        return output instanceof Potion ? (Potion) output : null;
    }

    @Override public boolean testIngredients(ArrayList<Item> ingredients) { return result(ingredients) != null; }
    @Override public int cost(ArrayList<Item> ingredients) { return 0; }
    @Override public Item sampleOutput(ArrayList<Item> ingredients) { return result(ingredients); }
    @Override public Item brew(ArrayList<Item> ingredients) {
        Potion result = result(ingredients);
        if (result == null) return null;
        for (Item item : ingredients) item.quantity(0);
        return result;
    }
}
