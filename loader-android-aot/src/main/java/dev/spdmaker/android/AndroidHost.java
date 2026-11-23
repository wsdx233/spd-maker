package dev.spdmaker.android;

import android.app.Activity;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;
import com.badlogic.gdx.Files;
import com.watabou.utils.FileUtils;
import dalvik.system.DexClassLoader;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.SpdMod;
import dev.spdmaker.api.runtime.ApiArchive;
import dev.spdmaker.bridge.AssetAudio;
import dev.spdmaker.bridge.ui.TitleMenuView;
import dev.spdmaker.lua.LuaMods;
import dev.spdmaker.mp.Multiplayer;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;

/** Process-wide startup for the woven AndroidLauncher. No Activity is retained. */
public final class AndroidHost {
    private static InstanceStore.Lease lease;
    private static String instance;
    private static File saves;
    private static boolean ready;
    private static Set<String> javaMods, mixinMods;

    private AndroidHost() { }

    public static synchronized void start(Activity activity) {
        if (instance != null) { requireReady(); return; }
        String name = "default";
        // Claim the process before calling any mod code. A failed or recursive startup cannot
        // replay a partly populated registry, even if the caller catches the initialization error.
        try {
            InstanceStore store = new InstanceStore(activity);
            name = GameLaunch.selected(activity, store);
            instance = name;
            lease = Tier3Runtime.claim(activity, name);
            store.clearAbandonedImports();
            File root = store.ensure(name);
            saves = directory(root, "saves");
            File mods = directory(root, "mods");
            File optimized = directory(privateRoot(activity.getCodeCacheDir()), "spd-" + name);
            AssetAudio.setCacheDirectory(directory(privateRoot(activity.getCacheDir()), "spd-audio-" + name));
            mixinMods = Tier3Runtime.gameMods();
            javaMods = loadInstalled(mods, optimized);
            Properties dev = readLuaDevelopment(directory(root, "config"));
            LuaMods.load(mods, false, InstanceStore.development(dev), AndroidHost::reserved);
            Multiplayer.register();
            TitleMenuView.registerBuiltins();
            ModRuntime.freeze();
            ready = true;
            try { configurePush(activity, dev); }
            catch (IOException e) { LuaMods.report("Android listener", e); }
        } catch (IOException | ErrnoException e) {
            if (lease != null) try { lease.close(); } catch (IOException close) { e.addSuppressed(close); }
            throw new IllegalStateException("Cannot start SPD instance " + name, e);
        }
    }

    static String activeInstance() { return instance; }

    static boolean reserved(String id) {
        return javaMods.contains(id) || mixinMods.contains(id) || InstanceStore.reservedMod(id);
    }

    static void configurePush(Activity activity, Properties dev) throws IOException {
        LuaPushReceiver.stop();
        if (!InstanceStore.pushEnabled(dev)) return;
        try {
            LuaPushReceiver.start(privateRoot(activity.getCacheDir()), dev.getProperty("bind"),
                    Integer.parseInt(dev.getProperty("port", "8765")), dev.getProperty("key"));
        } catch (IOException | RuntimeException e) {
            // Do not echo the configured address or credentials in errors.
            throw new IOException("Invalid or unavailable Lua push configuration.");
        }
    }

    public static synchronized void configureFiles(Files.FileType unusedType, String unusedPath) {
        requireReady();
        FileUtils.setDefaultFileProperties(Files.FileType.Absolute, saves.getPath() + "/");
    }

    public static synchronized String preferenceName(String vanillaName) {
        requireReady();
        return "spd." + instance + "." + vanillaName;
    }

    private static void requireReady() {
        if (!ready) throw new IllegalStateException("AndroidHost startup incomplete; restart the process");
    }

    private static File privateRoot(File root) throws IOException {
        if (root == null) throw new IOException("App-private storage is unavailable");
        // The platform itself can use /data/data as an alias for /data/user/0.
        return directory(root.getParentFile().getCanonicalFile(), root.getName());
    }

    private static File directory(File parent, String name) throws IOException {
        File dir = new File(parent, name);
        if (!dir.equals(dir.getCanonicalFile()) || (!dir.mkdir() && !dir.isDirectory())) {
            throw new IOException("Not a private directory: " + dir);
        }
        return dir;
    }

    private static File[] contents(File dir) throws IOException {
        File[] files = dir.listFiles();
        if (files == null) throw new IOException("Cannot list " + dir);
        return files;
    }

    private static Properties readLuaDevelopment(File directory) {
        File file = new File(directory, "lua-push.properties");
        if (!file.exists()) return null;
        try {
            if (!file.equals(file.getCanonicalFile()) || !file.isFile() || file.length() > 4096) {
                throw new IOException("Expected a small, app-private Lua configuration file");
            }
            Properties result = new Properties();
            try (FileInputStream input = new FileInputStream(file)) {
                result.load(input);
            }
            return result;
        } catch (IOException | IllegalArgumentException e) {
            LuaMods.report("Android listener", new IOException("Cannot read private Lua development config"));
            return null;
        }
    }

    private static Set<String> loadInstalled(File mods, File optimized) throws IOException, ErrnoException {
        // ART and the resource reader both open by path. Keep a private snapshot
        // so replacing an installed archive cannot change its live resources.
        // Android's sandbox can reject hardlinks even between private files.
        File pins = directory(mods, ".spd-active");
        for (File old : contents(pins)) {
            if (!old.delete()) throw new IOException("Cannot clear previous mod pin: " + old);
        }

        Map<String, InstalledMod> found = new TreeMap<>();
        File[] files = contents(mods);
        Arrays.sort(files);
        byte[] buffer = null;
        for (File file : files) {
            if (file.getName().startsWith(".") || !file.getName().endsWith(".jar") || file.isDirectory()) continue;
            if (file.getName().endsWith(".mixin.jar")) continue; // Already validated and woven by the selected runtime.
            if (buffer == null) buffer = new byte[16384];
            File pinned = pin(file, pins, buffer);
            InstalledMod mod = new InstalledMod(pinned);
            if (found.put(mod.archive.id, mod) != null) throw new IOException("Duplicate mod id: " + mod.archive.id);
        }
        // Match PC registration order, independent of filesystem enumeration and jar filenames.
        for (InstalledMod mod : found.values()) mod.load(optimized);
        return found.keySet();
    }

    private static File pin(File file, File pins, byte[] buffer) throws IOException, ErrnoException {
        StructStat original = Os.lstat(file.getPath());
        if (!file.equals(file.getCanonicalFile()) || !readOnlyJar(file, original)) {
            throw new IOException("Expected a local, read-only installed jar: " + file);
        }
        FileDescriptor source = Os.open(file.getPath(), OsConstants.O_RDONLY | OsConstants.O_NOFOLLOW, 0);
        try {
            StructStat opened = Os.fstat(source);
            if (opened.st_dev != original.st_dev || opened.st_ino != original.st_ino || !readOnlyJar(file, opened)) {
                throw new IOException("Installed jar changed while opening: " + file);
            }
            if (opened.st_size > Imports.MAX_DEX) throw new IOException("D8 archive exceeds 32 MiB.");
            File pinned = new File(pins, file.getName());
            if (pinned.getPath().indexOf(File.pathSeparatorChar) >= 0 || !pinned.createNewFile()) {
                throw new IOException("Cannot create private mod snapshot: " + pinned);
            }
            try (FileOutputStream out = new FileOutputStream(pinned)) {
                if (!pinned.setReadOnly()) throw new IOException("Cannot make mod read-only: " + pinned);
                int count;
                while ((count = Os.read(source, buffer, 0, buffer.length)) > 0) out.write(buffer, 0, count);
            }
            return pinned;
        } finally {
            Os.close(source);
        }
    }

    private static boolean readOnlyJar(File file, StructStat stat) {
        return OsConstants.S_ISREG(stat.st_mode) && (stat.st_mode & 0222) == 0 && !file.canWrite();
    }

    private static final class InstalledMod {
        final File file;
        final ApiArchive archive;

        InstalledMod(File file) throws IOException {
            this.file = file;
            this.archive = Imports.validateDex(file);
        }

        void load(File optimized) throws IOException {
            DexClassLoader loader = new DexClassLoader(file.getPath(), optimized.getPath(), null,
                    AndroidHost.class.getClassLoader());
            try {
                Class<?> entry = Class.forName(archive.entrypoint, false, loader);
                if (entry.getClassLoader() != loader) throw new IOException("Entrypoint not defined in " + file);
                ModRuntime.load(archive.id, entry.asSubclass(SpdMod.class).getConstructor().newInstance(), archive);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                throw new IOException("Cannot initialize " + archive.id + " from " + file, e);
            }
        }
    }
}
