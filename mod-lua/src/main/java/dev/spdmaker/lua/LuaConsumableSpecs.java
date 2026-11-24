package dev.spdmaker.lua;

import dev.spdmaker.api.item.CustomItemSpec;
import dev.spdmaker.api.item.FoodSpec;
import dev.spdmaker.api.item.ItemSpec;
import dev.spdmaker.api.item.PotionSpec;
import dev.spdmaker.api.item.RunestoneSpec;
import dev.spdmaker.api.item.ScrollSpec;
import dev.spdmaker.api.item.SpellSpec;
import dev.spdmaker.api.item.TargetedItemEffect;
import dev.spdmaker.api.world.Targeting;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaString;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.ArrayList;
import java.util.List;

/** Declarative Lua item definitions; only structural fields enter the registration fingerprint. */
final class LuaConsumableSpecs {
    private LuaConsumableSpecs() { }

    static ItemSpec parse(String operation, LuaItemFields f) throws LuaError {
        switch (operation) {
            case "potion": return potion(f);
            case "scroll": return scroll(f);
            case "food": return food(f);
            case "runestone": return runestone(f);
            case "spell": return spell(f);
            case "item": return item(f);
            default: throw new LuaError("unknown consumable kind: " + operation);
        }
    }

    private static PotionSpec potion(LuaItemFields f) throws LuaError {
        PotionSpec.Builder b = PotionSpec.builder();
        f.common(b);
        PotionSpec.Style style = f.choice("style", PotionSpec.Style.DRINKABLE, PotionSpec.Style.class);
        LuaFunction shatter = f.callback("on_shatter");
        return b.style(style).harmful(f.bool("harmful", false))
                .identifiedByDefault(f.bool("identified", style == PotionSpec.Style.BREW || style == PotionSpec.Style.ELIXIR))
                .exoticId(f.id("exotic_id", null)).talentFactor(f.number("talent_factor", 1, 0, 1000))
                .onDrink(f.effect("on_drink"))
                .onShatter(shatter == null ? null : (ctx, cell, item) -> f.invoke(shatter, ctx, cell, item)).build();
    }

    private static ScrollSpec scroll(LuaItemFields f) throws LuaError {
        ScrollSpec.Builder b = ScrollSpec.builder();
        f.common(b);
        LuaFunction cell = f.callback("on_target_cell");
        LuaFunction item = f.callback("on_target_item");
        return b.identifiedByDefault(f.bool("identified", false)).exoticId(f.id("exotic_id", null))
                .runestoneId(f.id("runestone_id", null)).talentFactor(f.number("talent_factor", 1, 0, 1000))
                .onRead(f.effect("on_read"))
                .onTargetCell(cell == null ? null : (ctx, hero, target, scroll) -> f.invoke(cell, ctx, hero, target, scroll))
                .onTargetItem(item == null ? null : (ctx, hero, target, scroll) -> f.invoke(item, ctx, hero, target, scroll))
                .build();
    }

    private static FoodSpec food(LuaItemFields f) throws LuaError {
        FoodSpec.Builder b = FoodSpec.builder();
        f.common(b);
        return b.hungerValue(f.number("hunger_value", 300, 0, 10_000))
                .eatTime(f.number("eat_time", 3, 0, 1000)).onEat(f.effect("on_eat")).build();
    }

    private static RunestoneSpec runestone(LuaItemFields f) throws LuaError {
        RunestoneSpec.Builder b = RunestoneSpec.builder();
        boolean defaultTargeting = f.value("targeting").isNil();
        f.common(b);
        if (defaultTargeting) {
            b.targeting(Targeting.CELL);
            f.structure("targeting", Targeting.CELL);
        }
        return b.onActivate(activate(f)).build();
    }

    private static SpellSpec spell(LuaItemFields f) throws LuaError {
        SpellSpec.Builder b = SpellSpec.builder();
        f.common(b);
        return b.onActivate(activate(f)).build();
    }

    private static TargetedItemEffect activate(LuaItemFields f) throws LuaError {
        LuaFunction activate = f.callback("on_activate");
        return activate == null ? null : (ctx, hero, target, item) -> f.invoke(activate, ctx, hero, target, item);
    }

    private static CustomItemSpec item(LuaItemFields f) throws LuaError {
        CustomItemSpec.Builder b = CustomItemSpec.builder();
        f.common(b);
        List<String> actions = new ArrayList<>();
        for (LuaValue raw : f.array("actions", 32)) actions.add(LuaSandbox.utf8(raw, 64, "action"));
        f.structure("actions", List.copyOf(actions));
        LuaFunction action = f.callback("on_action");
        LuaFunction desc = f.callback("desc_extra");
        return b.stackable(f.bool("stackable", false)).unique(f.bool("unique", false))
                .upgradable(f.bool("upgradable", false)).actions(actions).defaultAction(f.text("default_action", null))
                .onAction(action == null ? null : (ctx, hero, key, item, target) -> f.invoke(action, ctx, hero, key, item, target))
                .onPickup(f.effect("on_pickup")).onDrop(f.effect("on_drop"))
                .descExtra(desc == null ? null : item -> {
                    LuaValue result = f.invoke(desc, null, item);
                    if (!(result instanceof LuaString)) return null;
                    try { return LuaSandbox.utf8(result, 1024, "desc_extra result"); }
                    catch (LuaError e) { return null; }
                }).build();
    }
}
