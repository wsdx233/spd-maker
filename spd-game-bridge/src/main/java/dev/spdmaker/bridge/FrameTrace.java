package dev.spdmaker.bridge;

import java.io.IOException;
import java.io.Writer;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** Opt-in, render-lane-only sampler. The completed report is handed off for formatting. */
public final class FrameTrace {
    public static final int MAX_SECONDS = 60;
    private static final int MAX_FRAMES = 16_384;
    private static final long MAX_NANOS = MAX_SECONDS * 1_000_000_000L;
    private static final int TIME = 0, PERIOD = 1, OUTSIDE = 2, RENDER = 3, CPU = 4;
    private static final int PHASE_OFFSET = 5;
    private static final Phase[] PHASES = Phase.values();
    private static final Value[] VALUES = Value.values();
    private static final int VALUE_OFFSET = PHASE_OFFSET + PHASES.length;
    private static final int COLS = VALUE_OFFSET + VALUES.length;
    private static volatile Capture active;

    public enum Phase {
        GL_CLEAR, DRAW, STEP, INPUT, SCENE_UPDATE, CAMERA, FOG_TEXTURE, VBO_UPLOAD, AUTHORITY_SWAP,
        ROOM_UPDATE, HOST_TICK, CLIENT_TICK, HOST_INBOX, HOST_WINDOWS, HOST_RESOLVE, HOST_VISION,
        HOST_PUBLISH, HOST_SNAPSHOT, HOST_MIRROR_CAPTURE, HOST_MIRROR_SEND, MIRROR_INGEST,
        MIRROR_FRAME, EFFECT_REPLAY, MIRROR_COMMIT, ROOM_HUD, ROUTE_DRAW, HOST_ACTOR_SIM, HOST_SHADOWCAST,
        ROOM_LANDING_COMMIT
    }

    public enum Value {
        GAME_ELAPSED_US, POSE_VALID, HERO_MOVING, HERO_DX_PX256, HERO_DY_PX256,
        CAMERA_DX_PX256, CAMERA_DY_PX256, ZOOM_X1000, FOG_UPDATES, VBO_UPLOADS, VBO_BYTES, AUTHORITY_SWAPS,
        ROOM_MODE, ROOM_FLAGS, BACKLOG, APPLIED_REV, RECEIVED_REV, REPLAY_RATE_X1000,
        LOCAL_MOTIONS, TURNS, VISION_REFRESHES, MIRROR_CAPTURES, CELL_REQUESTS, ACTION_SUBMITS, ACTORS_RUN,
        SHADOW_CASTS, SHADOW_CACHE_HITS
    }

    public enum Reason { MANUAL, LIMIT, PAUSE }

    private FrameTrace() { }

    public static boolean recording() { return active != null; }

    public static void start(LongSupplier threadCpuNanos, Consumer<Report> completed) {
        if (active != null) throw new IllegalStateException("Frame recording is already active");
        active = new Capture(Objects.requireNonNull(threadCpuNanos), Objects.requireNonNull(completed));
    }

    public static void stop(Reason reason) {
        Capture c = active;
        if (c == null || c.owner != Thread.currentThread()) return;
        active = null;
        // A stop pressed from inside input dispatch excludes that partial frame.
        c.completed.accept(new Report(c.rows, c.frames, c.started, reason));
    }

    public static void beginFrame() {
        Capture c = active;
        if (c == null || c.owner != Thread.currentThread()) return;
        c.start = System.nanoTime();
        c.cpu = c.threadCpuNanos.getAsLong();
        c.inFrame = true;
        int row = c.frames * COLS;
        c.rows[row + TIME] = micros(c.start - c.started);
        if (c.frames != 0) {
            c.rows[row + PERIOD] = micros(c.start - c.previousStart);
            c.rows[row + OUTSIDE] = micros(c.start - c.previousEnd);
        }
    }

    public static void endFrame() {
        Capture c = currentFrame();
        if (c == null) return;
        long end = System.nanoTime();
        long cpuEnd = c.threadCpuNanos.getAsLong();
        int row = c.frames * COLS;
        c.rows[row + RENDER] = micros(end - c.start);
        c.rows[row + CPU] = c.cpu >= 0 && cpuEnd >= c.cpu ? micros(cpuEnd - c.cpu) : -1;
        c.previousStart = c.start;
        c.previousEnd = end;
        c.inFrame = false;
        if (++c.frames == MAX_FRAMES || end - c.started >= MAX_NANOS) stop(Reason.LIMIT);
    }

    public static boolean sampling() { return currentFrame() != null; }

    public static long begin() { return sampling() ? System.nanoTime() : 0; }

    public static void end(Phase phase, long start) {
        if (start == 0) return;
        Capture c = currentFrame();
        if (c != null) c.rows[c.frames * COLS + PHASE_OFFSET + phase.ordinal()] += micros(System.nanoTime() - start);
    }

    // For paired injections around a single non-recursive call site.
    public static void open(Phase phase) {
        Capture c = currentFrame();
        if (c != null) c.marks[phase.ordinal()] = System.nanoTime();
    }

    public static void close(Phase phase) {
        Capture c = currentFrame();
        if (c == null) return;
        long start = c.marks[phase.ordinal()];
        c.marks[phase.ordinal()] = 0;
        if (start != 0) c.rows[c.frames * COLS + PHASE_OFFSET + phase.ordinal()] += micros(System.nanoTime() - start);
    }

    public static void add(Value value, int amount) {
        Capture c = currentFrame();
        if (c != null) c.rows[c.frames * COLS + VALUE_OFFSET + value.ordinal()] += amount;
    }

    public static void set(Value value, int amount) {
        Capture c = currentFrame();
        if (c != null) c.rows[c.frames * COLS + VALUE_OFFSET + value.ordinal()] = amount;
    }

    /** Sample the pose actually drawn, not the authoritative tile. Store deltas only. */
    public static void pose(Object sprite, float x, float y, boolean moving,
                            Object camera, float cx, float cy, float zoom) {
        Capture c = currentFrame();
        if (c == null) return;
        int row = c.frames * COLS + VALUE_OFFSET;
        if (sprite != null) {
            c.rows[row + Value.HERO_MOVING.ordinal()] = moving ? 1 : 0;
            c.rows[row + Value.ZOOM_X1000.ordinal()] = Math.round(zoom * 1000f);
            if (c.sprite == sprite && c.camera == camera && c.zoom == zoom) {
                c.rows[row + Value.POSE_VALID.ordinal()] = 1;
                c.rows[row + Value.HERO_DX_PX256.ordinal()] = Math.round((x - c.x) * 256f);
                c.rows[row + Value.HERO_DY_PX256.ordinal()] = Math.round((y - c.y) * 256f);
                c.rows[row + Value.CAMERA_DX_PX256.ordinal()] = Math.round((cx - c.cx) * 256f);
                c.rows[row + Value.CAMERA_DY_PX256.ordinal()] = Math.round((cy - c.cy) * 256f);
            }
        }
        c.sprite = sprite;
        c.camera = camera;
        c.x = x;
        c.y = y;
        c.cx = cx;
        c.cy = cy;
        c.zoom = zoom;
    }

    private static Capture currentFrame() {
        Capture c = active;
        return c != null && c.owner == Thread.currentThread() && c.inFrame ? c : null;
    }

    private static int micros(long nanos) {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0, nanos / 1_000));
    }

    private static final class Capture {
        final int[] rows = new int[MAX_FRAMES * COLS];
        final long[] marks = new long[PHASES.length];
        final Thread owner = Thread.currentThread();
        final long started = System.nanoTime();
        final LongSupplier threadCpuNanos;
        final Consumer<Report> completed;
        int frames;
        boolean inFrame;
        long start, cpu, previousStart, previousEnd;
        Object sprite, camera;
        float x, y, cx, cy, zoom;

        Capture(LongSupplier threadCpuNanos, Consumer<Report> completed) {
            this.threadCpuNanos = threadCpuNanos;
            this.completed = completed;
        }
    }

    public static final class Report {
        private final int[] rows;
        private final int frames;
        private final long started;
        private final Reason reason;

        private Report(int[] rows, int frames, long started, Reason reason) {
            this.rows = rows;
            this.frames = frames;
            this.started = started;
            this.reason = reason;
        }

        public long startedAtNanos() { return started; }
        public int frames() { return frames; }

        public void write(Writer writer) throws IOException {
            writer.write("\n# SPD frame trace v1\n");
            writer.write("# frames=" + frames + " stop=" + reason + "\n");
            writer.write("# Timings are microseconds. Phase timings are inclusive; nested phases are not additive.\n");
            writer.write("# period_us = previous render_us + current outside_us (up to rounding).\n");
            writer.write("# outside_us includes backend work, render scheduling, and possibly swap/present waits; not GPU timing.\n");
            writer.write("# render_cpu_us is thread CPU time, or -1 when unavailable. First period/outside are unobserved (0).\n");
            writer.write("# Pose deltas are 1/256 world pixel, measured at draw; pose_valid=0 marks a missing baseline.\n");
            writer.write("# room_mode: 0=not in room update, 1=in-process host, 2=guest.\n");
            writer.write("# room_flags: 1=presenting 2=effects pending 4=buffered input 8=combat.\n");
            writer.write("# Nonzero timing samples: metric,count,p50_us,p95_us,p99_us,max_us\n");
            int[] work = new int[frames];
            summary(writer, "period_us", PERIOD, work);
            summary(writer, "outside_us", OUTSIDE, work);
            summary(writer, "render_us", RENDER, work);
            summary(writer, "render_cpu_us", CPU, work);
            for (Phase phase : PHASES) summary(writer, name(phase) + "_us", PHASE_OFFSET + phase.ordinal(), work);

            writer.write("frame,t_us,period_us,outside_us,render_us,render_cpu_us");
            for (Phase phase : PHASES) writer.write("," + name(phase) + "_us");
            for (Value value : VALUES) writer.write("," + name(value));
            writer.write('\n');
            char[] text = new char[12 * (COLS + 1) + 1];
            StringBuilder row = new StringBuilder(text.length);
            for (int i = 0; i < frames; i++) {
                row.setLength(0);
                row.append(i + 1);
                for (int j = 0; j < COLS; j++) row.append(',').append(rows[i * COLS + j]);
                row.append('\n');
                row.getChars(0, row.length(), text, 0);
                writer.write(text, 0, row.length());
            }
        }

        private void summary(Writer writer, String metric, int column, int[] work) throws IOException {
            int count = 0;
            for (int i = 0; i < frames; i++) {
                int value = rows[i * COLS + column];
                if (value > 0) work[count++] = value;
            }
            if (count == 0) return;
            Arrays.sort(work, 0, count);
            writer.write("# " + metric + "," + count + "," + percentile(work, count, 50) + ","
                    + percentile(work, count, 95) + "," + percentile(work, count, 99) + "," + work[count - 1] + "\n");
        }

        private static int percentile(int[] values, int count, int percent) {
            return values[(count * percent + 99) / 100 - 1];
        }

        private static String name(Enum<?> value) { return value.name().toLowerCase(Locale.ROOT); }
    }
}
