package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.QuickSlot;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Burning;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHealing;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import dev.spdmaker.api.HeroStart;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.item.AffixSpec;
import dev.spdmaker.api.world.ItemOptions;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class VanillaIdsTest {
    @Test public void pinnedIdsRoundTripAcrossCategories() {
        assertEquals(Rat.class, VanillaIds.type("vanilla:rat", Rat.class));
        assertEquals("vanilla:burning", VanillaIds.id(Burning.class));
        assertEquals("vanilla:hero_warrior", VanillaIds.id(HeroClass.WARRIOR));
        assertSame(Talent.HEARTY_MEAL, VanillaIds.value("vanilla:talent_hearty_meal"));
        assertEquals(Integer.valueOf(Terrain.WATER), VanillaIds.terrain("vanilla:terrain_water"));
        assertEquals("vanilla:terrain_water", VanillaIds.terrainId(Terrain.WATER));
        assertNull(VanillaIds.type("vanilla:rat", Item.class));
    }

    @Test public void factoryIsFreshAndRejectsWrongKinds() {
        Item ration = ContentBundles.newItem("vanilla:food_ration");
        assertEquals(Food.class, ration.getClass());
        assertEquals("vanilla:food_ration", VanillaIds.id(ration));
        assertNotSame(ration, ContentBundles.newItem("vanilla:food_ration"));
        assertNull(ContentBundles.newItem("vanilla:rat"));
        assertNull(ContentBundles.newItem("vanilla:unknown"));
        assertNull(ContentBundles.newItem("missing_mod:unknown"));
        assertNull(ContentBundles.newItem(PotionOfHealing.class.getName()));
        assertNull(ContentBundles.newItem("vanilla:potion_placeholder"));
    }

    @Test public void registeredFactoryAndGrantOverloadPreserveIdsAndOptions() {
        ItemOptions options = new ItemOptions(2, 1, true, false, 0);
        ModRuntime.load("factory_test", context -> {
            context.meleeWeapon("blade", 1, "blade.png");
            context.potion("tonic", b -> b.price(13).alchemyEnergy(4));
            context.potion("other", b -> b.identifiedByDefault(false));
            context.scroll("script", b -> b.alchemyEnergy(5));
            context.food("ration", b -> b.hungerValue(72));
            context.runestone("talisman", b -> b.price(8));
            context.spell("spark", b -> b.alchemyEnergy(2));
            context.item("token", b -> b.stackable(true).actions("show").defaultAction("show"));
            context.item("other_token", b -> b.stackable(true));
            context.recipe("stew", b -> b.input("factory_test:token", 4).input("vanilla:food_ration", 1)
                    .energyCost(3).output("factory_test:other_token", 2));
            context.enchantment("curse", b -> b.rarity(AffixSpec.Rarity.CURSE).glowColor(0x123456));
            context.glyph("stone", b -> b.weight(0));
            context.buff("stacking", dev.spdmaker.api.BuffSpec.builder()
                    .duration(3f).stackMode(dev.spdmaker.api.BuffSpec.StackMode.STACK).maxStacks(3).build());
            context.buff("shield", dev.spdmaker.api.BuffSpec.builder()
                    .kind(dev.spdmaker.api.BuffSpec.Kind.SHIELD).power(8f).build());
            context.addLoot("food", "factory_test:ration", 100);
            context.onHeroStart(grant -> {
                grant.accept("factory_test:blade");
                grant.accept("vanilla:potion_healing", options);
            });
        }, path -> null);
        ModRuntime.freeze();
        Item blade = ContentBundles.newItem("factory_test:blade");
        assertTrue(blade instanceof RegisteredWeapon);
        assertEquals("factory_test:blade", ContentBundles.id(blade));
        assertNotSame(blade, ContentBundles.newItem("factory_test:blade"));

        java.util.List<String> ids = new java.util.ArrayList<>();
        ModRuntime.fireHeroStart(new HeroStart.Grant() {
            @Override public void accept(String id) { ids.add(id); }
            @Override public void accept(String id, ItemOptions received) {
                assertSame(options, received);
                ids.add(id);
            }
        });
        assertEquals(java.util.Arrays.asList("factory_test:blade", "vanilla:potion_healing"), ids);
        verifyConsumables();
        verifyRecipesAndAffixes();
        verifyPoolBypasses();
        verifyBuffPersistence();
    }

    private static void verifyBuffPersistence() {
        var target = new com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat();
        var options = dev.spdmaker.api.world.BuffOptions.DEFAULT;
        RegisteredBuff stack = RegisteredBuff.apply(target, "factory_test:stacking", options);
        assertNotNull(stack);
        assertSame(stack, RegisteredBuff.apply(target, "factory_test:stacking", options.withStacks(7)));
        assertEquals(3, stack.worldStacks());
        assertEquals(3f, stack.duration(), 0.0001f);
        stack.state().put("saved", "5");
        Bundle saved = new Bundle() {
            @Override public Bundle getBundle(String key) { return new StateBundle(super.getBundle(key)); }
        };
        stack.storeInBundle(saved);
        var restored = new RegisteredBuff();
        restored.restoreFromBundle(saved);
        assertEquals(3, restored.worldStacks());
        assertEquals(3f, restored.duration(), 0.0001f);
        assertEquals("5", restored.state().get("saved"));

        RegisteredBuff shield = RegisteredBuff.apply(target, "factory_test:shield", options);
        assertNotNull(shield);
        assertEquals(Float.POSITIVE_INFINITY, shield.duration(), 0f);
        assertEquals(0, shield.absorb(3));
        var shieldSave = new com.watabou.utils.Bundle();
        shield.storeInBundle(shieldSave);
        var restoredShield = new RegisteredBuff();
        restoredShield.restoreFromBundle(shieldSave);
        assertEquals(5, restoredShield.shielding());
        assertEquals(2, shield.absorb(7));
        assertFalse(shield.attached());
    }

    // Unit tests use the unmodified desktop JAR; adapt its bundle to the runtime accessor contract.
    private static final class StateBundle extends Bundle implements BundlePayload {
        private final Bundle nativeBundle;
        StateBundle(Bundle nativeBundle) { this.nativeBundle = nativeBundle; }
        @Override public org.json.JSONObject spdBridge$payload() {
            try { return new org.json.JSONObject(nativeBundle.toString()); }
            catch (org.json.JSONException e) { throw new AssertionError(e); }
        }
    }

    private static void verifyConsumables() {
        assertTrue(ContentBundles.newItem("factory_test:script") instanceof RegisteredScroll);
        assertTrue(ContentBundles.newItem("factory_test:ration") instanceof RegisteredFood);
        assertTrue(ContentBundles.newItem("factory_test:talisman") instanceof RegisteredRunestone);
        assertTrue(ContentBundles.newItem("factory_test:spark") instanceof RegisteredSpell);
        assertTrue(ContentBundles.newItem("factory_test:token") instanceof RegisteredItem);

        QuickSlot previous = Dungeon.quickslot;
        Dungeon.quickslot = new QuickSlot();
        try {
            ModDataComponent run = ModDataComponent.beginDungeon();
            RegisteredPotion a = (RegisteredPotion) ContentBundles.newItem("factory_test:tonic").quantity(3);
            RegisteredPotion same = (RegisteredPotion) ContentBundles.newItem("factory_test:tonic");
            RegisteredPotion other = (RegisteredPotion) ContentBundles.newItem("factory_test:other");
            assertFalse(a.isIdentified());
            assertFalse(a.showRegisteredArt());
            assertEquals(ItemSpriteSheet.POTION_HOLDER, a.image());
            assertEquals(39, a.value());
            assertEquals(12, a.energyVal());
            assertTrue(a.isSimilar(same));
            assertFalse(a.isSimilar(other));
            a.identify(false);
            assertTrue(same.isIdentified());
            assertFalse(other.isIdentified());
            Bundle savedRun = new Bundle();
            run.store(savedRun);
            ModDataComponent next = ModDataComponent.beginDungeon();
            assertFalse(a.isIdentified());
            next.restore(savedRun);
            assertTrue(a.isIdentified());
            assertFalse(other.isIdentified());

            RegisteredPotion split = (RegisteredPotion) a.split(1);
            assertEquals(2, a.quantity());
            assertEquals("factory_test:tonic", split.contentId());
            assertTrue(split.isIdentified());
            assertTrue(a.isSimilar(split));
            split.state().put("sample", "variant");
            assertFalse(a.isSimilar(split));
            a.merge(split);
            assertEquals(2, a.quantity());
            assertEquals(1, split.quantity());
            a.state().put("sample", "variant");
            a.merge(split);
            assertEquals(3, a.quantity());
            assertEquals(0, split.quantity());
        } finally {
            Dungeon.quickslot = previous;
            ModDataComponent.beginDungeon();
        }
    }

    private static void verifyRecipesAndAffixes() {
        RegisteredRecipe recipe = new RegisteredRecipe("factory_test:stew");
        Item token = ContentBundles.newItem("factory_test:token").quantity(5);
        Item other = ContentBundles.newItem("factory_test:other_token").quantity(5);
        Item ration = ContentBundles.newItem("vanilla:food_ration");
        assertFalse(RegisteredRecipe.similar(token, other));
        assertFalse(recipe.testIngredients(new ArrayList<>(List.of(other, ration))));
        assertFalse(recipe.testIngredients(new ArrayList<>(List.of(token, ration, other))));
        assertTrue(RegisteredRecipe.wholeStack(token));
        ArrayList<Item> ingredients = new ArrayList<>(List.of(token, ration));
        assertTrue(recipe.testIngredients(ingredients));
        assertEquals(3, recipe.cost(ingredients));
        Item result = recipe.brew(ingredients);
        assertEquals("factory_test:other_token", ContentBundles.id(result));
        assertEquals(2, result.quantity());
        assertEquals(1, token.quantity());
        assertEquals(0, ration.quantity());
        assertTrue(ModJournal.hasRecipeGuide(ModJournal.RECIPE_GUIDE_PAGE));
        assertFalse(ModJournal.hasRecipeGuide(0));

        RegisteredEnchantment enchantment = RegisteredEnchantment.create("factory_test:curse");
        Bundle saved = new Bundle();
        enchantment.storeInBundle(saved);
        assertEquals("enchantment", saved.getString(ContentBundles.KIND));
        assertEquals("factory_test:curse", saved.getString(ContentBundles.ID));
        RegisteredEnchantment restored = new RegisteredEnchantment();
        restored.restoreFromBundle(saved);
        assertEquals(enchantment.contentId(), restored.contentId());
        assertTrue(restored.curse());
        assertNotNull(RegisteredGlyph.create("factory_test:stone"));
        assertNull(RegisteredGlyph.create("factory_test:curse"));
    }

    private static void verifyPoolBypasses() {
        boolean daily = Dungeon.daily, replay = Dungeon.dailyReplay;
        Random.pushGenerator(423L);
        long expected;
        try { expected = Random.Long(); }
        finally { Random.popGenerator(); }
        try {
            Dungeon.daily = true;
            Dungeon.dailyReplay = false;
            assertNoPoolDraw(Generator.Category.FOOD, expected);
            Dungeon.daily = false;
            Dungeon.dailyReplay = true;
            assertNoPoolDraw(Generator.Category.FOOD, expected);
            Dungeon.dailyReplay = false;
            assertNoPoolDraw(Generator.Category.ARMOR, expected);
        } finally {
            Dungeon.daily = daily;
            Dungeon.dailyReplay = replay;
        }
    }

    private static void assertNoPoolDraw(Generator.Category category, long expected) {
        Random.pushGenerator(423L);
        try {
            assertNull(GamePools.added(category));
            assertEquals(expected, Random.Long());
        } finally { Random.popGenerator(); }
    }
}
