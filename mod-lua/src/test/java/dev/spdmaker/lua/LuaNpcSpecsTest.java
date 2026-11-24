package dev.spdmaker.lua;

import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.NpcSpec;
import dev.spdmaker.api.ResourceSource;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ActorHandle;
import dev.spdmaker.api.world.GameRandom;
import dev.spdmaker.api.world.World;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.*;

public class LuaNpcSpecsTest {
    private static final String MOD = "npc_test";
    private static final String SCRIPTORIUM = "spd.npc('scribe', {"
            + "sprite={texture='scribe.png', width=16, height=16, idle={0,1}},"
            + "spawn={depth=7, branch=2, room_kind='special'}, quest_id='errand',"
            + "on_interact=function(ctx) ctx.state:put('errand', 'started') end})";

    @Test public void aLiveNpcCanUseUpdatedDialogueWithoutChangingItsStateOrRoute() throws IOException {
        ScriptRuntime.Program first = compile(SCRIPTORIUM);
        ScriptRuntime.Program second = compile(SCRIPTORIUM.replace("'started'", "'completed'"));
        assertEquals(Set.of("scribe.png"), first.requiredResources());
        assertTrue(first.sameRegistrations(second));
        assertFalse(first.sameRegistrations(compile(SCRIPTORIUM.replace("depth=7", "depth=8"))));
        assertFalse(first.sameRegistrations(compile(SCRIPTORIUM.replace("idle={0,1}", "idle={1,0}"))));
        ResourceSource initial = path -> null, revised = path -> null;
        ResourceSource installed = initial;
        LuaTestRegistry.install(MOD, first::register, initial);
        try {
            Map<String, String> state = new HashMap<>();
            ActionContext ctx = context(state);
            NpcSpec old = ModRuntime.npc(MOD + ":scribe");
            assertEquals(MOD + ":errand", old.questId);
            old.onInteract.interact(ctx, null, null);
            assertEquals("started", state.get("errand"));
            ModRuntime.replacePresentation(MOD, initial, ModRuntime.prepareMod(MOD, second::register, revised));
            installed = revised;
            first.retire();
            ModRuntime.npc(MOD + ":scribe").onInteract.interact(ctx, null, null);
            assertEquals("completed", state.get("errand"));
        } finally {
            ModRuntime.replaceMods(Map.of(MOD, installed), List.of());
        }
    }

    @Test public void rejectsIncompletePlacementAndAmbiguousSprites() {
        assertThrows(IOException.class, () -> compile("spd.npc('scribe', {spawn={branch=2}})"));
        assertThrows(IOException.class, () -> compile("spd.npc('scribe', {spawn={depth=3, room_kind='shop'}})"));
        assertThrows(IOException.class, () -> compile("spd.npc('scribe', {sprite={texture='scribe.png'}, base_sprite='vanilla:wraith'})"));
        assertThrows(IOException.class, () -> compile("spd.npc('scribe', {sprite={texture='scribe.png', idle={-1}}})"));
    }

    private static ActionContext context(Map<String, String> map) {
        ModState state = new ModState() {
            @Override public String get(String key) { return map.get(key); }
            @Override public void put(String key, String value) { map.put(key, value); }
            @Override public boolean remove(String key) { return map.remove(key) != null; }
            @Override public Set<String> keys() { return map.keySet(); }
        };
        return new ActionContext() {
            @Override public String modId() { return MOD; }
            @Override public World world() { return null; }
            @Override public ActorHandle actor() { return null; }
            @Override public GameRandom rng() { return null; }
            @Override public ModState state() { return state; }
        };
    }

    private static ScriptRuntime.Program compile(String script) throws IOException {
        return ScriptRuntime.compile(MOD, script.getBytes(StandardCharsets.UTF_8));
    }
}
