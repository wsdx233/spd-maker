package dev.spdmaker.lua;

import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.ResourceSource;
import dev.spdmaker.api.meta.ActiveSkillSpec;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ActorHandle;
import dev.spdmaker.api.world.GameRandom;
import dev.spdmaker.api.world.HeroHandle;
import dev.spdmaker.api.world.ItemHandle;
import dev.spdmaker.api.world.Targeting;
import dev.spdmaker.api.world.World;
import org.junit.Test;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.*;

public class LuaActiveSkillSpecsTest {
    private static final String MOD = "skill_test";
    private static final String SOURCE = String.join("\n",
            "spd.active_skill('burst', {hero='vanilla:mage', subclass='seer', talent='focus',",
            " icon='burst.png', cooldown=6, charges=3, targeting='item',",
            " item_filter=function(item) return item:quantity() == 2 end,",
            " on_cast=function(ctx, hero, target, points) hero:add_shield(target:quantity() * points) end})",
            "spd.active_skill('ward', {targeting='self', on_cast=function(ctx, hero, target) assert(hero == target); target:add_shield(4) end})",
            "spd.active_skill('flare', {targeting='cell', on_cast=function(ctx, hero, target) hero:add_shield(target) end})",
            "spd.active_skill('bloom', {on_cast=function(ctx, hero, target, points) assert(target == nil); hero:add_shield(points) end})");

    @Test public void registersBindingsAndInvokesEachTargetType() throws IOException {
        var program = compile(SOURCE);
        assertEquals(Set.of("burst.png"), program.requiredResources());
        ResourceSource resources = path -> null;
        LuaTestRegistry.install(MOD, program::register, resources);
        try {
            ActiveSkillSpec burst = spec("burst");
            assertEquals("vanilla:mage", burst.heroId);
            assertEquals(MOD + ":seer", burst.subclassId);
            assertEquals(MOD + ":focus", burst.talentId);
            assertEquals("burst.png", burst.icon);
            assertEquals(6, burst.cooldown);
            assertEquals(3, burst.charges);
            assertEquals(Targeting.ITEM, burst.targeting);
            assertTrue(burst.itemFilter.test(item(2)));
            assertFalse(burst.itemFilter.test(item(1)));

            int[] shield = {0};
            HeroHandle hero = (HeroHandle) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{HeroHandle.class},
                    (proxy, method, args) -> {
                        if (method.getName().equals("addShield")) shield[0] += (Integer) args[0];
                        return null;
                    });
            ActionContext ctx = new ActionContext() {
                @Override public String modId() { return MOD; }
                @Override public ActorHandle actor() { return hero; }
                @Override public GameRandom rng() { return null; }
                @Override public World world() { return null; }
                @Override public ModState state() { return null; }
            };
            burst.onCast.run(ctx, hero, item(2), 3);
            assertEquals(6, shield[0]);
            assertEquals(Targeting.SELF, spec("ward").targeting);
            spec("ward").onCast.run(ctx, hero, hero, 1);
            assertEquals(10, shield[0]);
            assertEquals(Targeting.CELL, spec("flare").targeting);
            spec("flare").onCast.run(ctx, hero, 20, 1);
            assertEquals(30, shield[0]);
            assertEquals(Targeting.NONE, spec("bloom").targeting);
            spec("bloom").onCast.run(ctx, hero, null, 1);
            assertEquals(31, shield[0]);
        } finally {
            ModRuntime.replaceMods(Map.of(MOD, resources), List.of());
        }
    }

    @Test public void validatesFieldsAndIgnoresCallbackBodiesInTheReloadShape() throws IOException {
        assertTrue(compile(SOURCE).sameRegistrations(compile(SOURCE.replace("points) end", "points + 1) end"))));
        assertFalse(compile(SOURCE).sameRegistrations(compile(SOURCE.replace("charges=3", "charges=2"))));
        assertTrue(compile("spd.active_skill('skill', {on_cast=function() end})").sameRegistrations(
                compile("spd.active_skill('skill', {on_cast=function() end, extra=true})")));
        for (String fields : List.of("", "on_cast={}", "on_cast=function() end, charges=0",
                "on_cast=function() end, cooldown=-1", "on_cast=function() end, targeting='actor'",
                "on_cast=function() end, item_filter=function() return true end",
                "on_cast=function() end, talent='invalid:id!'")) {
            assertThrows(fields, IOException.class, () -> compile("spd.active_skill('skill', {" + fields + "})"));
        }
    }

    private static ActiveSkillSpec spec(String id) { return ModRuntime.activeSkill(MOD + ':' + id); }

    private static ItemHandle item(int quantity) {
        return (ItemHandle) Proxy.newProxyInstance(ItemHandle.class.getClassLoader(), new Class<?>[]{ItemHandle.class},
                (proxy, method, args) -> method.getName().equals("quantity") ? quantity : null);
    }

    private static ScriptRuntime.Program compile(String source) throws IOException {
        return ScriptRuntime.compile(MOD, source.getBytes(StandardCharsets.UTF_8));
    }
}
