package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Belongings;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.LiquidMetal;
import com.shatteredpixel.shatteredpixeldungeon.items.Recipe;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.Runestone;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.item.ItemSpec;
import dev.spdmaker.api.item.PotionSpec;
import dev.spdmaker.api.item.RecipeSpec;
import dev.spdmaker.api.item.ScrollSpec;
import dev.spdmaker.api.world.ItemHandle;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Native recipe adapter shared by solo and authoritative room alchemy. */
public final class RegisteredRecipe extends Recipe {
    private enum Mode { DECLARED, EXOTIC, RUNESTONES }
    private final String id;
    private final Mode mode;

    public RegisteredRecipe(String id) { this(id, Mode.DECLARED); }

    private RegisteredRecipe(String id, Mode mode) {
        if (!Names.isQualifiedId(id)) throw new IllegalArgumentException("Invalid recipe ID: " + id);
        this.id = id;
        this.mode = mode;
    }

    public String contentId() { return id; }
    private RecipeSpec definition() { return ModRuntime.recipes().get(id); }

    public static void prependMatches(ArrayList<Item> ingredients, ArrayList<Recipe> recipes) {
        if (ingredients.isEmpty() || !GamePools.authoritative()) return;
        int position = 0;
        for (String id : ModRuntime.recipes().keySet()) {
            RegisteredRecipe recipe = new RegisteredRecipe(id);
            if (recipe.testIngredients(ingredients)) recipes.add(position++, recipe);
        }
        if (ingredients.size() == 1) {
            String itemId = ContentBundles.id(ingredients.get(0));
            if (itemId != null) {
                RegisteredRecipe stones = new RegisteredRecipe(itemId, Mode.RUNESTONES);
                RegisteredRecipe exotic = new RegisteredRecipe(itemId, Mode.EXOTIC);
                if (stones.testIngredients(ingredients)) recipes.add(position++, stones);
                if (exotic.testIngredients(ingredients)) recipes.add(position++, exotic);
            }
        }
        // The workbench has exactly three output buttons; declared matches take priority.
        if (position > 0 && recipes.size() > 3) recipes.subList(3, recipes.size()).clear();
    }

    public static boolean hasGuideEntries() {
        for (RecipeSpec spec : ModRuntime.recipes().values()) if (!spec.inputs.isEmpty() && spec.cost == null) return true;
        for (Map.Entry<String, ItemSpec> item : ModRuntime.itemSpecs().entrySet()) {
            String id = item.getKey();
            ItemSpec spec = item.getValue();
            if (spec instanceof ScrollSpec) {
                ScrollSpec scroll = (ScrollSpec) spec;
                if (scroll.runestoneId != null || scroll.exoticId != null && ModIdentification.known(id, scroll.identifiedByDefault)) return true;
            } else if (spec instanceof PotionSpec) {
                PotionSpec potion = (PotionSpec) spec;
                if (potion.exoticId != null && ModIdentification.known(id, potion.identifiedByDefault)) return true;
            }
        }
        return false;
    }

    public static List<RegisteredRecipe> guideRecipes() {
        List<RegisteredRecipe> result = new ArrayList<>();
        for (String id : ModRuntime.recipes().keySet()) result.add(new RegisteredRecipe(id));
        for (Map.Entry<String, ItemSpec> item : ModRuntime.itemSpecs().entrySet()) {
            ItemSpec spec = item.getValue();
            if (spec instanceof ScrollSpec && ((ScrollSpec) spec).runestoneId != null) {
                result.add(new RegisteredRecipe(item.getKey(), Mode.RUNESTONES));
            }
            if (spec instanceof ScrollSpec && ((ScrollSpec) spec).exoticId != null
                    || spec instanceof PotionSpec && ((PotionSpec) spec).exoticId != null) {
                result.add(new RegisteredRecipe(item.getKey(), Mode.EXOTIC));
            }
        }
        return result;
    }

    public ArrayList<Item> guideInputs() {
        ArrayList<Item> inputs = new ArrayList<>();
        if (mode != Mode.DECLARED) {
            Item source = ContentBundles.newItem(id);
            // Unidentified scroll-to-stone recipes show the native unknown runestone preview.
            if (source != null && linkedOutput() != null && (mode == Mode.RUNESTONES || source.isIdentified())) inputs.add(source);
        } else {
            RecipeSpec spec = definition();
            if (spec == null || spec.cost != null) return inputs;
            for (Map.Entry<String, Long> entry : required(spec).entrySet()) {
                Item ingredient = ContentBundles.newItem(entry.getKey());
                if (ingredient == null || entry.getValue() > Integer.MAX_VALUE) return new ArrayList<>();
                inputs.add(ingredient.quantity(entry.getValue().intValue()));
            }
        }
        return inputs;
    }

    public static String itemId(Item item) {
        String id = ContentBundles.id(item);
        return id == null ? VanillaIds.id(item) : id;
    }

    /** Preserve broad native guide placeholders but never equate two registered proxy IDs. */
    public static boolean similar(Item wanted, Item candidate) {
        if (ContentBundles.id(wanted) != null) return Objects.equals(ContentBundles.id(wanted), ContentBundles.id(candidate));
        if (ContentBundles.id(candidate) != null && wanted.getClass() == candidate.getClass()) return false;
        return wanted.isSimilar(candidate);
    }

    public static ArrayList<Item> similarItems(Belongings inventory, Item wanted) {
        ArrayList<Item> result;
        if (ContentBundles.id(wanted) == null) {
            result = inventory.getAllSimilar(wanted);
            if (!declaredIngredient(wanted)) return result;
            result.removeIf(item -> !usableGuideItem(inventory, item));
        } else {
            result = new ArrayList<>();
            boolean lost = inventory.lostInventory();
            for (Item item : inventory) {
                if (item != wanted && similar(wanted, item) && (!lost || item.keptThroughLostInventory())
                        && usableGuideItem(inventory, item)) result.add(item);
            }
        }
        return result;
    }

    private static boolean usableGuideItem(Belongings inventory, Item item) {
        return inventory.backpack.contains(item) && Recipe.usableInRecipe(item);
    }

    private static boolean declaredIngredient(Item item) {
        Map<String, RecipeSpec> recipes = ModRuntime.recipes();
        if (recipes.isEmpty()) return false;
        String id = itemId(item);
        for (RecipeSpec recipe : recipes.values()) {
            for (RecipeSpec.Stack input : recipe.inputs) if (input.id.equals(id)) return true;
        }
        return false;
    }

    /** The native guide accepts at most three detached stacks; preflight only mod recipe fills. */
    public static boolean guideFits(Belongings inventory, ArrayList<Item> ingredients) {
        boolean declared = false;
        for (Item item : ingredients) {
            if (ContentBundles.id(item) != null || declaredIngredient(item)) { declared = true; break; }
        }
        if (!declared) return true;
        Map<Item, Integer> reserved = new IdentityHashMap<>();
        long slots = 0;
        for (Item wanted : ingredients) {
            int needed = wanted.quantity();
            for (Item item : similarItems(inventory, wanted)) {
                int available = item.quantity() - reserved.getOrDefault(item, 0);
                if (available <= 0) continue;
                boolean stack = wholeStack(item);
                int count = stack ? available : Math.min(available, needed);
                slots += stack ? 1 : count;
                if (slots > 3) return false;
                reserved.merge(item, count, Integer::sum);
                needed -= count;
                if (needed <= 0) break;
            }
        }
        return true;
    }

    public static boolean acceptsIngredient(Item item) {
        if (item == null || item.cursed || item.quantity() <= 0) return false;
        Map<String, RecipeSpec> recipes = ModRuntime.recipes();
        if (recipes.isEmpty()) return false;
        String id = itemId(item);
        for (RecipeSpec spec : recipes.values()) {
            if (spec.test != null && spec.inputs.isEmpty()) return true;
            if (item.isIdentified()) for (RecipeSpec.Stack input : spec.inputs) if (input.id.equals(id)) return true;
        }
        return false;
    }

    public static boolean wholeStack(Item item) {
        if (item instanceof LiquidMetal || item instanceof MissileWeapon) return true;
        if (!item.stackable || ModRuntime.recipes().isEmpty()) return false;
        String id = itemId(item);
        for (RecipeSpec spec : ModRuntime.recipes().values()) {
            long total = 0, matching = 0;
            for (RecipeSpec.Stack input : spec.inputs) {
                total += input.quantity;
                if (input.id.equals(id)) matching += input.quantity;
            }
            if (total > 3 && matching > 1) return true;
        }
        return false;
    }

    private static Map<String, Long> required(RecipeSpec spec) {
        Map<String, Long> result = new LinkedHashMap<>();
        for (RecipeSpec.Stack stack : spec.inputs) result.merge(stack.id, (long) stack.quantity, Long::sum);
        return result;
    }

    @Override public boolean testIngredients(ArrayList<Item> ingredients) {
        if (ingredients.isEmpty()) return false;
        if (mode != Mode.DECLARED) return ingredients.size() == 1 && id.equals(ContentBundles.id(ingredients.get(0)))
                && ingredients.get(0).quantity() > 0 && !ingredients.get(0).cursed && linkedOutput() != null;
        RecipeSpec spec = definition();
        if (spec == null || (spec.output != null && spec.brew == null && create(spec.output) == null)) return false;
        Map<String, Long> remaining = required(spec);
        for (Item ingredient : ingredients) {
            if (ingredient == null || ingredient.cursed || ingredient.quantity() <= 0) return false;
            if (spec.inputs.isEmpty()) continue;
            String itemId = itemId(ingredient);
            if (!ingredient.isIdentified() || !remaining.containsKey(itemId)) return false;
            remaining.put(itemId, remaining.get(itemId) - ingredient.quantity());
        }
        for (long quantity : remaining.values()) if (quantity > 0) return false;
        if (spec.test == null) return true;
        try { return spec.test.test(views(ingredients)); }
        catch (RuntimeException ex) { ShatteredPixelDungeon.reportException(ex); return false; }
    }

    @Override public int cost(ArrayList<Item> ingredients) {
        if (mode == Mode.RUNESTONES) return 0;
        if (mode == Mode.EXOTIC) return ModRuntime.itemSpec(id) instanceof PotionSpec ? 4 : 6;
        RecipeSpec spec = definition();
        if (spec == null) return Integer.MAX_VALUE;
        if (spec.cost == null) return spec.energyCost;
        try {
            int cost = spec.cost.applyAsInt(views(ingredients));
            return cost < 0 ? Integer.MAX_VALUE : cost;
        } catch (RuntimeException ex) { ShatteredPixelDungeon.reportException(ex); return Integer.MAX_VALUE; }
    }

    /** Resolve custom output first, so a failed callback cannot charge alchemy energy. */
    public Recipe prepare(ArrayList<Item> ingredients, int cost) {
        Item result = brew(ingredients);
        if (result == null) return null;
        return new Recipe() {
            @Override public boolean testIngredients(ArrayList<Item> ignored) { return true; }
            @Override public int cost(ArrayList<Item> ignored) { return cost; }
            @Override public Item sampleOutput(ArrayList<Item> ignored) { return result; }
            @Override public Item brew(ArrayList<Item> ignored) { return result; }
        };
    }

    @Override public Item sampleOutput(ArrayList<Item> ingredients) {
        if (mode == Mode.RUNESTONES && ingredients != null && !ingredients.isEmpty()
                && ingredients.get(0) instanceof Scroll && !((Scroll) ingredients.get(0)).isKnown()) {
            return new Runestone.PlaceHolder().quantity(2);
        }
        if (mode != Mode.DECLARED) return linkedOutput();
        RecipeSpec spec = definition();
        if (spec == null) return null;
        Item preview = create(spec.output);
        if (preview != null || spec.brew == null) return preview;
        // Dynamic results are deliberately evaluated only when brewing, not to render the UI.
        return new WndBag.Placeholder(ItemSpriteSheet.SOMETHING) {
            @Override public String name() { return id; }
        };
    }

    @Override public Item brew(ArrayList<Item> ingredients) {
        if (!GamePools.authoritative() || !testIngredients(ingredients)) return null;
        if (mode != Mode.DECLARED) {
            Item result = linkedOutput();
            if (result == null) return null;
            Item ingredient = ingredients.get(0);
            ingredient.quantity(ingredient.quantity() - 1);
            if (mode == Mode.RUNESTONES && !ingredient.isIdentified()) {
                if (!Authority.active() && ShatteredPixelDungeon.scene() instanceof AlchemyScene) {
                    ((AlchemyScene) ShatteredPixelDungeon.scene()).showIdentify(ingredient);
                } else ingredient.identify();
            }
            return result;
        }
        RecipeSpec spec = definition();
        if (spec == null) return null;
        RecipeSpec.Stack output = spec.output;
        if (spec.brew != null) {
            try {
                output = spec.brew.brew(GameWorld.context(id.substring(0, id.indexOf(':')), Dungeon.hero, null), views(ingredients));
            } catch (RuntimeException ex) { ShatteredPixelDungeon.reportException(ex); return null; }
        }
        Item result = create(output);
        if (result == null) return null;
        Map<String, Long> remaining = required(spec);
        for (Item ingredient : ingredients) {
            if (spec.inputs.isEmpty()) ingredient.quantity(0);
            else {
                String id = itemId(ingredient);
                long needed = remaining.get(id);
                int consume = (int) Math.min(ingredient.quantity(), needed);
                ingredient.quantity(ingredient.quantity() - consume);
                remaining.put(id, needed - consume);
            }
        }
        return result;
    }

    private Item linkedOutput() {
        ItemSpec spec = ModRuntime.itemSpec(id);
        if (mode == Mode.RUNESTONES && spec instanceof ScrollSpec) {
            String target = ((ScrollSpec) spec).runestoneId;
            Item item = ContentBundles.newItem(target);
            return item instanceof Runestone ? item.quantity(2) : null;
        }
        if (mode == Mode.EXOTIC && spec instanceof PotionSpec) {
            Item item = ContentBundles.newItem(((PotionSpec) spec).exoticId);
            return item instanceof Potion ? item : null;
        }
        if (mode == Mode.EXOTIC && spec instanceof ScrollSpec) {
            Item item = ContentBundles.newItem(((ScrollSpec) spec).exoticId);
            return item instanceof Scroll ? item : null;
        }
        return null;
    }

    private static Item create(RecipeSpec.Stack stack) {
        if (stack == null) return null;
        Item result = ContentBundles.newItem(stack.id);
        return result == null ? null : result.quantity(stack.quantity);
    }

    private static List<ItemHandle> views(List<Item> items) {
        List<ItemHandle> result = new ArrayList<>(items.size());
        for (Item item : items) result.add(new Ingredient(GameWorld.item(item)));
        return List.copyOf(result);
    }

    @Override public boolean equals(Object other) {
        return other instanceof RegisteredRecipe && id.equals(((RegisteredRecipe) other).id) && mode == ((RegisteredRecipe) other).mode;
    }

    @Override public int hashCode() { return 31 * id.hashCode() + mode.hashCode(); }

    /** Test and cost may run repeatedly to update the UI; ingredient handles cannot mutate the run. */
    private static final class Ingredient implements ItemHandle {
        private final ItemHandle item;
        Ingredient(ItemHandle item) { this.item = item; }
        @Override public int id() { return item.id(); }
        @Override public String contentId() { return item.contentId(); }
        @Override public Kind kind() { return item.kind(); }
        @Override public String name() { return item.name(); }
        @Override public int quantity() { return item.quantity(); }
        @Override public void setQuantity(int quantity) { throw readOnly(); }
        @Override public int level() { return item.level(); }
        @Override public int buffedLevel() { return item.buffedLevel(); }
        @Override public void upgrade(int amount) { throw readOnly(); }
        @Override public void degrade(int amount) { throw readOnly(); }
        @Override public boolean isIdentified() { return item.isIdentified(); }
        @Override public void identify() { throw readOnly(); }
        @Override public boolean isCursed() { return item.isCursed(); }
        @Override public void setCursed(boolean value) { throw readOnly(); }
        @Override public boolean isEquipped() { return item.isEquipped(); }
        @Override public String enchantmentId() { return item.enchantmentId(); }
        @Override public boolean setEnchantment(String id) { throw readOnly(); }
        @Override public String glyphId() { return item.glyphId(); }
        @Override public boolean setGlyph(String id) { throw readOnly(); }
        @Override public int charge() { return item.charge(); }
        @Override public int maxCharge() { return item.maxCharge(); }
        @Override public boolean setCharge(int value) { throw readOnly(); }
        @Override public float cooldown() { return item.cooldown(); }
        @Override public boolean setCooldown(float value) { throw readOnly(); }
        @Override public ModState state() { return null; }
        private static UnsupportedOperationException readOnly() { return new UnsupportedOperationException("Recipe ingredients are read-only"); }
    }
}
