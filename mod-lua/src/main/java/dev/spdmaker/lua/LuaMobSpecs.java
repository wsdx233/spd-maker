package dev.spdmaker.lua;

import dev.spdmaker.api.MobSpec;
import dev.spdmaker.api.ModContext;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import static org.squiddev.cobalt.Constants.TRUE;

/** Structured mob registration; callback bodies are excluded from the structural identity. */
final class LuaMobSpecs {
    private LuaMobSpecs() { }

    static Consumer<ModContext> parse(String kind, String id, LuaItemFields f) throws LuaError {
        if (!"mob".equals(kind)) throw new AssertionError(kind);
        int minDamage = f.integer("dmg_min", 1, 0, 1_000_000);
        int minDr = f.integer("dr_min", 0, 0, 1_000_000);
        MobSpec.Builder b = MobSpec.builder(f.integer("hp", 10, 1, 1_000_000),
                f.integer("accuracy", 8, 1, 1_000_000), f.integer("evasion", 2, 0, 1_000_000),
                minDamage, f.integer("dmg_max", Math.max(4, minDamage), minDamage, 1_000_000))
                .dr(minDr, f.integer("dr_max", minDr, minDr, 1_000_000))
                .exp(f.integer("exp", 1, 0, 1_000_000)).maxLevel(f.integer("max_lvl", 29, 0, 1_000_000))
                .attackDelay(f.number("attack_delay", 1, 0.01f, 100)).speed(f.number("speed", 1, 0.01f, 100))
                .viewDistance(f.integer("view_distance", 8, 0, 64)).flying(f.bool("flying", false))
                .sprite(LuaSprites.parse(f));

        if (!f.value("ranged").isNil()) {
            LuaItemFields ranged = f.child("ranged", f.value("ranged"));
            int color = ranged.integer("color", -1, 0, 0xFFFFFF);
            b.ranged(new MobSpec.Ranged(ranged.integer("range", 6, 1, 64),
                    ranged.choice("vfx", MobSpec.Vfx.MAGIC_BOLT, MobSpec.Vfx.class), color == -1 ? null : color));
            f.structure("ranged", ranged.finish());
        }
        List<MobSpec.Property> properties = new ArrayList<>();
        for (LuaValue value : f.array("properties", MobSpec.Property.values().length)) {
            String raw = LuaSandbox.utf8(value, 32, "mob property");
            try { properties.add(MobSpec.Property.valueOf(raw.toUpperCase(Locale.ROOT))); }
            catch (IllegalArgumentException e) { throw new LuaError("unknown mob property: " + raw); }
        }
        f.structure("properties", properties);
        b.properties(properties.toArray(new MobSpec.Property[0]));
        b.immunities(ids(f, "immunities"));
        b.resistances(ids(f, "resistances"));
        b.guaranteedLoot(ids(f, "guaranteed_loot"));

        List<Map<String, Object>> lootShape = new ArrayList<>();
        for (LuaValue value : f.array("loot", 128)) {
            LuaItemFields row = f.child("loot", value);
            String item = row.id("id", null);
            if (item == null) throw new LuaError("mob loot requires an id");
            b.loot(new MobSpec.Loot(item, row.number("chance", 1, 0, 1)));
            lootShape.add(row.finish());
        }
        f.structure("loot", lootShape);
        List<Map<String, Object>> phaseShape = new ArrayList<>();
        for (LuaValue value : f.array("boss_phases", 32)) {
            LuaItemFields phase = f.child("boss_phases", value);
            float threshold = phase.number("hp_ratio", 0, Float.MIN_VALUE, Math.nextDown(1f));
            LuaFunction enter = phase.callback("on_enter");
            if (threshold == 0 || enter == null) throw new LuaError("mob boss phase requires hp_ratio and on_enter");
            b.bossPhase(new MobSpec.Phase(threshold, (ctx, self) -> phase.invokeWithContext(enter, ctx, self)));
            phaseShape.add(phase.finish());
        }
        f.structure("boss_phases", phaseShape);

        b.onSpawn(lifecycle(f, "on_spawn")).onTurn(lifecycle(f, "on_turn")).onDeath(lifecycle(f, "on_death"));
        b.onAttack(combat(f, "on_attack")).onZap(combat(f, "on_zap"));
        LuaFunction damage = f.callback("on_damage_taken"), canAttack = f.callback("can_attack");
        if (damage != null) b.onDamageTaken((ctx, self, amount) -> f.invokeWithContext(damage, ctx, self, amount));
        if (canAttack != null) b.canAttack((ctx, self, target) -> f.invokeWithContext(canAttack, ctx, self, target) == TRUE);
        MobSpec result = b.build();
        return context -> context.mob(id, result);
    }

    private static MobSpec.Lifecycle lifecycle(LuaItemFields f, String key) throws LuaError {
        LuaFunction fn = f.callback(key);
        return fn == null ? null : (ctx, self) -> f.invokeWithContext(fn, ctx, self);
    }

    private static MobSpec.Combat combat(LuaItemFields f, String key) throws LuaError {
        LuaFunction fn = f.callback(key);
        return fn == null ? null : (ctx, self, target) -> f.invokeWithContext(fn, ctx, self, target);
    }

    private static String[] ids(LuaItemFields f, String key) throws LuaError {
        List<String> ids = new ArrayList<>();
        for (LuaValue value : f.array(key, 128)) ids.add(f.qualify(value));
        f.structure(key, ids);
        return ids.toArray(new String[0]);
    }
}
