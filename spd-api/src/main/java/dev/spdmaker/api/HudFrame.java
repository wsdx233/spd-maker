package dev.spdmaker.api;

/** Immutable render-frame snapshot. Coordinates are logical pixels in the scene's UI camera. */
public final class HudFrame {
    /** Raw interval since the preceding rendered frame; zero when the clock is first primed. */
    public final long frameNanos;
    public final double dt, frameMs, fps;
    public final String sceneName;
    public final boolean multiplayer;
    public final int screenWidth, screenHeight;
    /** Java heap measurements in bytes. */
    public final long memoryUsed, memoryMax;
    public final boolean hasStatusPane;
    /** Visible player StatusPane bounds; only meaningful when hasStatusPane is true. */
    public final float statusLeft, statusTop, statusRight, statusBottom;

    /** Host integration. The status pane is absent when left >= right or top >= bottom. */
    public HudFrame(long frameNanos, String sceneName, boolean multiplayer, int screenWidth, int screenHeight,
                    long memoryUsed, long memoryMax, float statusLeft, float statusTop, float statusRight, float statusBottom) {
        this.frameNanos = frameNanos;
        dt = frameNanos / 1_000_000_000.0;
        frameMs = frameNanos / 1_000_000.0;
        fps = Perf.fpsOf(frameNanos);
        this.sceneName = sceneName;
        this.multiplayer = multiplayer;
        this.screenWidth = screenWidth;
        this.screenHeight = screenHeight;
        this.memoryUsed = memoryUsed;
        this.memoryMax = memoryMax;
        hasStatusPane = statusLeft < statusRight && statusTop < statusBottom;
        this.statusLeft = statusLeft;
        this.statusTop = statusTop;
        this.statusRight = statusRight;
        this.statusBottom = statusBottom;
    }
}
