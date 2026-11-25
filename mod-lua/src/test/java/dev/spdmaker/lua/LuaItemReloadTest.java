package dev.spdmaker.lua;

import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.ResourceSource;
import dev.spdmaker.api.item.PotionSpec;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ActorHandle;
import dev.spdmaker.api.world.GameRandom;
import dev.spdmaker.api.world.World;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.*;

public class LuaItemReloadTest {
    @Test public void callbackReplacementIsLiveAndStructuralChangesRequireRestart() throws IOException {
        ScriptRuntime.Program first = compile(4, 10);
        ScriptRuntime.Program next = compile(4, 20);
        assertTrue(first.sameRegistrations(next));
        assertFalse(first.sameRegistrations(compile(6, 20)));
        ResourceSource original = path -> new ByteArrayInputStream(new byte[0]);
        ResourceSource revision = path -> new ByteArrayInputStream(new byte[0]);
        ResourceSource installed = original;
        LuaTestRegistry.install("item_reload", first::register, original);
        try {
            String id = "item_reload:tonic";
            int image = ModRuntime.sprites().item(id).imageId;
            PotionSpec oldSpec = (PotionSpec) ModRuntime.itemSpec(id);
            Map<String, String> values = new HashMap<>();
            ActionContext ctx = stateContext(values);
            oldSpec.onDrink.run(ctx, null, null);
            assertEquals("10", values.get("heal"));
            ModRuntime.replacePresentation("item_reload", original, ModRuntime.prepareMod("item_reload", next::register, revision));
            installed = revision;
            PotionSpec live = (PotionSpec) ModRuntime.itemSpec(id);
            first.retire();
            live.onDrink.run(ctx, null, null);
            oldSpec.onDrink.run(ctx, null, null);
            assertEquals("20", values.get("heal"));
            assertEquals(image, ModRuntime.sprites().item(id).imageId);
            assertEquals(4, live.alchemyEnergy);
        } finally {
            ModRuntime.replaceMods(Map.of("item_reload", installed), List.of());
            first.retire();
            next.retire();
        }
    }

    @Test public void rejectsCrossKindDuplicateButWarnsAndIgnoresUnknownFields() throws IOException {
        IOException duplicate = assertThrows(IOException.class, () -> compile(
                "spd.potion('tonic', {}); spd.wand('tonic', {})"));
        assertTrue(duplicate.getMessage().contains("duplicate item"));
        LuaMods.clearNotices();
        try {
            ScriptRuntime.Program typo = compile("spd.potion('tonic', { drop_weigt = 2, extra = {} })");
            assertTrue(typo.sameRegistrations(compile("spd.potion('tonic', {})")));
            assertTrue(java.util.Arrays.stream(LuaMods.notices()).anyMatch(
                    text -> text.startsWith("Warning: ") && text.contains("unknown potion tonic field: drop_weigt")));
        } finally {
            LuaMods.clearNotices();
        }
    }

    private static ScriptRuntime.Program compile(int energy, int heal) throws IOException {
        return compile("spd.potion('tonic', {texture='tonic.png', alchemy_energy=" + energy
                + ", on_drink=function(ctx) ctx.state.put('heal'," + heal + ") end}); spd.grant('tonic')");
    }

    private static ScriptRuntime.Program compile(String source) throws IOException {
        return ScriptRuntime.compile("item_reload", source.getBytes(StandardCharsets.UTF_8));
    }

    private static ActionContext stateContext(Map<String, String> values) {
        ModState state = new ModState() {
            @Override public String get(String key) { return values.get(key); }
            @Override public void put(String key, String value) { values.put(key, value); }
            @Override public boolean remove(String key) { return values.remove(key) != null; }
            @Override public Set<String> keys() { return values.keySet(); }
        };
        return new ActionContext() {
            @Override public String modId() { return "item_reload"; }
            @Override public World world() { return null; }
            @Override public ActorHandle actor() { return null; }
            @Override public GameRandom rng() { return null; }
            @Override public ModState state() { return state; }
        };
    }
}
