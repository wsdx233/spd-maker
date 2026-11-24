package dev.spdmaker.lua;

import dev.spdmaker.api.ModContext;
import dev.spdmaker.api.item.AffixSpec;
import dev.spdmaker.api.item.EnchantmentSpec;
import dev.spdmaker.api.item.GlyphSpec;
import dev.spdmaker.api.item.RecipeSpec;
import org.squiddev.cobalt.Constants;
import org.squiddev.cobalt.LuaBoolean;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaNumber;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

final class LuaRecipeSpecs {
    private LuaRecipeSpecs() { }

    static Consumer<ModContext> parse(String operation, String localId, LuaItemFields f) throws LuaError {
        switch (operation) {
            case "recipe": {
                RecipeSpec.Builder builder = RecipeSpec.builder();
                List<Object> shape = new ArrayList<>();
                List<LuaValue> inputs = f.array("inputs", 3);
                LuaValue inputValue = f.value("inputs");
                if (!inputValue.isNil()) {
                    LuaTable inputTable = inputValue.checkTable();
                    for (LuaValue key = inputTable.next(Constants.NIL).first(); !key.isNil(); key = inputTable.next(key).first()) {
                        if (numberResult(key, -1, 1, inputs.size()) < 0) throw new LuaError("inputs must be a dense array");
                    }
                }
                for (LuaValue value : inputs) {
                    RecipeSpec.Stack stack = stack(f, value);
                    builder.input(stack);
                    shape.add(List.of(stack.id, stack.quantity));
                }
                f.structure("inputs", List.copyOf(shape));
                LuaValue output = f.value("output");
                if (!output.isNil()) {
                    RecipeSpec.Stack stack = stack(f, output);
                    builder.output(stack);
                    f.structure("output", List.of(stack.id, stack.quantity));
                }
                builder.energyCost(f.integer("energy_cost", 0, 0, 1_000_000));
                LuaFunction test = f.callback("test"), cost = f.callback("cost"), brew = f.callback("brew");
                if (test != null) builder.test(ingredients -> {
                    LuaValue result = f.invoke(test, null, ingredients);
                    return result instanceof LuaBoolean && result.toBoolean();
                });
                if (cost != null) builder.cost(ingredients -> numberResult(f.invoke(cost, null, ingredients), -1, 0, 1_000_000));
                if (brew != null) builder.brew((context, ingredients) -> {
                    LuaValue result = f.invoke(brew, context, ingredients);
                    if (result.isNil()) return null;
                    try { return stack(f, result); }
                    catch (LuaError e) { throw new IllegalArgumentException("Invalid recipe result", e); }
                });
                if (shape.isEmpty() && test == null) throw new LuaError("recipe requires inputs or test");
                if (output.isNil() && brew == null) throw new LuaError("recipe requires output or brew");
                RecipeSpec spec = builder.build();
                return context -> context.recipe(localId, spec);
            }
            case "enchantment": {
                EnchantmentSpec.Builder builder = EnchantmentSpec.builder();
                affix(f, builder);
                EnchantmentSpec spec = builder.build();
                return context -> context.enchantment(localId, spec);
            }
            case "glyph": {
                GlyphSpec.Builder builder = GlyphSpec.builder();
                affix(f, builder);
                GlyphSpec spec = builder.build();
                return context -> context.glyph(localId, spec);
            }
            default: throw new LuaError("Unknown recipe or affix registration: " + operation);
        }
    }

    private static RecipeSpec.Stack stack(LuaItemFields f, LuaValue value) throws LuaError {
        if (!(value instanceof LuaTable)) return new RecipeSpec.Stack(f.qualify(value), 1);
        LuaTable table = (LuaTable) value;
        checkFields(table, "recipe stack", "id", "qty");
        LuaValue qty = table.rawget("qty");
        return new RecipeSpec.Stack(f.qualify(table.rawget("id")),
                qty.isNil() ? 1 : ScriptRuntime.integer(qty, 1, 1_000_000, "recipe quantity"));
    }

    private static void affix(LuaItemFields f, AffixSpec.Builder<?> builder) throws LuaError {
        builder.rarity(f.choice("rarity", AffixSpec.Rarity.COMMON, AffixSpec.Rarity.class))
                .name(f.text("name", null)).description(f.text("description", null))
                .glowColor(f.integer("glow_color", 0xffffff, 0, 0xffffff))
                .weight(f.integer("weight", 1, 0, 10_000));
        LuaValue chance = f.value("proc_chance");
        if (!chance.isNil()) {
            LuaTable table = chance.checkTable();
            checkFields(table, "proc_chance", "base", "per_lvl");
            LuaValue baseValue = table.rawget("base"), levelValue = table.rawget("per_lvl");
            float base = baseValue.isNil() ? 1f : LuaHandles.number(baseValue, 0, 1, "proc_chance.base");
            float level = levelValue.isNil() ? 0f : LuaHandles.number(levelValue, -1, 1, "proc_chance.per_lvl");
            builder.procChance(base, level);
            f.structure("proc_chance", Map.of("base", base, "per_lvl", level));
        }
        LuaFunction proc = f.callback("on_proc");
        if (proc != null) builder.onProc((ctx, attacker, defender, equipment, damage) -> numberResult(
                f.invoke(proc, ctx, attacker, defender, equipment, damage), damage, 0, Integer.MAX_VALUE));
    }

    private static void checkFields(LuaTable table, String label, String first, String second) throws LuaError {
        for (LuaValue key = table.next(Constants.NIL).first(); !key.isNil(); key = table.next(key).first()) {
            String field = LuaSandbox.utf8(key, 64, label + " field");
            if (!field.equals(first) && !field.equals(second)) throw new LuaError("unknown " + label + " field: " + field);
        }
    }

    private static int numberResult(LuaValue value, int fallback, int min, int max) {
        if (!(value instanceof LuaNumber)) return fallback;
        double number = value.toDouble();
        return number >= min && number <= max && number == Math.floor(number) ? (int) number : fallback;
    }
}
