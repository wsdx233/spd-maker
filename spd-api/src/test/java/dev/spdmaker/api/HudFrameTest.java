package dev.spdmaker.api;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class HudFrameTest {
    @Test public void clockUsesRawIntervalsAndExcludesPause() {
        Perf.FrameClock clock = new Perf.FrameClock();
        clock.record(0);
        assertEquals(0, clock.elapsed);
        clock.record(500_000_000);
        assertEquals(500_000_000, clock.elapsed);
        assertEquals(2.0, Perf.fpsOf(clock.elapsed), 0);
        clock.reset();
        clock.record(500_000_000_000L);
        assertEquals(0, clock.elapsed);
        clock.record(500_016_000_000L);
        assertEquals(16_000_000, clock.elapsed);
    }

    @Test public void clockSupportsNanoTimeWraparoundAndZeroElapsed() {
        Perf.FrameClock clock = new Perf.FrameClock();
        clock.record(Long.MAX_VALUE - 4);
        clock.record(Long.MIN_VALUE + 5);
        assertEquals(10, clock.elapsed);
        clock.record(Long.MIN_VALUE + 5);
        assertEquals(0, clock.elapsed);
        assertEquals(0, Perf.fpsOf(clock.elapsed), 0);
    }

    @Test public void hooksSeparateLayersWithoutChangingOrder() {
        HudOverlay global = new HudOverlay(HudOverlay.Layer.GLOBAL, frame -> { }, null);
        HudOverlay gameplay = new HudOverlay(HudOverlay.Layer.GAMEPLAY, null, (frame, draw) -> { });
        ModContext mod = new ModContext("fps", ignored -> null);
        mod.hudOverlay("menu", global);
        mod.hudOverlay("dungeon", gameplay);
        assertThrows(IllegalArgumentException.class, () -> mod.hudOverlay("menu", gameplay));
        mod.close();
        assertThrows(IllegalStateException.class, () -> mod.hudOverlay("extra", global));
        assertNull(HudOverlay.Hooks.create(List.of(), EventBus.EMPTY));

        HudOverlay.Entry allScenes = new HudOverlay.Entry("fps:menu", global);
        HudOverlay.Entry dungeon = new HudOverlay.Entry("fps:dungeon", gameplay);
        EventBus events = new EventBus(List.of(new EventBus.Subscription<>(Events.FrameTick.class, 0, e -> { })));
        HudOverlay.Hooks hooks = HudOverlay.Hooks.create(List.of(allScenes, dungeon), events);
        assertEquals(List.of(allScenes), hooks.global);
        assertEquals(List.of(allScenes, dungeon), hooks.all);
        assertSame(events, hooks.frameEvents);
    }

    @Test public void snapshotKeepsNativePaneBoundsAndRawTime() {
        HudFrame frame = new HudFrame(500_000_000, "GameScene", true, 200, 360, 7, 9, 5, 7, 180, 45);
        assertEquals(0.5, frame.dt, 0);
        assertEquals(500, frame.frameMs, 0);
        assertEquals(2, frame.fps, 0);
        assertTrue(frame.multiplayer);
        assertTrue(frame.hasStatusPane);
        assertEquals(45, frame.statusBottom, 0);
        assertNull(new Events.FrameTick(frame).world());
        assertFalse(new HudFrame(0, "TitleScene", false, 100, 100, 7, 9, 0, 0, 0, 0).hasStatusPane);
    }
}
