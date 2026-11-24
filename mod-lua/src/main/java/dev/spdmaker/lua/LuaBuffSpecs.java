package dev.spdmaker.lua;

import dev.spdmaker.api.BuffSpec;
import dev.spdmaker.api.ModContext;
import org.squiddev.cobalt.LuaBoolean;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaNumber;
import org.squiddev.cobalt.LuaString;
import org.squiddev.cobalt.LuaValue;

import java.util.Map;
import java.util.function.Consumer;

final class LuaBuffSpecs {
    private LuaBuffSpecs() {}

    static Consumer<ModContext> parse(String kind, String id, LuaItemFields f) throws LuaError {
        if (!"buff".equals(kind)) throw new LuaError("unknown buff registration: " + kind);
        BuffSpec.Kind effectKind = f.choice("kind", BuffSpec.Kind.TIMED, BuffSpec.Kind.class);
        var builder = BuffSpec.builder().kind(effectKind)
                .type(f.choice("type", BuffSpec.Type.POSITIVE, BuffSpec.Type.class))
                .stackMode(f.choice("stack_mode", effectKind == BuffSpec.Kind.COUNTER ? BuffSpec.StackMode.STACK
                        : BuffSpec.StackMode.REFRESH, BuffSpec.StackMode.class))
                .maxStacks(f.integer("max_stacks", Integer.MAX_VALUE, 1, Integer.MAX_VALUE))
                .duration(f.number("duration", 5f, 0, Float.MAX_VALUE))
                .power(f.number("power", 1f, 0, Float.MAX_VALUE))
                .meleeProtection(f.integer("protection", 0, 0, Integer.MAX_VALUE));
        String icon = f.text("icon", null);
        if (icon != null && icon.endsWith(".png")) icon = f.resource("icon", null);
        builder.icon(icon);
        int tint = f.integer("tint", -1, 0, 0xffffff);
        if (tint >= 0) builder.tint(tint);
        LuaValue mods = f.value("modifiers");
        if (!mods.isNil()) {
            LuaItemFields m = f.child("modifiers", mods);
            builder.modifiers(new BuffSpec.Modifiers(m.number("speed_mult", 1, Float.MIN_NORMAL, Float.MAX_VALUE),
                    mult(m, "attack_mult"), mult(m, "defense_mult"), mult(m, "damage_mult"), mult(m, "damage_taken_mult"),
                    m.integer("flat_protection", 0, 0, Integer.MAX_VALUE),
                    m.integer("view_bonus", 0, Integer.MIN_VALUE, Integer.MAX_VALUE),
                    m.bool("invisible", false), m.bool("flying", false), m.bool("paralyzed", false), m.bool("rooted", false)));
            Map<String, Object> shape = m.finish();
            f.structure("modifiers", shape);
        }
        builder.onAttach(effect(f, "on_attach")).onDetach(effect(f, "on_detach")).onTurn(effect(f, "on_turn"))
                .onMeleeAttack(damage(f, "on_melee_attack")).onDamageTaken(damage(f, "on_damage_taken"));
        var death = f.callback("on_death");
        if (death != null) builder.onDeath((ctx, buff, other) -> {
            LuaValue value = f.invokeWithContext(death, ctx, buff, other);
            return value instanceof LuaBoolean && value.toBoolean();
        });
        var text = f.callback("icon_text");
        if (text != null) builder.iconText(buff -> {
            LuaValue value = f.invoke(text, null, buff);
            return value instanceof LuaString || value instanceof LuaNumber ? value.toString() : "";
        });
        BuffSpec spec = builder.build();
        return ctx -> ctx.buff(id, spec);
    }

    private static float mult(LuaItemFields f, String key) throws LuaError {
        return f.number(key, 1, 0, Float.MAX_VALUE);
    }

    private static BuffSpec.Effect effect(LuaItemFields f, String key) throws LuaError {
        var fn = f.callback(key);
        return fn == null ? null : (ctx, buff) -> f.invokeWithContext(fn, ctx, buff);
    }

    private static BuffSpec.Damage damage(LuaItemFields f, String key) throws LuaError {
        var fn = f.callback(key);
        return fn == null ? null : (ctx, buff, other, damage) -> {
            LuaValue value = f.invokeWithContext(fn, ctx, buff, other, damage);
            if (!(value instanceof LuaNumber)) return damage;
            double result = value.toDouble();
            return Double.isFinite(result) && result >= 0 && result <= Integer.MAX_VALUE ? (int) result : damage;
        };
    }
}
