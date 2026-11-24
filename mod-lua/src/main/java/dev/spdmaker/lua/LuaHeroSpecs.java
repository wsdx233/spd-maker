package dev.spdmaker.lua;

import dev.spdmaker.api.ModContext;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.hero.ArmorAbilitySpec;
import dev.spdmaker.api.hero.HeroSpec;
import dev.spdmaker.api.hero.SubclassSpec;
import dev.spdmaker.api.hero.TalentSpec;
import dev.spdmaker.api.world.ItemOptions;
import dev.spdmaker.api.world.Targeting;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaNumber;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import static dev.spdmaker.api.hero.HeroEffects.*;

/**
 * Decodes §5.2 declarations. Bare references are mod-local; bare icon names refer to vanilla.
 * A talent's optional {@code description(ctx, hero, points)} returns text or nil for localization.
 */
final class LuaHeroSpecs {
    private LuaHeroSpecs() { }

    static Consumer<ModContext> parse(String kind, String id, LuaItemFields f) throws LuaError {
        switch (kind) {
            case "hero":
                HeroSpec hero = hero(f);
                return context -> context.hero(id, hero);
            case "talent":
                TalentSpec talent = talent(f);
                return context -> context.talent(id, talent);
            case "subclass":
                SubclassSpec subclass = subclass(f);
                return context -> context.subclass(id, subclass);
            case "armor_ability":
                ArmorAbilitySpec ability = armorAbility(f);
                return context -> context.armorAbility(id, ability);
            default:
                throw new AssertionError(kind);
        }
    }

    private static HeroSpec hero(LuaItemFields f) throws LuaError {
        LuaItemFields talents = nested(f, "talents");
        List<String> tier1 = ids(talents, "tier1", 8, null);
        List<String> tier2 = ids(talents, "tier2", 8, null);
        List<String> tier3 = ids(talents, "tier3", 8, null);
        f.structure("talents", talents.finish());
        return new HeroSpec.Builder()
                .base(f.choice("base", HeroSpec.Base.WARRIOR, HeroSpec.Base.class))
                .spritesheet(png(f, "spritesheet")).splash(png(f, "splash")).avatar(png(f, "avatar"))
                .color(f.integer("color", 0xffffff, 0, 0xffffff)).stats(stats(f)).kit(kit(f))
                .tier1(tier1).tier2(tier2).tier3(tier3)
                .subclasses(ids(f, "subclasses", 16, null)).armorAbilities(ids(f, "armor_abilities", 16, null))
                .onInit(effect(f, "on_init")).onLevelUp(effect(f, "on_level_up")).onTurn(effect(f, "on_turn"))
                .build();
    }

    private static HeroSpec.Stats stats(LuaItemFields parent) throws LuaError {
        LuaItemFields f = nested(parent, "stats");
        HeroSpec.Stats d = HeroSpec.Stats.DEFAULT;
        HeroSpec.Stats stats = new HeroSpec.Stats(
                f.integer("base_hp", d.baseHp, 1, 10_000), f.integer("hp_per_level", d.hpPerLevel, 0, 1_000),
                f.integer("base_str", d.baseStr, 1, 1_000), f.integer("attack_skill", d.attackSkill, 0, 10_000),
                f.integer("defense_skill", d.defenseSkill, 0, 10_000), f.number("speed", d.speed, 0.01f, 100),
                f.integer("view_distance", d.viewDistance, 1, 32));
        parent.structure("stats", f.finish());
        return stats;
    }

    private static HeroSpec.Kit kit(LuaItemFields parent) throws LuaError {
        LuaItemFields f = nested(parent, "kit");
        HeroSpec.Entry weapon = slot(f, "weapon"), armor = slot(f, "armor"), artifact = slot(f, "artifact");
        List<LuaValue> entries = f.array("items", 64);
        List<HeroSpec.Entry> items = new ArrayList<>(entries.size());
        List<List<Object>> itemShapes = new ArrayList<>(entries.size());
        for (LuaValue raw : entries) {
            HeroSpec.Entry entry = entry(f, raw);
            items.add(entry);
            itemShapes.add(entryShape(entry));
        }
        f.structure("items", List.copyOf(itemShapes));
        List<String> identified = ids(f, "identified", 64, List.of());
        parent.structure("kit", f.finish());
        return new HeroSpec.Kit(weapon, armor, artifact, items, identified);
    }

    private static HeroSpec.Entry slot(LuaItemFields f, String field) throws LuaError {
        LuaValue value = f.value(field);
        if (value.isNil()) return null;
        HeroSpec.Entry entry = entry(f, value);
        f.structure(field, entryShape(entry));
        return entry;
    }

    private static HeroSpec.Entry entry(LuaItemFields f, LuaValue raw) throws LuaError {
        LuaTable table = raw.checkTable();
        ItemOptions opts = LuaHandles.kitOptions(table);
        String id = f.qualify(table.rawget("id"));
        return new HeroSpec.Entry(id, opts);
    }

    private static List<Object> entryShape(HeroSpec.Entry entry) {
        ItemOptions o = entry.options;
        return Collections.unmodifiableList(Arrays.asList(entry.id, o.quantity, o.level, o.identified, o.cursed, o.quickslot));
    }

    private static TalentSpec talent(LuaItemFields f) throws LuaError {
        return new TalentSpec.Builder().tier(f.integer("tier", 1, 1, 4)).maxPoints(f.integer("max_points", 2, 1, 4))
                .icon(icon(f)).onUpgrade(points(f, "on_upgrade")).onTurn(points(f, "on_turn"))
                .onFoodEaten(itemEffect(f, "on_food_eaten")).onPotionUsed(itemEffect(f, "on_potion_used"))
                .onScrollUsed(itemEffect(f, "on_scroll_used")).onItemIdentified(itemEffect(f, "on_item_identified"))
                .onWandZap(itemEffect(f, "on_wand_zap")).onArtifactUsed(itemEffect(f, "on_artifact_used"))
                .onMeleeAttack(damage(f, "on_melee_attack")).onDamageTaken(damage(f, "on_damage_taken"))
                .onKill(kill(f)).description(description(f)).activeSkill(skill(f)).build();
    }

    private static SubclassSpec subclass(LuaItemFields f) throws LuaError {
        return new SubclassSpec.Builder().icon(icon(f)).tier3Talents(ids(f, "tier3_talents", 3, List.of()))
                .onChoose(effect(f, "on_choose")).onTurn(effect(f, "on_turn"))
                .onMeleeAttack(damage(f, "on_melee_attack")).onDamageTaken(damage(f, "on_damage_taken"))
                .onKill(kill(f)).activeSkill(skill(f)).build();
    }

    private static ArmorAbilitySpec armorAbility(LuaItemFields f) throws LuaError {
        LuaFunction activate = requiredCallback(f, "on_activate");
        return new ArmorAbilitySpec.Builder().icon(icon(f)).chargeCost(f.number("charge_cost", 35, 0, 100))
                .targeting(targeting(f)).tier4Talents(ids(f, "tier4_talents", 3, List.of()))
                .onActivate((ctx, hero, cell) -> f.invokeWithContext(activate, ctx, hero, cell)).build();
    }

    private static Skill skill(LuaItemFields parent) throws LuaError {
        LuaValue raw = parent.value("active_skill");
        if (raw.isNil()) return null;
        LuaItemFields f = parent.child("active_skill", raw);
        LuaFunction cast = requiredCallback(f, "on_cast");
        Skill skill = new Skill(icon(f), f.integer("cooldown", 0, 0, 1_000_000), targeting(f),
                (ctx, hero, target, points) -> f.invokeWithContext(cast, ctx, hero, target, points));
        parent.structure("active_skill", f.finish());
        return skill;
    }

    private static Targeting targeting(LuaItemFields f) throws LuaError {
        Targeting targeting = f.choice("targeting", Targeting.NONE, Targeting.class);
        if (targeting == Targeting.ITEM) throw new LuaError("hero skills and armor abilities cannot target items");
        return targeting;
    }

    private static Effect effect(LuaItemFields f, String key) throws LuaError {
        LuaFunction fn = f.callback(key);
        return fn == null ? null : (ctx, hero) -> f.invokeWithContext(fn, ctx, hero);
    }

    private static Points points(LuaItemFields f, String key) throws LuaError {
        LuaFunction fn = f.callback(key);
        return fn == null ? null : (ctx, hero, points) -> f.invokeWithContext(fn, ctx, hero, points);
    }

    private static ItemEffect itemEffect(LuaItemFields f, String key) throws LuaError {
        LuaFunction fn = f.callback(key);
        return fn == null ? null : (ctx, hero, points, item) -> f.invokeWithContext(fn, ctx, hero, points, item);
    }

    private static Kill kill(LuaItemFields f) throws LuaError {
        LuaFunction fn = f.callback("on_kill");
        return fn == null ? null : (ctx, hero, victim, points) -> f.invokeWithContext(fn, ctx, hero, victim, points);
    }

    private static Damage damage(LuaItemFields f, String key) throws LuaError {
        LuaFunction fn = f.callback(key);
        return fn == null ? null : (ctx, hero, other, damage, points) -> {
            LuaValue value = f.invokeWithContext(fn, ctx, hero, other, damage, points);
            if (!(value instanceof LuaNumber)) return damage;
            double number = value.toDouble();
            return number >= 0 && number <= Integer.MAX_VALUE && number == Math.rint(number) ? (int) number : damage;
        };
    }

    private static Description description(LuaItemFields f) throws LuaError {
        LuaFunction fn = f.callback("description");
        return fn == null ? null : (ctx, hero, points) -> {
            LuaValue value = f.invokeWithContext(fn, ctx, hero, points);
            if (value.isNil()) return null;
            try { return LuaSandbox.utf8(value, 4096, "description result"); }
            catch (LuaError invalid) { return null; }
        };
    }

    private static LuaFunction requiredCallback(LuaItemFields f, String key) throws LuaError {
        LuaFunction callback = f.callback(key);
        if (callback == null) throw new LuaError(key + " is required");
        return callback;
    }

    private static LuaItemFields nested(LuaItemFields f, String key) throws LuaError {
        LuaValue raw = f.value(key);
        return f.child(key, raw.isNil() ? new LuaTable() : raw);
    }

    private static List<String> ids(LuaItemFields f, String key, int max, List<String> fallback) throws LuaError {
        if (f.value(key).isNil()) {
            f.structure(key, fallback);
            return fallback;
        }
        List<LuaValue> raw = f.array(key, max);
        List<String> ids = new ArrayList<>(raw.size());
        for (LuaValue value : raw) ids.add(f.qualify(value));
        List<String> normalized = List.copyOf(ids);
        f.structure(key, normalized);
        return normalized;
    }

    private static String png(LuaItemFields f, String key) throws LuaError {
        String path = f.resource(key, null);
        if (path != null && !path.endsWith(".png")) throw new LuaError(key + " must end in .png");
        return path;
    }

    static String icon(LuaItemFields f) throws LuaError {
        String icon = f.text("icon", null);
        if (icon == null) return null;
        if (icon.endsWith(".png") && !icon.startsWith("vanilla:")) return png(f, "icon");
        if (!icon.startsWith("vanilla:")) {
            String name = icon.toLowerCase(Locale.ROOT);
            if (!Names.isContentKey(name) || name.indexOf('.') >= 0) throw new LuaError("icon must be a PNG or vanilla icon name");
            icon = "vanilla:" + name;
        }
        if (!Names.isQualifiedId(icon)) throw new LuaError("invalid vanilla icon: " + icon);
        f.structure("icon", icon);
        return icon;
    }
}
