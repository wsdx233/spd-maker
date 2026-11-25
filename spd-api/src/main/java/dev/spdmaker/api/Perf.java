package dev.spdmaker.api;

/** Latest measurements from the graphical client. Queries are safe outside the render thread. */
public final class Perf {
    private static final long START = System.nanoTime();
    private static final FrameClock CLOCK = new FrameClock();
    private static volatile String scene = "";
    private static volatile boolean multiplayer;

    private Perf() { }

    /** Instantaneous FPS (zero before two actual rendered frames or after pausing). */
    public static double fps() { return fpsOf(frameNanos()); }

    /** Unscaled, uncapped wall-clock interval between render starts, in milliseconds. */
    public static double frameMs() { return frameNanos() / 1_000_000.0; }

    public static long frameNanos() { return CLOCK.elapsed; }

    /** Java heap in use, in bytes (not RSS or GPU memory). */
    public static long memoryUsed() {
        Runtime heap = Runtime.getRuntime();
        return heap.totalMemory() - heap.freeMemory();
    }

    /** Maximum Java heap, in bytes. */
    public static long memoryMax() { return Runtime.getRuntime().maxMemory(); }

    /** Monotonic milliseconds since the client performance clock initialized. */
    public static long uptimeMs() { return (System.nanoTime() - START) / 1_000_000L; }

    /** The current scene's simple name, or the empty string before it is created. */
    public static String scene() { return scene; }

    /** Whether the client is presenting a native multiplayer run. */
    public static boolean isMultiplayer() { return multiplayer; }

    /** Host integration; called once immediately before a real graphical draw. */
    public static void recordFrame() { CLOCK.record(System.nanoTime()); }

    /** Host integration; a suspended client must not report the suspension as a slow frame. */
    public static void pauseFrames() { CLOCK.reset(); }

    /** Host integration; publish the scene on the render lane. */
    public static void publishScene(String name, boolean inMultiplayer) {
        scene = name;
        multiplayer = inMultiplayer;
    }

    static double fpsOf(long nanos) { return nanos > 0 ? 1_000_000_000.0 / nanos : 0; }

    static final class FrameClock {
        private boolean primed;
        private long previous;
        volatile long elapsed;

        void record(long now) {
            elapsed = primed ? Math.max(0, now - previous) : 0;
            previous = now;
            primed = true;
        }

        void reset() {
            primed = false;
            elapsed = 0;
        }
    }
}
