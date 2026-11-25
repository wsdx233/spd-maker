package dev.spdmaker.lua;

import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.ResourceSource;
import dev.spdmaker.api.hero.ArmorAbilitySpec;
import dev.spdmaker.api.hero.HeroEffects;
import dev.spdmaker.api.hero.HeroSpec;
import dev.spdmaker.api.hero.SubclassSpec;
import dev.spdmaker.api.hero.TalentEdit;
import dev.spdmaker.api.hero.TalentSpec;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ActorHandle;
import dev.spdmaker.api.world.BuffOptions;
import dev.spdmaker.api.world.GameRandom;
import dev.spdmaker.api.world.HeroHandle;
import dev.spdmaker.api.world.ItemHandle;
import dev.spdmaker.api.world.Targeting;
import dev.spdmaker.api.world.World;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.*;

public class LuaHeroSpecsTest {
    private static final String MOD = "lua_hero_test";
    private static final String QUALIFIED = MOD + ':';
    @Rule public TemporaryFolder files = new TemporaryFolder();

    @Test public void registersHeroTreeKitAssetsAndVanillaEdits() throws IOException {
        ScriptRuntime.Program program = compile(String.join("\n",
                "spd.hero('astral', {base='mage', spritesheet='hero.png', splash='splash.png', avatar='face.png', color=0x77aaff,",
                " stats={base_hp=18, hp_per_level=6, base_str=11, attack_skill=12, defense_skill=7, speed=1.25, view_distance=9},",
                " kit={weapon={id='staff', identified=true}, armor={id='vanilla:cloth_armor'},",
                " artifact={id='compass', quickslot=0}, items={{id='elixir', quantity=2, level=-1, cursed=false, quickslot=1}},",
                " identified={'elixir','vanilla:scroll_magic_mapping'}},",
                " talents={tier1={'surge','vanilla:lingering_magic'}, tier3={}}, subclasses={'seer'}, armor_abilities={'meteor'}})",
                "spd.inject_talent('vanilla:warrior', 1, 'surge')",
                "spd.replace_talent('vanilla:mage', 'vanilla:backup_barrier', 'surge')",
                "spd.talent('surge', {icon='surge.png', max_points=3,",
                " active_skill={icon='cast.png', cooldown=5, targeting='cell', on_cast=function() end}})",
                "spd.talent('vision', {tier=3, icon='HEARTY_MEAL'})",
                "spd.talent('impact', {tier=4})",
                "spd.subclass('seer', {icon='seer.png', tier3_talents={'vision'}})",
                "spd.armor_ability('meteor', {icon='meteor.png', targeting='self', tier4_talents={'impact'}, on_activate=function() end})"));
        assertEquals(Set.of("hero.png", "splash.png", "face.png", "surge.png", "cast.png", "seer.png", "meteor.png"),
                program.requiredResources());
        ResourceSource source = path -> null;
        LuaTestRegistry.install(MOD, program::register, source);
        try {
            HeroSpec hero = ModRuntime.hero(QUALIFIED + "astral");
            assertEquals(HeroSpec.Base.MAGE, hero.base);
            assertEquals("hero.png", hero.spritesheet);
            assertEquals("splash.png", hero.splash);
            assertEquals("face.png", hero.avatar);
            assertEquals(0x77aaff, hero.color);
            assertEquals(18, hero.stats.baseHp);
            assertEquals(6, hero.stats.hpPerLevel);
            assertEquals(11, hero.stats.baseStr);
            assertEquals(12, hero.stats.attackSkill);
            assertEquals(7, hero.stats.defenseSkill);
            assertEquals(1.25f, hero.stats.speed, 0f);
            assertEquals(9, hero.stats.viewDistance);
            assertEquals(QUALIFIED + "staff", hero.kit.weapon.id);
            assertEquals(Boolean.TRUE, hero.kit.weapon.options.identified);
            assertEquals("vanilla:cloth_armor", hero.kit.armor.id);
            assertEquals(QUALIFIED + "compass", hero.kit.artifact.id);
            assertEquals(0, hero.kit.artifact.options.quickslot);
            HeroSpec.Entry item = hero.kit.items.get(0);
            assertEquals(QUALIFIED + "elixir", item.id);
            assertEquals(2, item.options.quantity);
            assertEquals(-1, item.options.level);
            assertEquals(Boolean.FALSE, item.options.cursed);
            assertEquals(1, item.options.quickslot);
            assertEquals(List.of(QUALIFIED + "elixir", "vanilla:scroll_magic_mapping"), hero.kit.identified);
            assertEquals(List.of(QUALIFIED + "surge", "vanilla:lingering_magic"), hero.tier1);
            assertNull(hero.tier2);
            assertEquals(List.of(), hero.tier3);
            assertEquals(List.of(QUALIFIED + "seer"), hero.subclasses);
            assertEquals(List.of(QUALIFIED + "meteor"), hero.armorAbilities);
            TalentSpec talent = ModRuntime.talent(QUALIFIED + "surge");
            assertEquals(1, talent.tier);
            assertEquals(3, talent.maxPoints);
            assertEquals("surge.png", talent.icon);
            assertEquals("cast.png", talent.activeSkill.icon);
            assertEquals(5, talent.activeSkill.cooldown);
            assertEquals(Targeting.CELL, talent.activeSkill.targeting);
            assertEquals("vanilla:hearty_meal", ModRuntime.talent(QUALIFIED + "vision").icon);
            assertEquals(List.of(QUALIFIED + "vision"), ModRuntime.subclass(QUALIFIED + "seer").tier3Talents);
            ArmorAbilitySpec ability = ModRuntime.armorAbility(QUALIFIED + "meteor");
            assertEquals(35f, ability.chargeCost, 0f);
            assertEquals(Targeting.SELF, ability.targeting);
            assertEquals(List.of(QUALIFIED + "impact"), ability.tier4Talents);

            TalentEdit[] edits = ModRuntime.talentEdits().stream().filter(edit -> edit.talentId.startsWith(QUALIFIED))
                    .toArray(TalentEdit[]::new);
            assertEquals(2, edits.length);
            assertEquals("vanilla:warrior", edits[0].heroId);
            assertEquals(1, edits[0].tier);
            assertNull(edits[0].replacedId);
            assertEquals("vanilla:mage", edits[1].heroId);
            assertEquals(0, edits[1].tier);
            assertEquals("vanilla:backup_barrier", edits[1].replacedId);
            assertEquals(QUALIFIED + "surge", edits[1].talentId);
        } finally {
            ModRuntime.replaceMods(Map.of(MOD, source), List.of());
        }
    }

    @Test public void dispatchesScopedCallbacksAndReplacesThemOnReload() throws IOException {
        String script = String.join("\n",
                "local item = function(key) return function(ctx, hero, points, item)",
                " assert(hero:hero_id() == ctx:id('astral'))",
                " ctx.state:put(key, item:quantity() * points) end end",
                "local function note(key) return function(ctx) ctx.state:put(key, true) end end",
                "local retained",
                "spd.hero('astral', {on_init=note('init'), on_level_up=note('level'), on_turn=note('hero_turn')})",
                "spd.talent('surge', {on_upgrade=function(ctx, hero, points) hero:add_shield(points * 4); retained=hero end,",
                " on_food_eaten=function(ctx, hero, points, food) hero:apply_buff('aura', {duration=4*points}); item('food')(ctx, hero, points, food) end,",
                " on_potion_used=item('potion'), on_scroll_used=item('scroll'), on_item_identified=item('identified'),",
                " on_wand_zap=item('wand'), on_artifact_used=item('artifact'),",
                " on_turn=function(ctx, hero, points) ctx.state:put('turn', points); retained:add_shield(99) end,",
                " on_melee_attack=function(ctx, hero, other, damage, points)",
                "   if other and hero:has_buff('aura') then return damage + points + other:cell() end end,",
                " on_damage_taken=function(ctx, hero, other, damage, points)",
                "   if points == 1 then return '7' elseif points == 2 then return -1 elseif points == 3 then return 1.5 end",
                "   while true do end end,",
                " on_kill=function(ctx, hero, victim, points) ctx.state:put('kill', victim:cell() + points) end,",
                " description=function(ctx, hero, points) if points > 0 then return hero:hero_id() .. ':' .. points end end,",
                " active_skill={targeting='cell', on_cast=function(ctx, hero, target, points) ctx.state:put('cast', target + points) end}})",
                "spd.subclass('seer', {on_choose=note('choose'), on_turn=note('sub_turn'),",
                " on_melee_attack=function(ctx, hero, other, damage, points) return damage + points + 1 end,",
                " on_damage_taken=function(ctx, hero, other, damage) return damage - 1 end,",
                " on_kill=function(ctx, hero, victim, points) ctx.state:put('sub_kill', victim:cell() + points) end,",
                " active_skill={targeting='self', on_cast=function(ctx, hero, target) assert(hero == target); ctx.state:put('self', true) end}})",
                "spd.armor_ability('meteor', {on_activate=function(ctx, hero, cell) ctx.state:put('armor', cell) end})");
        ScriptRuntime.Program first = compile(script);
        ScriptRuntime.Program next = compile(script.replace("points * 4", "points * 5"));
        assertTrue(first.sameRegistrations(next));
        ResourceSource source = path -> null;
        ResourceSource revision = path -> null;
        ResourceSource installed = source;
        LuaTestRegistry.install(MOD, first::register, source);
        try {
            Map<String, String> state = new LinkedHashMap<>();
            ActionContext ctx = context(state);
            int[] shield = {0};
            HeroHandle hero = proxy(HeroHandle.class, (self, method, args) -> {
                switch (method.getName()) {
                    case "handle": return self;
                    case "heroId": return QUALIFIED + "astral";
                    case "addShield": shield[0] += (Integer) args[0]; return null;
                    case "hasBuff": return (QUALIFIED + "aura").equals(args[0]);
                    case "applyBuff":
                        assertEquals(QUALIFIED + "aura", args[0]);
                        assertEquals(Float.valueOf(8), ((BuffOptions) args[1]).duration);
                        return null;
                    default: throw new AssertionError(method.getName());
                }
            });
            ActorHandle enemy = proxy(ActorHandle.class, (self, method, args) -> {
                if (method.getName().equals("handle")) return self;
                if (method.getName().equals("cell")) return 6;
                throw new AssertionError(method.getName());
            });
            ItemHandle item = proxy(ItemHandle.class, (self, method, args) -> {
                if (method.getName().equals("quantity")) return 3;
                throw new AssertionError(method.getName());
            });
            HeroSpec spec = ModRuntime.hero(QUALIFIED + "astral");
            spec.onInit.run(ctx, hero);
            spec.onLevelUp.run(ctx, hero);
            spec.onTurn.run(ctx, hero);
            assertEquals(Map.of("init", "true", "level", "true", "hero_turn", "true"), state);
            TalentSpec talent = ModRuntime.talent(QUALIFIED + "surge");
            talent.onUpgrade.run(ctx, hero, 2);
            talent.onTurn.run(ctx, hero, 3);
            assertEquals("3", state.get("turn"));
            assertEquals(8, shield[0]); // The previous callback's hero handle cannot be reused.
            for (HeroEffects.ItemEffect effect : List.of(talent.onFoodEaten, talent.onPotionUsed, talent.onScrollUsed,
                    talent.onItemIdentified, talent.onWandZap, talent.onArtifactUsed)) effect.run(ctx, hero, 2, item);
            for (String key : List.of("food", "potion", "scroll", "identified", "wand", "artifact")) assertEquals("6", state.get(key));
            assertEquals(18, talent.onMeleeAttack.apply(ctx, hero, enemy, 10, 2));
            assertEquals(10, talent.onMeleeAttack.apply(ctx, hero, null, 10, 2));
            for (int points = 1; points <= 3; points++) assertEquals(10, talent.onDamageTaken.apply(ctx, hero, enemy, 10, points));
            ScriptRuntime.setTimeoutMillis(200);
            try { assertEquals(10, talent.onDamageTaken.apply(ctx, hero, enemy, 10, 4)); }
            finally { ScriptRuntime.setTimeoutMillis(-1); }
            talent.onKill.run(ctx, hero, enemy, 2);
            assertEquals("8", state.get("kill"));
            assertEquals(QUALIFIED + "astral:2", talent.description.get(null, hero, 2));
            assertNull(talent.description.get(ctx, hero, 0));
            talent.activeSkill.onCast.run(ctx, hero, 11, 2);
            assertEquals("13", state.get("cast"));

            SubclassSpec subclass = ModRuntime.subclass(QUALIFIED + "seer");
            subclass.onChoose.run(ctx, hero);
            subclass.onTurn.run(ctx, hero);
            subclass.activeSkill.onCast.run(ctx, hero, hero, 0);
            assertEquals("true", state.get("choose"));
            assertEquals("true", state.get("sub_turn"));
            assertEquals("true", state.get("self"));
            assertEquals(11, subclass.onMeleeAttack.apply(ctx, hero, enemy, 10, 0));
            assertEquals(9, subclass.onDamageTaken.apply(ctx, hero, enemy, 10, 0));
            subclass.onKill.run(ctx, hero, enemy, 0);
            assertEquals("6", state.get("sub_kill"));
            ModRuntime.armorAbility(QUALIFIED + "meteor").onActivate.run(ctx, hero, 27);
            assertEquals("27", state.get("armor"));

            ModRuntime.replacePresentation(MOD, source, ModRuntime.prepareMod(MOD, next::register, revision));
            installed = revision;
            first.retire();
            talent.onUpgrade.run(ctx, hero, 2);
            assertEquals(8, shield[0]);
            ModRuntime.talent(QUALIFIED + "surge").onUpgrade.run(ctx, hero, 2);
            assertEquals(18, shield[0]);
        } finally {
            ModRuntime.replaceMods(Map.of(MOD, installed), List.of());
            first.retire();
            next.retire();
        }
    }

    @Test public void signaturesSeparateNormalizedStructureFromCallbacks() throws IOException {
        String declarations = String.join("\n",
                "spd.hero('a', {stats={base_hp=19}, kit={items={{id='foo', quickslot=true}}}, talents={tier1={'alpha','beta'}}, subclasses={'s'}})",
                "spd.talent('alpha', {icon='HEARTY_MEAL', on_upgrade=function() end, active_skill={cooldown=5, on_cast=function() end}})",
                "spd.subclass('s', {tier3_talents={'gamma'}})",
                "spd.armor_ability('b', {charge_cost=35, tier4_talents={'delta'}, on_activate=function() end})",
                "spd.inject_talent('vanilla:warrior', 1, 'alpha')",
                "spd.replace_talent('vanilla:mage', 'vanilla:backup_barrier', 'alpha')");
        ScriptRuntime.Program baseline = compile(declarations);
        assertTrue(baseline.sameRegistrations(compile(declarations.replace("on_upgrade=function() end, ", "")
                .replace("'foo', quickslot=true", "'" + QUALIFIED + "foo', quantity=1, quickslot=0")
                .replace("HEARTY_MEAL", "vanilla:hearty_meal").replace("charge_cost=35, ", "")
                .replace("on_activate=function() end", "on_activate=function(ctx) return ctx end"))));
        for (String[] change : new String[][] {
                {"base_hp=19", "base_hp=20"}, {"quickslot=true", "quickslot=1"},
                {"'alpha','beta'", "'beta','alpha'"}, {"cooldown=5", "cooldown=6"},
                {"'gamma'", "'other'"}, {"'delta'", "'other'"}, {"charge_cost=35", "charge_cost=36"},
                {"'vanilla:warrior', 1", "'vanilla:warrior', 2"}, {"vanilla:backup_barrier", "vanilla:lingering_magic"}
        }) assertFalse(change[0], baseline.sameRegistrations(compile(declarations.replace(change[0], change[1]))));
        assertTrue(compile("spd.hero('a', {})").sameRegistrations(compile("spd.hero('a', {stats={}, kit={}, talents={}})")));
        assertFalse(compile("spd.hero('a', {})").sameRegistrations(compile("spd.hero('a', {talents={tier1={}}})")));
    }

    @Test public void rejectsMalformedHeroDeclarations() {
        for (String source : List.of(
                "spd.hero('a', {base='rat'})",
                "spd.hero('a', {spritesheet='../hero.png'})",
                "spd.hero('a', {avatar='face.jpg'})",
                "spd.hero('a', {kit={items={[2]={id='x'}}}})",
                "spd.hero('a', {kit={weapon={id='x', quantity=2}}})",
                "spd.hero('a', {kit={items={{id='x', quickslot=6}}}})",
                "spd.hero('a', {talents={tier1={'t'}, tier2={'" + QUALIFIED + "t'}}})",
                "spd.hero('a', {}); spd.hero('a', {})",
                "spd.talent('t', {max_points=5})",
                "spd.talent('t', {icon='icons/t.jpg'})",
                "spd.talent('t', {on_upgrade={}})",
                "spd.talent('t', {active_skill={targeting='item', on_cast=function() end}})",
                "spd.subclass('s', {active_skill={}})",
                "spd.subclass('s', {tier3_talents={'a','b','c','d'}})",
                "spd.armor_ability('a', {charge_cost=101, on_activate=function() end})",
                "spd.armor_ability('a', {})",
                "spd.inject_talent('vanilla:warrior', 0, 't')",
                "spd.inject_talent('vanilla:rat', 1, 't')",
                "spd.replace_talent('vanilla:warrior', 'local_talent', 't')",
                "spd.replace_talent('vanilla:warrior', 'vanilla:hearty_meal', 'vanilla:lingering_magic')")) {
            assertThrows(source, IOException.class, () -> compile(source));
        }
    }

    @Test public void talentPngMustBePresentAndSixteenPixelsSquare() throws IOException {
        Path root = files.newFolder().getCanonicalFile().toPath();
        Files.writeString(root.resolve("spd.mod.json"), "{\"id\":\"" + MOD + "\",\"version\":\"1.0.0\","
                + "\"platform\":\"universal\",\"environment\":\"both\",\"lua_entry\":\"main.lua\"}");
        Files.writeString(root.resolve("main.lua"), "spd.talent('a', {icon='talent.png'})");
        IOException missing = assertThrows(IOException.class, () -> ScriptRuntime.compile(LuaPack.directory(root.toFile(), "pc")));
        assertTrue(missing.getMessage().contains("Missing Lua resource: talent.png"));
        // Only the IHDR is inspected at load time; renderer validation is separate.
        ByteBuffer header = ByteBuffer.allocate(33).putLong(0x89504e470d0a1a0aL).putInt(13).putInt(0x49484452).putInt(16).putInt(17);
        Files.write(root.resolve("talent.png"), header.array());
        IOException wrongSize = assertThrows(IOException.class, () -> ScriptRuntime.compile(LuaPack.directory(root.toFile(), "pc")));
        assertTrue(wrongSize.getMessage().contains("Talent icon must be 16x16"));
        header.putInt(20, 16);
        Files.write(root.resolve("talent.png"), header.array());
        assertEquals(Set.of("talent.png"), ScriptRuntime.compile(LuaPack.directory(root.toFile(), "pc")).requiredResources());
    }

    private static ScriptRuntime.Program compile(String source) throws IOException {
        return ScriptRuntime.compile(MOD, source.getBytes(StandardCharsets.UTF_8));
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    private static ActionContext context(Map<String, String> values) {
        ModState state = new ModState() {
            @Override public String get(String key) { return values.get(key); }
            @Override public void put(String key, String value) { values.put(key, value); }
            @Override public boolean remove(String key) { return values.remove(key) != null; }
            @Override public Set<String> keys() { return values.keySet(); }
        };
        return new ActionContext() {
            @Override public String modId() { return MOD; }
            @Override public World world() { return null; }
            @Override public ActorHandle actor() { return null; }
            @Override public GameRandom rng() { return null; }
            @Override public ModState state() { return state; }
        };
    }
}
