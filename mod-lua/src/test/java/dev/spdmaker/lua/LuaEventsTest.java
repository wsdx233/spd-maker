package dev.spdmaker.lua;

import dev.spdmaker.api.EventBus;
import dev.spdmaker.api.Events;
import dev.spdmaker.api.HeroStart;
import dev.spdmaker.api.ModData;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ResourceSource;
import dev.spdmaker.api.world.ItemOptions;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class LuaEventsTest {
    @Test public void validatesSubscriptionsAndGrantsBeforePlay() {
        bad("spd.on('GameInit', function() end)", "unknown event");
        bad("spd.on('game_init', tostring)", "expected a Lua function");
        bad("spd.on('game_init', function() end, 1.25)", "priority must be an integer");
        bad("spd.on('game_init', function() end, 2147483648)", "priority must be an integer");
        bad("spd.on('game_init', function() end, 0, true)", "expects 2 to 3 arguments");
        bad("spd.grant('missing')", "unknown weapon");
        bad("spd.grant('vanilla:sword:bad')", "invalid grant item id");
        bad("spd.grant('vanilla:sword', {quantity=0})", "quantity must be an integer");
        bad("spd.grant('vanilla:sword', {identified='false'})", "identified must be a boolean");
        bad("spd.grant('vanilla:sword', {count=2})", "unknown item options field");
        bad("spd.grant('vanilla:sword', {quickslot=6})", "quickslot must be an integer");
    }

    @Test public void dispatchesInBusOrderAndReplacesCompatibleSubscriptions() throws IOException {
        String durable = "spd.weapon('blade', 1, 'blade.png')\nspd.grant('blade')\n"
                + "spd.grant('vanilla:shortsword', {quantity=2, level=3, identified=false, cursed=true, quickslot=1})\n";
        ScriptRuntime.Program original = compile(durable + String.join("\n",
                "local retained",
                "spd.on('dungeon_ready', function(e,ctx)",
                "  assert(ctx.actor == e.hero and e.world == ctx.world and e.depth == 4)",
                "  assert(e.hero:hp() == 8 and e.hero.cell() == 7 and ctx.id('test') == 'event_test:test')",
                "  e.dungeon_data.inc('runs')",
                "  assert(e.dungeon_data.int('private') == 0)",
                "  retained = e.hero.hp",
                "end)",
                "spd.on('melee_damage', function(e) e.damage = retained() end, 30)", // Old handle invocation fails without affecting following listeners.
                "spd.on('melee_damage', function(e) e.damage = 99 while true do end end, 25)",
                "spd.on('melee_damage', function(e) e.damage = e.damage + 3 end, 15)",
                "spd.on('melee_damage', function(e) local n=0 for i=1,11000 do n=n+1 end assert(n==11000) e.damage=e.damage*2 end, 15)",
                "spd.on('melee_damage', function(e) assert(e.attacker:id() == 12) e.damage = e.damage + 1 e:cancel() end, 5)",
                "spd.on('melee_damage', function(e) e.damage = 500 end)",
                "spd.on('attack_roll', function(e) e.accuracy = 55 e.evasion = false e.hit = true end)",
                "spd.on('loot_rolled', function(e) e.item_id = 'blade' end)",
                "spd.on('hero_move', function(e) e.cancelled = true end)"));
        ResourceSource source = path -> { throw new IOException(path); };
        LuaTestRegistry.install("event_test", mod -> {
            original.register(mod);
            mod.on(Events.MeleeDamage.class, 20, e -> e.setDamage(e.damage() + 1));
        }, source);

        try {
            List<String> paths = new ArrayList<>();
            List<ItemOptions> options = new ArrayList<>();
            ModRuntime.fireHeroStart(new HeroStart.Grant() {
                @Override public void accept(String id) { paths.add(id); }
                @Override public void accept(String id, ItemOptions opts) { paths.add(id); options.add(opts); }
            });
            assertEquals(List.of("event_test:blade", "vanilla:shortsword"), paths);
            assertEquals(1, options.size());
            assertEquals(2, options.get(0).quantity);
            assertEquals(3, options.get(0).level);
            assertEquals(Boolean.FALSE, options.get(0).identified);
            assertEquals(Boolean.TRUE, options.get(0).cursed);
            assertEquals(1, options.get(0).quickslot);

            EventBus previous = ModRuntime.events();
            Data data = new Data();
            data.put("other:private", "666");
            previous.post(new Events.DungeonReady(false, 4, ACTOR, data, data));
            assertEquals("1", data.get("event_test:runs"));
            assertNull(data.get("other:runs"));

            Events.MeleeDamage melee = new Events.MeleeDamage(ACTOR, null, "event_test:blade", 7);
            previous.post(melee);
            assertEquals(23, melee.damage());
            assertTrue(melee.cancelled());
            Events.AttackRoll attack = new Events.AttackRoll(ACTOR, null, null, 10, 4);
            previous.post(attack);
            assertEquals(10f, attack.accuracy(), 0f);
            assertNull(attack.hit());
            Events.LootRolled roll = new Events.LootRolled(1, "vanilla:shortsword");
            previous.post(roll);
            assertEquals("event_test:blade", roll.itemId());
            Events.HeroMove move = new Events.HeroMove(ACTOR, 7, 9);
            previous.post(move);
            assertTrue(move.cancelled());

            ScriptRuntime.Program replacement = compile(durable + "spd.on('attack_roll', function(e) e.hit = false end)\n"
                    + "spd.on('level_transition', function(e) e.to_depth = 10 e.to_branch = 2 end, 42)");
            assertTrue(original.sameRegistrations(replacement));
            assertFalse(original.sameRegistrations(compile(durable.replace("quantity=2", "quantity=1"))));
            ResourceSource next = path -> { throw new IOException(path); };
            ModRuntime.replacePresentation("event_test", source, ModRuntime.prepareMod("event_test", replacement::register, next));
            source = next;
            original.retire();
            Events.LevelTransition travel = new Events.LevelTransition(ACTOR, 4, 0, 5, 0);
            ModRuntime.events().post(travel);
            assertEquals(10, travel.toDepth());
            assertEquals(2, travel.toBranch());
            assertFalse(ModRuntime.events().hasListeners(Events.MeleeDamage.class));
            ModRuntime.events().post(attack);
            assertEquals(Boolean.FALSE, attack.hit());
            // An already captured bus cannot enter a retired VM through an old subscription.
            previous.post(new Events.DungeonReady(false, 4, ACTOR, data, data));
            assertEquals("1", data.get("event_test:runs"));
        } finally {
            ModRuntime.replaceMods(Map.of("event_test", source), List.of());
            LuaMods.clearNotices();
        }
    }

    private static final Events.Actor ACTOR = new Events.Actor() {
        @Override public int id() { return 12; }
        @Override public int cell() { return 7; }
        @Override public int health() { return 8; }
        @Override public int maxHealth() { return 20; }
        @Override public String contentId() { return "vanilla:hero"; }
        @Override public boolean isHero() { return true; }
        @Override public boolean applyBuff(String id) { return false; }
    };

    private static final class Data implements ModData {
        final Map<String, String> values = new LinkedHashMap<>();
        @Override public String get(String key) { return values.get(key); }
        @Override public void put(String key, String value) { values.put(key, value); }
        @Override public boolean remove(String key) { return values.remove(key) != null; }
    }

    private static ScriptRuntime.Program compile(String source) throws IOException {
        return ScriptRuntime.compile("event_test", source.getBytes(StandardCharsets.UTF_8));
    }

    private static void bad(String source, String contains) {
        IOException failure = assertThrows(IOException.class, () -> compile(source));
        assertTrue(failure.getMessage(), failure.getMessage().contains(contains));
    }
}
