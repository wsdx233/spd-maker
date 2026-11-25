package dev.spdmaker.lua;

import dev.spdmaker.api.Events;
import dev.spdmaker.api.HudDraw;
import dev.spdmaker.api.HudFrame;
import dev.spdmaker.api.HudOverlay;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ResourceSource;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class LuaHudTest {
    @Test public void framesAndCanvasAreScopedToTheLiveRevision() throws Exception {
        String script = "local line, snapshot\n"
                + "spd.on('frame_tick', function(e) snapshot = e end)\n"
                + "spd.hud('test', {layer='gameplay', on_frame=function(f)\n"
                + "  if line then assert(not pcall(line, 1, 2, 3, 4, 0xffffffff)) end\n"
                + "end, on_draw=function(f, draw)\n"
                + "  assert(f.scene == 'GameScene' and f.is_multiplayer and f.status_bottom == 46)\n"
                + "  assert(snapshot.frame_ms == f.frame_ms and snapshot.mem_used_mb == 2)\n"
                + "  assert(not pcall(draw.polyline, {1, 2, 3}, 0xffffffff))\n"
                + "  line = draw.line; draw.polyline({1, 2, 3, 4}, 0xff80aa00)\n"
                + "end})";
        String mod = "lua_hud_test";
        ResourceSource source = path -> null;
        ScriptRuntime.Program program = ScriptRuntime.compile(mod, script.getBytes(StandardCharsets.UTF_8));
        LuaTestRegistry.install(mod, program::register, source);
        try {
            HudOverlay.Hooks hooks = ModRuntime.hudHooks();
            HudOverlay overlay = hooks.all.stream().filter(entry -> entry.id.equals(mod + ":test"))
                    .findFirst().orElseThrow().overlay;
            assertFalse(hooks.global.stream().anyMatch(entry -> entry.overlay == overlay));
            HudFrame frame = new HudFrame(500_000_000L, "GameScene", true, 200, 300,
                    2_097_152, 8_388_608, 2, 8, 198, 46);
            hooks.frameEvents.post(new Events.FrameTick(frame));
            Canvas canvas = new Canvas();
            for (int i = 0; i < 2; i++) {
                overlay.onFrame.accept(frame);
                overlay.onDraw.draw(frame, canvas);
            }
            assertEquals(2, canvas.plots);
            program.retire();
            overlay.onDraw.draw(frame, canvas);
            assertEquals(2, canvas.plots);
        } finally {
            ModRuntime.replaceMods(Map.of(mod, source), List.of());
        }
    }

    private static final class Canvas implements HudDraw {
        int plots;
        float[] points;

        @Override public void polyline(float[] xy, int count, int argb) {
            assertEquals(2, count);
            assertEquals(0xff80aa00, argb);
            for (int i = 0; i < 4; i++) assertEquals(i + 1, xy[i], 0);
            if (points != null) assertSame(points, xy);
            points = xy;
            plots++;
        }

        @Override public void line(float x1, float y1, float x2, float y2, int argb) { fail("stale canvas"); }
        @Override public void rect(float x, float y, float width, float height, int argb) { fail("unexpected rect"); }
        @Override public void text(float x, float y, String text, int size, int rgb) { fail("unexpected text"); }
    }
}
