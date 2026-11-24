package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import dev.spdmaker.api.item.EquipmentEffects;
import dev.spdmaker.api.item.ItemSpec;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ItemHandle;
import dev.spdmaker.api.world.Targeting;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

final class EquipmentActions {
    private EquipmentActions() { }

    @FunctionalInterface interface Context { ActionContext get(Char actor, Hero hero); }

    static boolean contains(String key, List<EquipmentEffects.Action> actions) {
        for (EquipmentEffects.Action action : actions) if (action.key.equals(key)) return true;
        return false;
    }

    static boolean nativeAction(String key) {
        switch (key) {
            case "EQUIP": case "UNEQUIP": case "DROP": case "THROW": case "ABILITY": case "DETACH": case "ZAP": return true;
            default: return false;
        }
    }

    static void append(List<String> actions, List<EquipmentEffects.Action> extra) {
        for (EquipmentEffects.Action action : extra) actions.add(action.key);
    }

    static boolean execute(Item item, Context content, Hero hero, String key,
                           List<EquipmentEffects.Action> actions, EquipmentEffects.ActionEffect effect) {
        for (EquipmentEffects.Action action : actions) {
            if (!action.key.equals(key)) continue;
            if (effect != null) {
                target(item, content, hero, action.key, action.targeting, action.itemFilter,
                        () -> true, (ctx, target) -> {
                            effect.run(ctx, ctx.hero(), key, GameWorld.item(item), target);
                            if (action.time > 0) hero.spendAndNext(action.time);
                        });
            }
            return true;
        }
        return false;
    }

    static void target(Item item, Context content, Hero hero, String prompt, Targeting targeting,
                       Predicate<ItemHandle> filter, BooleanSupplier ready, BiConsumer<ActionContext, Object> perform) {
        ActionContext context = content.get(hero, hero);
        if (context == null || !ItemRoomConfirmations.owned(hero, item) || !ready.getAsBoolean()) return;
        item.setCurrent(hero);
        BiConsumer<ActionContext, Object> guarded = (ctx, target) -> {
            if (ItemRoomConfirmations.owned(hero, item) && ready.getAsBoolean()) perform.accept(ctx, target);
        };
        switch (targeting) {
            case CELL:
                context.world().chooseCell(prompt, cell -> {
                    ActionContext fresh = content.get(hero, hero);
                    if (fresh != null && Dungeon.level != null && cell >= 0 && cell < Dungeon.level.length()) {
                        guarded.accept(fresh, cell);
                    }
                });
                break;
            case ITEM:
                context.world().chooseItem(prompt, filter == null ? it -> true : filter, target -> {
                    ActionContext fresh = content.get(hero, hero);
                    Item selected = target == null ? null : GameItem.unwrap(target);
                    if (fresh != null && selected != null && hero.belongings.contains(selected)) guarded.accept(fresh, target);
                });
                break;
            case SELF: guarded.accept(context, context.hero()); break;
            case NONE: guarded.accept(context, null); break;
        }
    }

    static void effect(Item item, Context content, Hero hero, ItemSpec.Effect effect) {
        if (effect == null) return;
        ActionContext ctx = content.get(hero, hero);
        if (ctx != null) effect.run(ctx, ctx.hero(), GameWorld.item(item));
    }

    static int damage(Item item, Context content, Hero hero, Char attacker, Char defender, int amount,
                      EquipmentEffects.Damage effect) {
        if (effect == null) return amount;
        ActionContext ctx = content.get(attacker == null ? defender : attacker, hero);
        return ctx == null ? amount : effect.apply(ctx, GameWorld.actor(attacker), GameWorld.actor(defender), amount, GameWorld.item(item));
    }

    static void cell(Item item, Context content, Hero hero, int cell, EquipmentEffects.CellEffect effect) {
        if (effect == null) return;
        ActionContext ctx = content.get(hero, hero);
        if (ctx != null) effect.run(ctx, ctx.hero(), cell, GameWorld.item(item));
    }

    static String text(Item item, Context content, EquipmentEffects.Text text, EquipmentEffects.TextEffect dynamic) {
        if (dynamic != null) {
            ActionContext ctx = content.get(Dungeon.hero, Dungeon.hero);
            if (ctx != null) return dynamic.get(ctx, GameWorld.item(item));
        }
        return text == null ? null : text.get(GameWorld.item(item));
    }
}
