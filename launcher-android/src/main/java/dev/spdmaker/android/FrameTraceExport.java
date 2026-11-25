package dev.spdmaker.android;

import android.content.ClipData;
import android.content.Intent;
import android.graphics.Point;
import android.net.Uri;
import android.os.Build;
import android.os.Debug;
import android.os.Process;
import android.view.Display;
import androidx.core.content.FileProvider;
import com.badlogic.gdx.Gdx;
import com.shatteredpixel.shatteredpixeldungeon.android.BuildConfig;
import dev.spdmaker.bridge.FrameTrace;
import dev.spdmaker.bridge.ui.FrameTraceWindow.State;
import dev.spdmaker.bridge.ui.PlatformHostBridge.Reply;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Android-only metadata, local report storage, and user-initiated sharing. */
final class FrameTraceExport {
    private static final String DIRECTORY = "frame-trace"; // spd_frame_trace_paths.xml
    private static final String PREFIX = "frame-trace-";
    private static final String SHARE_NAME = "frame-trace.txt";
    private static final String[] GC_KEYS = {
        "art.gc.gc-count", "art.gc.gc-time", "art.gc.blocking-gc-count", "art.gc.blocking-gc-time"
    };
    // The game process may recreate its Activity before the prior report finishes writing.
    private static final ScheduledThreadPoolExecutor WORKER = new ScheduledThreadPoolExecutor(1);

    private final GameActivity activity;
    private volatile State state = State.READY;

    FrameTraceExport(GameActivity activity) {
        this.activity = activity;
        WORKER.prestartCoreThread();
    }

    State state() { return state; }

    void start() {
        if (state == State.RECORDING || state == State.SAVING) throw new IllegalStateException();
        Capture capture = new Capture(Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        FrameTrace.start(Debug::threadCpuTimeNanos, report -> complete(capture, report));
        state = State.RECORDING;
        capture.sampling = WORKER.scheduleWithFixedDelay(capture::sample, 0, 1, TimeUnit.SECONDS);
    }

    void stop() { FrameTrace.stop(FrameTrace.Reason.MANUAL); }

    private void complete(Capture capture, FrameTrace.Report report) {
        // The render lane only hands off the frozen capture. It never reads
        // ART counters or opens a file, even on auto-stop or lifecycle pause.
        state = State.SAVING;
        capture.sampling.cancel(false);
        WORKER.execute(() -> {
            try {
                capture.sample(); // endpoint, timestamped even if the worker ran late
                save(capture, report);
                state = State.READY;
            } catch (IOException | RuntimeException e) {
                state = State.SAVE_FAILED;
            }
        });
    }

    void share(Reply<Boolean> reply) {
        WORKER.execute(() -> {
            try {
                File report = latest(new File(activity.getCacheDir(), DIRECTORY));
                if (report == null) {
                    reply.done(false, null);
                    return;
                }
                Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".frame-trace",
                        report, SHARE_NAME);
                activity.runOnUiThread(() -> {
                    if (activity.isDestroyed() || activity.isFinishing()) return;
                    try {
                        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_STREAM, uri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        send.setClipData(ClipData.newRawUri(SHARE_NAME, uri));
                        activity.startActivity(Intent.createChooser(send, null));
                        reply.done(true, null);
                    } catch (RuntimeException e) {
                        reply.done(null, e);
                    }
                });
            } catch (IOException | RuntimeException e) {
                reply.done(null, e);
            }
        });
    }

    void exitProcessAfterSave() {
        // GameActivity's synchronous libGDX pause has queued the final report, if any.
        WORKER.execute(() -> Process.killProcess(Process.myPid()));
    }

    private void save(Capture capture, FrameTrace.Report report) throws IOException {
        File cache = activity.getCacheDir();
        File directory = new File(cache, DIRECTORY);
        if (!directory.isDirectory() && !directory.mkdir()) throw new IOException("Cannot create trace directory");
        File previous = latest(directory);
        int prefixLength = PREFIX.length();
        long number = previous == null ? 1 : Long.parseLong(previous.getName().substring(prefixLength, prefixLength + 19)) + 1;
        // A fresh URI prevents an old Sharesheet grant from reading a later capture.
        File output = new File(directory, PREFIX + String.format(Locale.ROOT, "%019d", number) + '-'
                + UUID.randomUUID() + ".txt");
        File pending = new File(cache, "frame-trace.tmp"); // outside the FileProvider root
        try {
            try (FileOutputStream stream = new FileOutputStream(pending);
                 Writer writer = new BufferedWriter(new OutputStreamWriter(stream, StandardCharsets.UTF_8))) {
                capture.write(writer, report.startedAtNanos());
                report.write(writer); // size is bounded by the trace's hard frame cap
                writer.flush();
                stream.getFD().sync();
            }
            if (!pending.renameTo(output)) throw new IOException("Cannot publish trace report");
            if (previous != null && !previous.delete() && previous.exists()) throw new IOException("Cannot remove old trace");
        } finally {
            pending.delete();
        }
    }

    /** Keep only the highest published generation, also recovering from interruption during replacement. */
    private static File latest(File directory) throws IOException {
        if (!directory.exists()) return null;
        File[] reports = directory.listFiles((dir, name) -> name.startsWith(PREFIX) && name.endsWith(".txt"));
        if (reports == null) throw new IOException("Cannot list trace reports");
        File latest = null;
        for (File file : reports) {
            if (latest == null || file.getName().compareTo(latest.getName()) > 0) latest = file;
        }
        for (File file : reports) {
            if (file != latest && !file.delete() && file.exists()) throw new IOException("Cannot remove old trace");
        }
        return latest;
    }

    private final class Capture {
        private final int width, height;
        private final long[] timestamps = new long[FrameTrace.MAX_SECONDS + 2];
        private final long[][] gc = new long[GC_KEYS.length][timestamps.length];
        private int samples;
        private ScheduledFuture<?> sampling; // render lane only
        private float refreshRate;
        private int displayWidth, displayHeight;
        private boolean queriedDisplay;

        Capture(int width, int height) {
            this.width = width;
            this.height = height;
        }

        void sample() {
            if (Build.VERSION.SDK_INT >= 23 && samples < timestamps.length) {
                try {
                    long before = System.nanoTime();
                    Map<String, String> stats = Debug.getRuntimeStats();
                    timestamps[samples] = before + (System.nanoTime() - before) / 2;
                    boolean available = false;
                    for (int i = 0; i < GC_KEYS.length; i++) {
                        long value = counter(stats.get(GC_KEYS[i]));
                        gc[i][samples] = value;
                        available |= value >= 0;
                    }
                    if (available) samples++;
                } catch (RuntimeException ignored) { /* Some Android builds have no ART statistics. */ }
            }
            if (!queriedDisplay) {
                queriedDisplay = true;
                try {
                    Display display = activity.getWindowManager().getDefaultDisplay();
                    refreshRate = display.getRefreshRate(); // current target refresh rate for the app's display
                    Point size = new Point();
                    display.getRealSize(size);
                    displayWidth = size.x;
                    displayHeight = size.y;
                } catch (RuntimeException ignored) { /* Report the available fields below. */ }
            }
        }

        void write(Writer writer, long startedAtNanos) throws IOException {
            writer.write("android_model=" + Build.MODEL + "\nandroid_api=" + Build.VERSION.SDK_INT
                    + "\nandroid_build_id=" + Build.ID + "\napk_build_id=" + BuildConfig.VERSION_NAME + '+'
                    + BuildConfig.VERSION_CODE + '.' + BuildConfig.SPD_TRACE_REVISION + "\n");
            writer.write("target_display_refresh_hz=" + (refreshRate > 0 ? Float.toString(refreshRate) : "unavailable")
                    + "\ndisplay_resolution_px=" + (displayWidth > 0 ? displayWidth + "x" + displayHeight : "unavailable")
                    + "\nrender_resolution_px=" + width + "x" + height + "\n");
            writer.write("render_cpu_clock=android.os.Debug.threadCpuTimeNanos\n");
            if (samples == 0) {
                writer.write("art_gc_cumulative=unavailable\n\n");
                return;
            }
            writer.write("art_gc_cumulative (process scope; ~1s cadence plus final sample; NA=unavailable)\n"
                    + "t_us,gc_count,gc_time_ms,blocking_gc_count,blocking_gc_time_ms\n");
            for (int i = 0; i < samples; i++) {
                writer.write(Long.toString((timestamps[i] - startedAtNanos) / 1_000));
                for (long[] values : gc) {
                    writer.write(',');
                    writer.write(values[i] < 0 ? "NA" : Long.toString(values[i]));
                }
                writer.write('\n');
            }
            writer.write('\n');
        }
    }

    private static long counter(String value) {
        if (value == null) return -1;
        try { return Long.parseLong(value); }
        catch (NumberFormatException e) { return -1; }
    }
}
