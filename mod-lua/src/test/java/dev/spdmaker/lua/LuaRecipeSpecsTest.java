package dev.spdmaker.lua;

import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.item.AffixSpec;
import dev.spdmaker.api.item.RecipeSpec;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.Assert.*;

public class LuaRecipeSpecsTest {
    @Test public void exposesNormalizedRecipesRulesAndAffixes() throws IOException {
        String script = "spd.recipe('mix', { inputs = {'vanilla:food_ration', {id='leaf', qty=2}}, "
                + "energy_cost=3, output={id='leaf', qty=4} })\n"
                + "spd.recipe('dynamic', { test=function(items) return #items==1 end, "
                + "cost=function(items) return #items+3 end, brew=function(ctx, items) return 'leaf' end })\n"
                + "spd.enchantment('spark', {rarity='rare', glow_color=0x123456, proc_chance={base=0.25, per_lvl=0.1}, weight=7})\n"
                + "spd.glyph('burden', {rarity='curse', weight=0})\n"
                + "spd.item('leaf', {stackable=true})\n"
                + "spd.loot_add('food', 'vanilla:food_ration', 10)\n"
                + "spd.shop_add(1, 'leaf', 1, 17)";
        ScriptRuntime.Program program = compile(script);
        assertTrue(program.sameRegistrations(compile(script.replace("#items+3", "#items+4"))));
        assertFalse(program.sameRegistrations(compile(script.replace("qty=2", "qty=1"))));
        LuaTestRegistry.install("recipes_test", program::register, path -> null);

        RecipeSpec recipe = ModRuntime.recipes().get("recipes_test:mix");
        assertEquals(2, recipe.inputs.size());
        assertEquals("vanilla:food_ration", recipe.inputs.get(0).id);
        assertEquals("recipes_test:leaf", recipe.inputs.get(1).id);
        assertEquals(2, recipe.inputs.get(1).quantity);
        assertEquals(3, recipe.energyCost);
        assertEquals(4, recipe.output.quantity);
        RecipeSpec dynamic = ModRuntime.recipes().get("recipes_test:dynamic");
        assertFalse(dynamic.test.test(List.of()));
        assertEquals(3, dynamic.cost.applyAsInt(List.of()));
        assertEquals(AffixSpec.Rarity.RARE, ModRuntime.enchantments().get("recipes_test:spark").rarity);
        assertEquals(0x123456, ModRuntime.enchantments().get("recipes_test:spark").glowColor);
        assertEquals(AffixSpec.Rarity.CURSE, ModRuntime.glyphs().get("recipes_test:burden").rarity);
        assertTrue(ModRuntime.lootRules().stream().anyMatch(rule -> rule.poolCategory.equals("food") && rule.weight == 10));
        assertTrue(ModRuntime.shopRules().stream().anyMatch(rule -> rule.itemId.equals("recipes_test:leaf") && rule.price == 17));
    }

    @Test public void rejectsMalformedRecipesAndAffixes() {
        assertThrows(IOException.class, () -> compile("spd.recipe('bad', {output='vanilla:food_ration'})"));
        assertThrows(IOException.class, () -> compile("spd.recipe('bad', {inputs={{id='x', count=2}}, output='x'})"));
        assertThrows(IOException.class, () -> compile("spd.recipe('bad', {inputs={[2]='x'}, output='x'})"));
        assertThrows(IOException.class, () -> compile("spd.enchantment('bad', {proc_chance={base=2}})"));
    }

    private static ScriptRuntime.Program compile(String script) throws IOException {
        return ScriptRuntime.compile("recipes_test", script.getBytes(StandardCharsets.UTF_8));
    }
}
