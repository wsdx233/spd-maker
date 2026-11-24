package dev.spdmaker.lua;

import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ResourceSource;
import dev.spdmaker.api.level.FloorSpec;
import dev.spdmaker.api.level.RoomContext;
import dev.spdmaker.api.level.RoomEditor;
import dev.spdmaker.api.world.GameRandom;
import dev.spdmaker.api.world.LevelEditor;
import org.junit.Test;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.*;

public class LuaLevelSpecsTest {
    private static final String MOD = "lua_level_test";
    private static final String QUALIFIED = MOD + ':';

    @Test public void floorAndSeedRevisionsKeepStableIds() throws IOException {
        String floor = "spd.floor('gallery', {branch='library', depths={1,2}, entry={from_depth=5},"
                + "tiles_texture='tiles.png', water_texture='water.png', music='music.ogg',"
                + "boss={enabled_depths={2}, mob='sentinel'}, plants={{id='sprout',weight=4}},"
                + "on_build_map=function(_,e) e:resize(9,7) e:set_entrance(e:cell(2,3)) return true end})";
        String plant = "spd.plant('sprout',{seed_texture='seed.png', plant_texture='plant.png', alchemy_potion='elixir'})";
        ScriptRuntime.Program first = compile(floor + '\n' + plant);
        ScriptRuntime.Program next = compile(floor.replace("resize(9,7)", "resize(11,7)") + '\n' + plant);
        assertTrue(first.sameRegistrations(next));
        assertFalse(first.sameRegistrations(compile(floor.replace("from_depth=5", "from_depth=6") + '\n' + plant)));
        assertEquals(Set.of("tiles.png", "water.png", "music.ogg", "seed.png", "plant.png"), first.requiredResources());
        ResourceSource source = path -> null;
        LuaTestRegistry.install(MOD, first::register, source);
        ResourceSource revision = path -> null;
        ResourceSource installed = source;
        try {
            FloorSpec spec = ModRuntime.floor(QUALIFIED + "gallery");
            assertEquals(FloorSpec.branchNumber(QUALIFIED + "library"), spec.branch);
            assertEquals(QUALIFIED + "sentinel", spec.boss.mob);
            assertEquals(QUALIFIED + "elixir", ModRuntime.plant(QUALIFIED + "sprout").alchemyPotion);
            assertTrue(ModRuntime.isRegisteredItem(QUALIFIED + "sprout"));
            List<Integer> edits = new ArrayList<>();
            LevelEditor editor = (LevelEditor) Proxy.newProxyInstance(LevelEditor.class.getClassLoader(),
                    new Class<?>[]{LevelEditor.class}, (object, method, args) -> {
                        switch (method.getName()) {
                            case "resize": edits.addAll(Arrays.asList((Integer) args[0], (Integer) args[1])); return null;
                            case "cell": return (Integer) args[0] + edits.get(0) * (Integer) args[1];
                            case "setEntrance": edits.add((Integer) args[0]); return null;
                            default: throw new AssertionError(method.getName());
                        }
                    });
            // Build callbacks preserve their two-argument contract if no live actor/world exists.
            assertTrue(spec.onBuildMap.test(null, editor));
            assertEquals(List.of(9, 7, 29), edits);
            ModRuntime.replaceMods(Map.of(MOD, installed), List.of(ModRuntime.prepareMod(MOD, next::register, revision)));
            installed = revision;
            edits.clear();
            FloorSpec updated = ModRuntime.floor(QUALIFIED + "gallery");
            assertEquals(spec.branch, updated.branch);
            assertTrue(updated.onBuildMap.test(null, editor));
            assertEquals(List.of(11, 7, 35), edits);
        } finally {
            ModRuntime.replaceMods(Map.of(MOD, installed), List.of());
            first.retire();
            next.retire();
        }
    }

    @Test public void paintCannotStoreWritableRoomHandlesAcrossCalls() throws IOException {
        ScriptRuntime.Program program = compile("local prev; spd.room('gallery',{kind='secret',on_paint=function(ctx,e) "
                + "if prev then prev:fill('wall') end; prev=e; "
                + "local c=e:center(); e:set(c.x,c.y,'empty_deco'); assert(ctx:id('gallery')=='" + QUALIFIED + "gallery'); "
                + "assert(e:plant(c.x,c.y,'sprout')); end})");
        ResourceSource source = path -> null;
        LuaTestRegistry.install(MOD, program::register, source);
        List<String> edits = new ArrayList<>();
        RoomContext roomContext = new RoomContext() {
            @Override public String modId() { return MOD; }
            @Override public int depth() { return 8; }
            @Override public int branch() { return 0; }
            @Override public GameRandom rng() { return null; }
        };
        RoomEditor room = (RoomEditor) Proxy.newProxyInstance(RoomEditor.class.getClassLoader(), new Class<?>[]{RoomEditor.class},
                (object, method, args) -> {
                    if (method.getName().equals("center")) return new RoomEditor.Point(2, 3);
                    edits.add(method.getName() + Arrays.toString(args));
                    return method.getReturnType() == boolean.class ? true : null;
                });
        try {
            ModRuntime.room(QUALIFIED + "gallery").onPaint.paint(roomContext, room);
            ModRuntime.room(QUALIFIED + "gallery").onPaint.paint(roomContext, room);
            assertEquals(List.of("set[2, 3, vanilla:empty_deco]", "plant[2, 3, " + QUALIFIED + "sprout]"), edits);
        } finally {
            ModRuntime.replaceMods(Map.of(MOD, source), List.of());
            program.retire();
        }
    }

    @Test public void rejectsAmbiguousAndMalformedDeclarations() {
        for (String source : List.of("spd.floor('a',{branch='a',branch_id='b',depths={1}})",
                "spd.floor('a',{depths={27}, boss={enabled_depths={26},mob='x'}})",
                "spd.floor('a',{depths={27},entry={from_depth=2}})",
                "spd.room('a',{kind='secret',on_paint=function() end,min_width=18,max_width=5})",
                "spd.trap('a',{depths={3,2}})", "spd.plant('a',{seed_texture='seed.jpg'})",
                "spd.plant('a',{}); spd.item('a',{})", "spd.blob('a',{particle_style='unknown'})")) {
            assertThrows(source, IOException.class, () -> compile(source));
        }
    }

    private static ScriptRuntime.Program compile(String source) throws IOException {
        return ScriptRuntime.compile(MOD, source.getBytes(StandardCharsets.UTF_8));
    }
}
