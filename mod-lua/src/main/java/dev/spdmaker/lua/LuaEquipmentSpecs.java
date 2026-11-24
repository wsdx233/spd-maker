package dev.spdmaker.lua;

import dev.spdmaker.api.item.ArmorSpec;
import dev.spdmaker.api.item.ArtifactSpec;
import dev.spdmaker.api.item.ItemSpec;
import dev.spdmaker.api.item.MissileSpec;
import dev.spdmaker.api.item.RingSpec;
import dev.spdmaker.api.item.TrinketSpec;
import dev.spdmaker.api.item.WandSpec;
import dev.spdmaker.api.item.WeaponSpec;
import dev.spdmaker.api.world.Targeting;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaNumber;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.IntConsumer;

import static dev.spdmaker.api.item.EquipmentEffects.*;
import static org.squiddev.cobalt.Constants.NIL;

final class LuaEquipmentSpecs {
    private static final int LIMIT = 1_000_000;
    private LuaEquipmentSpecs() { }

    static ItemSpec parse(String operation, LuaItemFields f) throws LuaError {
        ItemSpec.Builder<?> builder;
        switch (operation) {
            case "weapon": builder = weapon(f); break;
            case "missile": builder = missile(f); break;
            case "armor": builder = armor(f); break;
            case "artifact": builder = artifact(f); break;
            case "wand": builder = wand(f); break;
            case "ring": builder = ring(f); break;
            case "trinket": builder = trinket(f); break;
            default: throw new LuaError("Unknown equipment declaration: " + operation);
        }
        f.common(builder);
        return builder.build();
    }

    private static WeaponSpec.Builder weapon(LuaItemFields f) throws LuaError {
        WeaponSpec.Builder b = new WeaponSpec.Builder().tier(f.integer("tier", 1, 1, 5))
                .accuracy(f.number("accuracy", 1, 0, 100)).delay(f.number("delay", 1, 0.0001f, 100))
                .reach(f.integer("reach", 1, 1, 100)).defenseFactor(f.integer("defense_factor", 0, 0, LIMIT))
                .onProc(damage(f, "on_proc")).onDefense(damage(f, "on_defense"))
                .onEquip(f.effect("on_equip")).onUnequip(f.effect("on_unequip")).onUpgrade(f.effect("on_upgrade"))
                .onAction(action(f)).onDuelistAbility(cell(f, "on_duelist_ability"));
        optional(f, "min_dmg", b::minDmg); optional(f, "max_dmg", b::maxDmg);
        optional(f, "min_per_lvl", b::minPerLvl); optional(f, "max_per_lvl", b::maxPerLvl);
        optional(f, "str_req", b::strReq);
        for (Action action : actions(f)) b.customAction(action);
        LuaFunction roll = f.callback("on_attack_roll");
        if (roll != null) b.onAttackRoll((ctx, owner, target, accuracy, item) -> {
            LuaValue result = f.invoke(roll, ctx, owner, target, accuracy, item);
            double n = result.toDouble();
            return result instanceof LuaNumber && n >= 0 && n <= LIMIT ? (float) n : accuracy;
        });
        LuaFunction damage = f.callback("on_damage");
        if (damage != null) b.onDamage((ctx, owner, value, item) -> result(f.invoke(damage, ctx, owner, value, item), value));
        LuaValue raw = f.value("duelist_ability");
        if (!raw.isNil()) {
            LuaTable t = table(raw, "duelist_ability", "charge", "time", "prompt");
            int charge = integer(t.rawget("charge"), 1, 0, 100, "duelist_ability.charge");
            float time = number(t.rawget("time"), 1, 0, 100, "duelist_ability.time");
            String prompt = text(t.rawget("prompt"), "duelist_ability.prompt");
            f.structure("duelist_ability", List.of(charge, time, prompt == null ? "" : prompt));
            b.duelistAbility(new WeaponSpec.DuelistAbility(charge, time, prompt));
        }
        return b;
    }

    private static MissileSpec.Builder missile(LuaItemFields f) throws LuaError {
        MissileSpec.Builder b = new MissileSpec.Builder().tier(f.integer("tier", 1, 1, 5))
                .durability(f.number("durability", 8, 0.0001f, LIMIT)).stickToEnemy(f.bool("stick_to_enemy", true))
                .onThrow(cell(f, "on_throw")).onMiss(cell(f, "on_miss")).onBreak(cell(f, "on_break"));
        optional(f, "min_dmg", b::minDmg); optional(f, "max_dmg", b::maxDmg); optional(f, "per_lvl", b::perLvl);
        List<LuaValue> range = f.array("quantity_range", 2);
        if (!range.isEmpty() && range.size() != 2) throw new LuaError("quantity_range requires {min, max}");
        int min = range.isEmpty() ? 1 : integer(range.get(0), 1, 1, 100, "quantity_range.min");
        int max = range.isEmpty() ? 1 : integer(range.get(1), 1, min, 100, "quantity_range.max");
        b.quantityRange(min, max);
        f.structure("quantity_range", List.of(min, max));
        LuaFunction hit = f.callback("on_hit");
        if (hit != null) b.onHit((ctx, hero, target, cell, item) -> f.invoke(hit, ctx, hero, target, cell, item));
        return b;
    }

    private static ArmorSpec.Builder armor(LuaItemFields f) throws LuaError {
        ArmorSpec.Builder b = new ArmorSpec.Builder().tier(f.integer("tier", 1, 1, 5))
                .evasionFactor(f.number("evasion_factor", 1, 0, 100)).stealthFactor(f.number("stealth_factor", 1, 0, 100))
                .onDefenseProc(damage(f, "on_defense_proc")).onDamageTaken(damage(f, "on_damage_taken"))
                .onTurn(f.effect("on_turn")).onEquip(f.effect("on_equip")).onUnequip(f.effect("on_unequip")).onAction(action(f));
        optional(f, "min_dr", b::minDr); optional(f, "max_dr", b::maxDr); optional(f, "dr_per_lvl", b::drPerLvl);
        optional(f, "str_req", b::strReq);
        for (Action action : actions(f)) b.customAction(action);
        return b;
    }

    private static ArtifactSpec.Builder artifact(LuaItemFields f) throws LuaError {
        ArtifactSpec.Builder b = new ArtifactSpec.Builder().levelCap(f.integer("level_cap", 10, 1, 100))
                .chargeOnExp(f.number("charge_on_exp", 0, 0, LIMIT)).chargeOnKill(f.number("charge_on_kill", 0, 0, LIMIT))
                .cooldown(f.integer("cooldown", 0, 0, LIMIT)).unique(f.bool("unique", true))
                .onPassiveTurn(f.effect("on_passive_turn")).onEquip(f.effect("on_equip")).onUnequip(f.effect("on_unequip"))
                .onUpgrade(f.effect("on_upgrade")).onCursedEffect(f.effect("on_cursed_effect"))
                .onStatusText(textEffect(f, "status_text")).onDescExtra(textEffect(f, "desc_extra")).onAction(action(f));
        List<Number> cap = scaling(f, "charge_cap", 0, 0, true);
        List<Number> rate = scaling(f, "charge_rate", 0, 0, false);
        b.chargeCap(cap.get(0).intValue(), cap.get(1).intValue()).chargeRate(rate.get(0).floatValue(), rate.get(1).floatValue());
        for (Action action : actions(f)) b.customAction(action);
        LuaValue raw = f.value("active_action");
        if (!raw.isNil()) {
            LuaTable t = table(raw, "active_action", "key", "cost", "time");
            String key = text(t.rawget("key"), "active_action.key");
            int cost = integer(t.rawget("cost"), 0, 0, LIMIT, "active_action.cost");
            float time = number(t.rawget("time"), 1, 0, LIMIT, "active_action.time");
            b.activeAction(key, cost, time);
            f.structure("active_action", List.of(key, cost, time));
        }
        LuaFunction activate = f.callback("on_activate");
        if (activate != null) b.onActivate((ctx, hero, item, target) -> f.invoke(activate, ctx, hero, item, target));
        return b;
    }

    private static WandSpec.Builder wand(LuaItemFields f) throws LuaError {
        WandSpec.Builder b = new WandSpec.Builder().initialCharges(f.integer("initial_charges", 2, 1, 100))
                .maxCharges(f.integer("max_charges", 10, 1, 100)).minDmg(f.integer("min_dmg", 0, 0, LIMIT))
                .maxDmg(f.integer("max_dmg", 0, 0, LIMIT)).perLvl(f.integer("per_lvl", 0, 0, LIMIT))
                .zapVfx(f.text("zap_vfx", "magic_missile")).zapColor(f.integer("zap_color", 0xFFFFFF, 0, 0xFFFFFF))
                .collisionFlags(f.choice("collision_flags", WandSpec.CollisionFlags.MAGIC_BOLT, WandSpec.CollisionFlags.class))
                .onZap(cell(f, "on_zap")).onCursedZap(cell(f, "on_cursed_zap"));
        LuaFunction hit = f.callback("on_battlemage_hit");
        if (hit != null) b.onBattlemageHit((ctx, hero, target, amount, item) -> f.invoke(hit, ctx, hero, target, amount, item));
        return b;
    }

    private static RingSpec.Builder ring(LuaItemFields f) throws LuaError {
        RingSpec.Builder b = new RingSpec.Builder().identifiedByDefault(f.bool("identified", false))
                .onPassiveTurn(f.effect("on_passive_turn")).onMeleeDamage(damage(f, "on_melee_damage"))
                .onDamageTaken(damage(f, "on_damage_taken")).onEquip(f.effect("on_equip")).onUnequip(f.effect("on_unequip"));
        LuaValue raw = f.value("stat_modifiers");
        EnumMap<RingSpec.Stat, Float> modifiers = new EnumMap<>(RingSpec.Stat.class);
        if (!raw.isNil()) {
            LuaTable t = raw.checkTable();
            for (LuaValue key = t.next(NIL).first(); !key.isNil(); key = t.next(key).first()) {
                String name = LuaSandbox.utf8(key, 64, "stat_modifiers key");
                RingSpec.Stat stat;
                try { stat = RingSpec.Stat.valueOf(name.toUpperCase(Locale.ROOT)); }
                catch (IllegalArgumentException e) { throw new LuaError("Unknown ring stat: " + name); }
                if (modifiers.putIfAbsent(stat, LuaHandles.number(t.rawget(key), -LIMIT, LIMIT, name)) != null) {
                    throw new LuaError("Duplicate ring stat: " + name);
                }
            }
        }
        f.structure("stat_modifiers", java.util.Map.copyOf(modifiers));
        return b.statModifiers(modifiers);
    }

    private static TrinketSpec.Builder trinket(LuaItemFields f) throws LuaError {
        List<Number> energy = scaling(f, "upgrade_energy", 6, 6, true);
        TrinketSpec.Builder b = new TrinketSpec.Builder().levelCap(f.integer("level_cap", 3, 0, 100))
                .upgradeEnergy(energy.get(0).intValue(), energy.get(1).intValue())
                .onPassiveTurn(f.effect("on_passive_turn")).onDescExtra(textEffect(f, "desc_extra"));
        LuaFunction loot = f.callback("on_loot_rolled");
        if (loot != null) b.onLootRolled((ctx, hero, candidate, category, tier, item) -> {
            f.invoke(loot, ctx, hero, candidate, category, tier, item);
            return candidate;
        });
        LuaFunction spawn = f.callback("on_mob_spawned");
        if (spawn != null) b.onMobSpawned((ctx, hero, mob, item) -> f.invoke(spawn, ctx, hero, mob, item));
        return b;
    }

    private static List<Action> actions(LuaItemFields f) throws LuaError {
        List<Action> actions = new ArrayList<>();
        List<List<?>> shape = new ArrayList<>();
        for (LuaValue raw : f.array("custom_actions", 32)) {
            String key;
            float time = 1;
            Targeting targeting = Targeting.NONE;
            if (raw instanceof LuaTable) {
                LuaTable t = table(raw, "custom_actions", "key", "time", "targeting");
                key = text(t.rawget("key"), "custom_actions.key");
                time = number(t.rawget("time"), 1, 0, LIMIT, "custom_actions.time");
                String target = text(t.rawget("targeting"), "custom_actions.targeting");
                try { if (target != null) targeting = Targeting.valueOf(target.toUpperCase(Locale.ROOT)); }
                catch (IllegalArgumentException e) { throw new LuaError("Unknown custom action targeting: " + target); }
            } else key = text(raw, "custom_actions key");
            actions.add(new Action(key, targeting, null, time));
            shape.add(List.of(key, time, targeting));
        }
        f.structure("custom_actions", List.copyOf(shape));
        return actions;
    }

    private static List<Number> scaling(LuaItemFields f, String key, int base, int perLvl, boolean integral) throws LuaError {
        LuaValue raw = f.value(key);
        LuaValue first = raw;
        LuaValue second = NIL;
        if (raw instanceof LuaTable) {
            LuaTable t = table(raw, key, "base", "per_lvl");
            first = t.rawget("base");
            second = t.rawget("per_lvl");
        }
        List<Number> values;
        if (integral) values = List.of(integer(first, base, 0, LIMIT, key + ".base"), integer(second, perLvl, 0, LIMIT, key + ".per_lvl"));
        else values = List.of(number(first, base, 0, LIMIT, key + ".base"), number(second, perLvl, 0, LIMIT, key + ".per_lvl"));
        f.structure(key, values);
        return values;
    }

    private static LuaTable table(LuaValue raw, String name, String... keys) throws LuaError {
        LuaTable table = raw.checkTable();
        Set<String> allowed = Set.of(keys);
        for (LuaValue key = table.next(NIL).first(); !key.isNil(); key = table.next(key).first()) {
            String field = LuaSandbox.utf8(key, 64, name + " key");
            if (!allowed.contains(field)) throw new LuaError("Unknown " + name + " field: " + field);
        }
        return table;
    }

    private static ActionEffect action(LuaItemFields f) throws LuaError {
        LuaFunction fn = f.callback("on_action");
        return fn == null ? null : (ctx, hero, key, item, target) -> f.invoke(fn, ctx, hero, key, item, target);
    }

    private static CellEffect cell(LuaItemFields f, String key) throws LuaError {
        LuaFunction fn = f.callback(key);
        return fn == null ? null : (ctx, hero, cell, item) -> f.invoke(fn, ctx, hero, cell, item);
    }

    private static Damage damage(LuaItemFields f, String key) throws LuaError {
        LuaFunction fn = f.callback(key);
        return fn == null ? null : (ctx, attacker, defender, damage, item) -> result(f.invoke(fn, ctx, attacker, defender, damage, item), damage);
    }

    private static TextEffect textEffect(LuaItemFields f, String key) throws LuaError {
        LuaFunction fn = f.callback(key);
        return fn == null ? null : (ctx, item) -> {
            LuaValue value = f.invoke(fn, ctx, item);
            if (value.isNil()) return null;
            try { return text(value, key); }
            catch (LuaError e) { return null; }
        };
    }

    private static int result(LuaValue result, int fallback) {
        double n = result.toDouble();
        return result instanceof LuaNumber && n == Math.rint(n) && n >= Integer.MIN_VALUE && n <= Integer.MAX_VALUE ? (int) n : fallback;
    }

    private static void optional(LuaItemFields f, String name, IntConsumer setter) throws LuaError {
        int value = f.integer(name, -1, 0, LIMIT);
        if (value >= 0) setter.accept(value);
    }

    private static int integer(LuaValue value, int fallback, int min, int max, String label) throws LuaError {
        return value.isNil() ? fallback : ScriptRuntime.integer(value, min, max, label);
    }

    private static float number(LuaValue value, float fallback, float min, float max, String label) throws LuaError {
        return value.isNil() ? fallback : LuaHandles.number(value, min, max, label);
    }

    private static String text(LuaValue value, String label) throws LuaError {
        return value.isNil() ? null : LuaSandbox.utf8(value, 1024, label);
    }
}
