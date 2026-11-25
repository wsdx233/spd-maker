package dev.spdmaker.android;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.ActivityResultRegistry;
import androidx.activity.result.contract.ActivityResultContract;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.app.ActivityOptionsCompat;
import com.badlogic.gdx.Gdx;
import com.shatteredpixel.shatteredpixeldungeon.android.AndroidLauncher;
import com.shatteredpixel.shatteredpixeldungeon.android.BuildConfig;
import dev.spdmaker.api.debug.RemoteDebugServer;
import dev.spdmaker.api.runtime.DebugConfig;
import dev.spdmaker.bridge.DebugRuntime;
import dev.spdmaker.bridge.ui.FrameTraceWindow;
import dev.spdmaker.bridge.ui.PlatformHostBridge;
import dev.spdmaker.lua.LuaMods;
import dev.spdmaker.lua.ScriptRuntime;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutionException;
import org.json.JSONArray;
import org.json.JSONObject;

/** Owns the native picker; all storage work is serialized off the render lane. */
public final class GameActivity extends AndroidLauncher implements PlatformHostBridge, FrameTraceWindow.Host {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile RemoteDebugServer debugger;
    private FrameTraceExport frameTrace;
    private final ActivityResultRegistry results = new ActivityResultRegistry() {
        @Override public <I, O> void onLaunch(int code, ActivityResultContract<I, O> contract,
                                               I input, ActivityOptionsCompat options) {
            startActivityForResult(contract.createIntent(GameActivity.this, input), code);
        }
    };
    private ActivityResultLauncher<String[]> document;
    // Only touched on the Android UI lane. A restored picker result without its
    // original pixel-UI callback is discarded rather than installing anything.
    private Reply<Import> picker;
    private boolean packPicker;
    private volatile boolean closed;
    // Only touched by the serial worker. Owns private staging until a decision.
    private PendingImport pending;

    @Override protected void onCreate(Bundle state) {
        if (BuildConfig.SPD_FRAME_TRACE) frameTrace = new FrameTraceExport(this);
        results.onRestoreInstanceState(state == null ? null : state.getBundle("spd.results"));
        document = results.register("spd.open", new ActivityResultContracts.OpenDocument(), this::picked);
        PlatformHostBridge.Host.install(this);
        super.onCreate(state);
        worker.execute(() -> {
            try { configureDebug(DebugConfig.from(new InstanceStore(this).push(AndroidHost.activeInstance()), false)); }
            catch (IOException | RuntimeException error) { LuaMods.report("Android debug listener", error); }
        });
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        Bundle registry = new Bundle();
        results.onSaveInstanceState(registry);
        state.putBundle("spd.results", registry);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (!results.dispatchResult(requestCode, resultCode, data)) super.onActivityResult(requestCode, resultCode, data);
    }

    @Override public boolean managesInstances() { return true; }
    @Override public boolean supportsRemoteDebug() { return true; }
    @Override public boolean multiplayerBlocked() { return Tier3Runtime.multiplayerBlocked(); }

    @Override public boolean frameTraceEnabled() { return BuildConfig.SPD_FRAME_TRACE; }
    @Override public FrameTraceWindow.State frameTraceState() { return frameTrace.state(); }
    @Override public void startFrameTrace() { frameTrace.start(); }
    @Override public void stopFrameTrace() { frameTrace.stop(); }
    @Override public void shareFrameTrace(Reply<Boolean> callback) {
        frameTrace.share((found, error) -> deliver(callback, found, error));
    }

    @Override public void snapshot(Reply<Snapshot> callback) {
        submit(callback, () -> {
            InstanceStore store = new InstanceStore(this);
            String active = AndroidHost.activeInstance();
            List<Instance> instances = new ArrayList<>();
            for (InstanceStore.Instance row : store.list()) instances.add(new Instance(row.id, row.name, row.saveCount));
            List<Mod> mods = new ArrayList<>();
            for (InstanceStore.Mod row : store.mods(active)) {
                mods.add(new Mod(row.id, row.name, row.version, kind(row), row.enabled));
            }
            DebugConfig settings = DebugConfig.from(store.push(active), false);
            List<String> endpoints;
            try { endpoints = RemoteDebugServer.addresses(settings.bind, settings.port); }
            catch (IllegalArgumentException invalid) { endpoints = Collections.emptyList(); }
            return new Snapshot(active, store.root(active).getPath(), instances, mods,
                    new Push(settings.development, debugger != null && debugger.isRunning(), settings.bind, settings.port,
                            settings.reflection, settings.password, endpoints));
        });
    }

    @Override public void create(String id, String label, Reply<Void> callback) {
        submit(callback, () -> {
            String name = label.trim();
            new InstanceStore(this).create(id, name.isEmpty() ? id : name);
            return null;
        });
    }

    @Override public void prepareSwitch(String id, Reply<Restart> callback) {
        submit(callback, () -> {
            InstanceStore store = new InstanceStore(this);
            if (!store.root(id).isDirectory()) throw new IOException("This instance no longer exists.");
            return prepare(store, id);
        });
    }

    @Override public void change(Mod mod, boolean enabled, boolean delete, Reply<Restart> callback) {
        submit(callback, () -> {
            InstanceStore store = new InstanceStore(this);
            String active = AndroidHost.activeInstance();
            InstanceStore.Mod selected = null;
            for (InstanceStore.Mod row : store.mods(active)) {
                if (row.id.equals(mod.id) && row.enabled == mod.enabled && kind(row) == mod.kind) {
                    if (selected != null) throw new IOException("Multiple installed mods match this entry.");
                    selected = row;
                }
            }
            if (selected == null) throw new IOException("This mod has changed. Refresh the list and try again.");
            if (!delete && enabled == selected.enabled) return null;
            if (!selected.dex) {
                store.change(active, selected, delete);
                rescan(store, active);
                return null;
            }
            if (delete && !selected.enabled) {
                Restart restart = prepare(store, active);
                store.change(active, selected, true);
                return restart;
            }
            // Stage enabled deletions as reversible disables until preparation succeeds.
            store.change(active, selected, false);
            Restart restart;
            try {
                restart = prepare(store, active);
            } catch (IOException | RuntimeException e) {
                try {
                    InstanceStore.Mod flipped = findChanged(store, active, selected);
                    store.change(active, flipped, false);
                } catch (IOException rollback) { e.addSuppressed(rollback); }
                throw e;
            }
            if (delete) store.change(active, findChanged(store, active, selected), true);
            return restart;
        });
    }

    private static InstanceStore.Mod findChanged(InstanceStore store, String active, InstanceStore.Mod before)
            throws IOException {
        for (InstanceStore.Mod row : store.mods(active)) {
            if (row.enabled != before.enabled && row.filename.equals(before.filename)) return row;
        }
        throw new IOException("The updated mod no longer exists.");
    }

    @Override public void choose(boolean pack, Reply<Import> callback) {
        runOnUiThread(() -> {
            if (closed) return;
            if (picker != null) {
                deliver(callback, null, new IOException("A document picker is already open."));
                return;
            }
            picker = callback;
            packPicker = pack;
            try { document.launch(new String[]{"*/*"}); }
            catch (RuntimeException error) {
                picker = null;
                deliver(callback, null, error);
            }
        });
    }

    private void picked(Uri uri) {
        Reply<Import> callback = picker;
        picker = null;
        if (callback == null) return;
        if (uri == null) {
            deliver(callback, null, null);
            return;
        }
        boolean pack = packPicker;
        submit(callback, () -> {
            if (pending != null) throw new IOException("Finish the pending import first.");
            if (!"content".equals(uri.getScheme())) throw new IOException("Choose a file from Android's document picker.");
            InstanceStore store = new InstanceStore(this);
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) throw new IOException("The document provider did not return a file.");
                pending = new PendingImport(Imports.stage(store, input, BuildConfig.SPD_KERNEL_VERSION, pack));
            }
            return pending;
        });
    }

    private final class PendingImport implements Import {
        private final Imports.Staged staged;
        private final boolean mixins;

        PendingImport(Imports.Staged staged) {
            this.staged = staged;
            this.mixins = staged.includesMixins();
        }

        @Override public boolean includesMixins() { return mixins; }

        @Override public List<String> executable() { return staged.trusts; }

        @Override public void decide(boolean trust, Reply<Restart> callback) {
            submit(callback, () -> {
                if (pending != this) throw new IOException("The import is no longer pending.");
                pending = null;
                try (Imports.Staged item = staged) {
                    if (!trust) return null;
                    InstanceStore store = new InstanceStore(GameActivity.this);
                    String active = AndroidHost.activeInstance();
                    item.install(store, active, true);
                    if (item.pack) return null;
                    if (item.trusts.isEmpty()) {
                        rescan(store, active);
                        return null;
                    }
                    try { return prepare(store, active); }
                    catch (IOException | RuntimeException e) {
                        if (item.includesMixins()) {
                            try {
                                for (InstanceStore.Mod row : store.mods(active)) {
                                    if (row.enabled && row.filename.equals(item.target)) store.change(active, row, true);
                                }
                            } catch (IOException rollback) { e.addSuppressed(rollback); }
                        }
                        throw e;
                    }
                }
            });
        }
    }

    @Override public void setPush(Push config, String key, Reply<Void> callback) {
        submit(callback, () -> {
            InstanceStore store = new InstanceStore(this);
            String active = AndroidHost.activeInstance();
            Properties previous = store.push(active);
            DebugConfig before = DebugConfig.from(previous, false);
            DebugConfig next = before.edited(config.development, config.enabled, config.bind, config.port,
                    config.reflection, key.isEmpty() ? before.password : key);
            try {
                configureDebug(next);
                store.writePush(active, next.properties());
            } catch (IOException | RuntimeException error) {
                try { configureDebug(before); }
                catch (IOException | RuntimeException rollback) { error.addSuppressed(rollback); }
                throw error;
            }
            return null;
        });
    }

    private synchronized void configureDebug(DebugConfig config) throws IOException {
        if (debugger != null) { debugger.close(); debugger = null; }
        if (closed) return;
        if (config.enabled) {
            debugger = RemoteDebugServer.start(config.bind, config.port, config.password, getCacheDir().getCanonicalFile(),
                    request -> DebugRuntime.handle(debug, request));
        }
        LuaMods.setDevelopment(config.development);
        LuaMods.setReflection(config.reflection);
        ScriptRuntime.setTimeoutMillis(config.timeoutMillis());
    }

    private <T> T onWorker(Operation<T> operation) throws Exception {
        if (closed) throw new IOException("Game is closing");
        try { return worker.submit(operation::run).get(); }
        catch (ExecutionException error) {
            if (error.getCause() instanceof Exception) throw (Exception) error.getCause();
            throw error;
        }
    }

    private final DebugRuntime.Host debug = new DebugRuntime.Host() {
        @Override public String platform() { return "android"; }
        @Override public String instance() { return AndroidHost.activeInstance(); }

        @Override public JSONArray mods() throws Exception {
            return onWorker(() -> {
                JSONArray result = new JSONArray();
                java.util.Map<String, String> lua = LuaMods.versions();
                for (InstanceStore.Mod mod : new InstanceStore(GameActivity.this).mods(instance())) {
                    result.put(new JSONObject().put("id", mod.id).put("name", mod.name).put("version", mod.version)
                            .put("kind", kind(mod).name().toLowerCase(Locale.ROOT)).put("enabled", mod.enabled)
                            .put("loaded", mod.dex ? AndroidHost.activeMods().containsKey(mod.id) : lua.containsKey(mod.id)));
                }
                return result;
            });
        }

        @Override public JSONObject push(File file, String name) throws Exception {
            return onWorker(() -> {
                InstanceStore store = new InstanceStore(GameActivity.this);
                try (InputStream input = new FileInputStream(file);
                     Imports.Staged item = Imports.stage(store, input, BuildConfig.SPD_KERNEL_VERSION, false)) {
                    return item.installUpdate(store, instance(), (existing, enabled) -> {
                        if (!item.trusts.isEmpty()) return DebugRuntime.action(item.label, item.includesMixins() ? "mixin" : "java", "restart_required");
                        boolean applied = !enabled || rescan(store, instance());
                        return DebugRuntime.action(item.label, "lua", !applied ? "queued" : existing ? "reloaded" : "installed");
                    });
                }
            });
        }

        @Override public JSONObject change(String id, Boolean enabled) throws Exception {
            return onWorker(() -> {
                InstanceStore store = new InstanceStore(GameActivity.this);
                String active = instance();
                InstanceStore.Mod original = null;
                for (InstanceStore.Mod row : store.mods(active)) if (row.id.equals(id)) {
                    if (original != null) throw new IOException("Multiple installed mods match: " + id);
                    original = row;
                }
                if (original == null) throw new IOException("Unknown installed mod: " + id);
                String kind = kind(original).name().toLowerCase(Locale.ROOT);
                if (enabled != null && original.enabled == enabled) return DebugRuntime.action(id, kind, "unchanged");
                if (original.dex || !original.enabled && enabled == null) {
                    store.change(active, original, enabled == null);
                    return DebugRuntime.action(id, kind, original.dex ? "restart_required" : "removed");
                }
                store.change(active, original, false);
                boolean applied;
                try { applied = rescan(store, active); }
                catch (IOException | RuntimeException error) {
                    try { store.change(active, findChanged(store, active, original), false); }
                    catch (IOException rollback) { error.addSuppressed(rollback); }
                    throw error;
                }
                if (enabled == null) store.change(active, findChanged(store, active, original), true);
                return DebugRuntime.action(id, kind, !applied ? "queued" : enabled == null ? "removed" : enabled ? "enabled" : "disabled");
            });
        }

        @Override public Runnable restart(boolean force) throws Exception {
            Restart next = onWorker(() -> prepare(new InstanceStore(GameActivity.this), instance()));
            return () -> Gdx.app.postRunnable(() -> {
                if (force || DebugRuntime.idle()) next.restart();
                else dev.spdmaker.api.runtime.ModDiagnostics.warning("Remote restart canceled because the game left the title menu");
            });
        }
    };

    private Restart prepare(InstanceStore store, String id) throws IOException {
        Tier3Runtime.prepare(this, store, id);
        return () -> runOnUiThread(() -> {
            if (closed || isFinishing()) return;
            try { GameLaunch.restart(this, id); }
            catch (IOException | RuntimeException e) { GameLaunch.error(this, "Could not schedule the game restart."); }
        });
    }

    private static boolean rescan(InstanceStore store, String id) throws IOException {
        return LuaMods.rescan(new File(store.root(id), "mods"), AndroidHost::reserved);
    }

    private static Kind kind(InstanceStore.Mod mod) { return mod.mixin ? Kind.MIXIN : mod.dex ? Kind.JAVA : Kind.LUA; }

    private interface Operation<T> { T run() throws Exception; }

    private <T> void submit(Reply<T> callback, Operation<T> operation) {
        if (closed) return;
        worker.execute(() -> {
            if (closed) return;
            try { deliver(callback, operation.run(), null); }
            catch (Exception e) { deliver(callback, null, e); }
        });
    }

    private <T> void deliver(Reply<T> callback, T value, Exception error) {
        if (!closed) Gdx.app.postRunnable(() -> {
            if (!closed) callback.done(value, error);
        });
    }

    @Override protected void onDestroy() {
        closed = true;
        synchronized (this) { if (debugger != null) { debugger.close(); debugger = null; } }
        document.unregister();
        picker = null;
        worker.execute(() -> {
            if (pending != null) try { pending.staged.close(); }
            catch (IOException ignored) { /* The private staging directory is never executable. */ }
        });
        worker.shutdown();
        boolean finished = isFinishing() && !isChangingConfigurations();
        super.onDestroy();
        // The finishing onPause has already synchronously disposed libGDX.
        if (finished) {
            if (BuildConfig.SPD_FRAME_TRACE) frameTrace.exitProcessAfterSave();
            else Process.killProcess(Process.myPid());
        }
    }
}
