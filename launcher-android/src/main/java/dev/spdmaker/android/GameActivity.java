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
import dev.spdmaker.bridge.ui.PlatformHostBridge;
import dev.spdmaker.lua.LuaMods;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Owns the native picker; all storage work is serialized off the render lane. */
public final class GameActivity extends AndroidLauncher implements PlatformHostBridge {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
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
        results.onRestoreInstanceState(state == null ? null : state.getBundle("spd.results"));
        document = results.register("spd.open", new ActivityResultContracts.OpenDocument(), this::picked);
        PlatformHostBridge.Host.install(this);
        super.onCreate(state);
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
    @Override public boolean multiplayerBlocked() { return !Tier3Runtime.gameMods().isEmpty(); }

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
            Properties settings = store.push(active);
            String bind = settings == null ? "" : settings.getProperty("bind", "");
            int port = 8765;
            if (settings != null) {
                try { port = Integer.parseInt(settings.getProperty("port", "8765")); }
                catch (NumberFormatException ignored) { /* Show the default for a damaged file. */ }
            }
            return new Snapshot(active, store.root(active).getPath(), instances, mods,
                    new Push(InstanceStore.development(settings), InstanceStore.pushEnabled(settings), bind, port));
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
            if (config.enabled && (!config.development || config.bind.trim().isEmpty())) {
                throw new IOException("Lua push requires development mode and a private or loopback bind address.");
            }
            Properties previous = store.push(active);
            store.setPush(active, config.development, config.enabled, config.bind.trim(),
                    Integer.toString(config.port), key.trim());
            try {
                LuaMods.setDevelopment(config.development);
                AndroidHost.configurePush(this, store.push(active));
            } catch (IOException | RuntimeException e) {
                try {
                    store.writePush(active, previous);
                    LuaMods.setDevelopment(InstanceStore.development(previous));
                    AndroidHost.configurePush(this, previous);
                } catch (IOException | RuntimeException rollback) { e.addSuppressed(rollback); }
                throw e;
            }
            return null;
        });
    }

    private Restart prepare(InstanceStore store, String id) throws IOException {
        Tier3Runtime.prepare(this, store, id);
        return () -> runOnUiThread(() -> {
            if (closed || isFinishing()) return;
            try { GameLaunch.restart(this, id); }
            catch (IOException | RuntimeException e) { GameLaunch.error(this, "Could not schedule the game restart."); }
        });
    }

    private static void rescan(InstanceStore store, String id) throws IOException {
        LuaMods.rescan(new File(store.root(id), "mods"), AndroidHost::reserved);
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
        if (finished) Process.killProcess(Process.myPid());
    }
}
