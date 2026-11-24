package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.journal.Document;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.ui.QuickRecipe;
import com.shatteredpixel.shatteredpixeldungeon.ui.ScrollingGridPane;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndJournal;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndJournalItem;
import com.watabou.noosa.Image;
import com.watabou.utils.Bundle;
import com.watabou.utils.FileUtils;
import dev.spdmaker.api.MobSpec;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.WeaponSpec;
import dev.spdmaker.api.item.ItemSpec;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Discovery keys are stable IDs, separate from vanilla's Class-keyed catalog and badge totals. */
public final class ModJournal {
    private static final String KEY = "spd_bridge.discovered";
    private static final Set<String> seen = new HashSet<>();
    private static boolean dirty;

    private ModJournal() { }

    public static synchronized void discover(String kind, String id) {
        if (id == null || Authority.active() || !GamePools.authoritative()) return;
        dirty |= seen.add(kind + '/' + id);
    }

    private static synchronized boolean seen(String kind, String id) {
        return seen.contains(kind + '/' + id);
    }

    public static synchronized boolean dirty() { return dirty; }

    public static synchronized void restore(Bundle bundle) {
        if (bundle.contains(KEY)) {
            String[] ids = bundle.getStringArray(KEY);
            if (ids != null) Collections.addAll(seen, ids);
        }
    }

    public static synchronized void save(String path, Bundle bundle) throws IOException {
        if (!seen.isEmpty()) bundle.put(KEY, seen.toArray(new String[seen.size()]));
        FileUtils.bundleToFile(path, bundle);
        dirty = false;
    }

    public static void append(ScrollingGridPane grid, int tab) {
        if (tab == 0 || tab == 1) {
            boolean header = false;
            if (tab == 0 && !ModRuntime.weapons().isEmpty()) {
                grid.addHeader("Mods");
                header = true;
                for (WeaponSpec spec : ModRuntime.weapons()) appendItem(grid, new RegisteredWeapon(spec.id), "weapon", spec.id);
            }
            for (Map.Entry<String, ItemSpec> entry : ModRuntime.itemSpecs().entrySet()) {
                if (tab != tab(entry.getValue().kind) || entry.getValue().kind == ItemSpec.Kind.WEAPON && ModRuntime.weapon(entry.getKey()) != null) continue;
                Item item = ContentBundles.newItem(entry.getKey());
                if (item == null) continue;
                if (!header) { grid.addHeader("Mods"); header = true; }
                appendItem(grid, item, kind(entry.getValue().kind), entry.getKey());
            }
            if (tab == 0 && (!ModRuntime.enchantments().isEmpty() || !ModRuntime.glyphs().isEmpty())) {
                grid.addHeader("Mod affixes");
                ModRuntime.enchantments().keySet().forEach(id -> {
                    RegisteredEnchantment affix = RegisteredEnchantment.create(id);
                    appendAffix(grid, new ItemSprite(ItemSpriteSheet.WEAPON_HOLDER, affix.glowing()), "enchantment", id, affix.name(), affix.desc());
                });
                ModRuntime.glyphs().keySet().forEach(id -> {
                    RegisteredGlyph affix = RegisteredGlyph.create(id);
                    appendAffix(grid, new ItemSprite(ItemSpriteSheet.ARMOR_HOLDER, affix.glowing()), "glyph", id, affix.name(), affix.desc());
                });
            }
        } else if (tab == 2 && !ModRuntime.mobs().isEmpty()) {
            grid.addHeader("Mods");
            for (MobSpec spec : ModRuntime.mobs()) {
                RegisteredMob mob = new RegisteredMob(spec);
                boolean seen = seen("mob", spec.id);
                grid.addItem(new Entry(mob.sprite(), seen, seen ? mob.name() : "???",
                        seen ? mob.description() : Messages.get(WndJournal.CatalogTab.class, "not_seen_enemy")));
            }
        }
    }

    public static final int RECIPE_GUIDE_PAGE = 8;

    public static boolean hasRecipeGuide(int page) {
        return page == RECIPE_GUIDE_PAGE && RegisteredRecipe.hasGuideEntries();
    }

    public static boolean recipeOnlyPage(int page) {
        return !NativePlay.alchemyActive() && hasRecipeGuide(page) && !Document.ALCHEMY_GUIDE.isPageFound(page);
    }

    public static void appendRecipes(ArrayList<QuickRecipe> recipes, int page) {
        if (page != RECIPE_GUIDE_PAGE) return;
        boolean appended = false;
        for (RegisteredRecipe recipe : RegisteredRecipe.guideRecipes()) {
            ArrayList<Item> ingredients = recipe.guideInputs();
            if (ingredients.isEmpty()) continue;
            Item output = recipe.sampleOutput(ingredients);
            if (output == null) continue;
            if (!appended) { if (!recipes.isEmpty()) recipes.add(null); appended = true; }
            recipes.add(new QuickRecipe(recipe, ingredients, output));
        }
    }

    public static void observe(Item item) {
        if (Authority.active() || !GamePools.authoritative() || Dungeon.hero == null || !Dungeon.hero.isAlive()) return;
        String id = ContentBundles.id(item);
        if (id != null) {
            ItemSpec spec = ModRuntime.itemSpec(id);
            if (spec != null && item.isIdentified()) discover(kind(spec.kind), id);
        }
        if (item instanceof Weapon && ((Weapon) item).enchantment instanceof RegisteredEnchantment && item.isIdentified()) {
            discover("enchantment", ContentBundles.id(((Weapon) item).enchantment));
        }
        if (item instanceof Armor && ((Armor) item).glyph instanceof RegisteredGlyph && item.isIdentified()) {
            discover("glyph", ContentBundles.id(((Armor) item).glyph));
        }
    }

    public static void observeEquipped(Item item) {
        if (Dungeon.hero != null && Dungeon.hero.belongings.contains(item)) observe(item);
    }

    private static String kind(ItemSpec.Kind kind) { return kind.name().toLowerCase(Locale.ROOT); }

    private static int tab(ItemSpec.Kind kind) {
        switch (kind) {
            case WEAPON: case MISSILE: case ARMOR: case ARTIFACT: case WAND: case RING: case TRINKET: return 0;
            default: return 1;
        }
    }

    private static void appendItem(ScrollingGridPane grid, Item item, String kind, String id) {
        boolean known = seen(kind, id);
        if (known && item instanceof com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion) {
            ((com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion) item).anonymize();
        } else if (known && item instanceof com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll) {
            ((com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll) item).anonymize();
        }
        appendAffix(grid, new ItemSprite(item), kind, id, item.name(), item.desc());
    }

    private static void appendAffix(ScrollingGridPane grid, Image icon, String kind, String id, String name, String description) {
        boolean known = seen(kind, id);
        grid.addItem(new Entry(icon, known, known ? name : "???",
                known ? description : Messages.get(WndJournal.CatalogTab.class, "not_seen_item")));
    }

    private static final class Entry extends ScrollingGridPane.GridItem {
        private final String title;
        private final String description;

        Entry(Image image, boolean seen, String title, String description) {
            super(image);
            this.title = title;
            this.description = description;
            if (!seen) {
                image.lightness(0);
                hardLightBG(2f, 1f, 2f);
            }
        }

        @Override public boolean onClick(float x, float y) {
            if (!inside(x, y)) return false;
            WndJournalItem detail = new WndJournalItem(new Image(icon), title, description);
            if (ShatteredPixelDungeon.scene() instanceof GameScene) GameScene.show(detail);
            else ShatteredPixelDungeon.scene().addToFront(detail);
            return true;
        }
    }
}
