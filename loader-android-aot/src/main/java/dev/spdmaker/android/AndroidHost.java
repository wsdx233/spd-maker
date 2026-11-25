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
import dev.spdmaker.api.ResourceSource;
import dev.spdmaker.api.runtime.DebugConfig;
import dev.spdmaker.bridge.AssetAudio;
import dev.spdmaker.bridge.ui.TitleMenuView;
import dev.spdmaker.lua.LuaMods;
import dev.spdmaker.lua.ScriptRuntime;
import dev.spdmaker.mp.Multiplayer;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

/** Process-wide startup for the woven AndroidLauncher. No Activity is retained. */
public final class AndroidHost {
    private static InstanceStore.Lease lease;
    private static String instance;
    private static File saves;
    private static boolean ready;
    private static Set<String> javaMods, mixinMods;
    private static Map<String, String> activeMods;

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
            Map<String, String> nativeVersions = new TreeMap<>();
            for (String id : new String[]{"spd_api", "spd_bridge", "spd_lua", "spd_multiplayer", "spd_android_launcher"}) {
                nativeVersions.put(id, "1.0.0");
            }
            List<LuaMods.JavaPart> parts = loadInstalled(mods, optimized);
            DebugConfig settings = settings(store, name);
            LuaMods.setReflection(settings.reflection);
            ScriptRuntime.setTimeoutMillis(settings.timeoutMillis());
            LuaMods.setGameLoader(AndroidHost.class.getClassLoader());
            activeMods = LuaMods.load(mods, false, settings.development, AndroidHost::reserved,
                    nativeVersions, parts, java.util.Collections.emptyMap());
            Multiplayer.register();
            TitleMenuView.registerBuiltins();
            ModRuntime.freeze();
            ready = true;
        } catch (IOException | ErrnoException e) {
            if (lease != null) try { lease.close(); } catch (IOException close) { e.addSuppressed(close); }
            throw new IllegalStateException("Cannot start SPD instance " + name, e);
        }
    }

    static String activeInstance() { return instance; }
    static Map<String, String> activeMods() { return activeMods; }

    static boolean reserved(String id) {
        return "vanilla".equals(id) || javaMods.contains(id) || mixinMods.contains(id) || InstanceStore.reservedMod(id);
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


    private static DebugConfig settings(InstanceStore store, String id) {
        try { return DebugConfig.from(store.push(id), false); }
        catch (IOException error) {
            LuaMods.report("Remote debug settings", error);
            return DebugConfig.from(null, false);
        }
    }

    private static List<LuaMods.JavaPart> loadInstalled(File mods, File optimized) throws IOException, ErrnoException {
        File pins = directory(mods, ".spd-active");
        for (File old : contents(pins)) if (!old.delete()) throw new IOException("Cannot clear previous mod pin: " + old);
        List<LuaMods.JavaPart> parts = new ArrayList<>();
        Set<String> ids = new java.util.HashSet<>(mixinMods);
        byte[] buffer = new byte[16384];
        File[] files = contents(mods);
        Arrays.sort(files);
        for (File file : files) {
            if (file.getName().startsWith(".") || !file.getName().endsWith(".jar") || !file.isFile()) continue;
            try {
                boolean woven = file.getName().endsWith(Tier3Archive.SUFFIX);
                File payload;
                ApiArchive archive;
                Map<String, String> depends;
                if (woven) {
                    String id = file.getName().substring(0, file.getName().length() - Tier3Archive.SUFFIX.length());
                    payload = Tier3Runtime.archive(id);
                    if (payload == null) continue;
                    Tier3Archive mixin = Tier3Runtime.archiveMetadata(id);
                    ApiArchive api;
                    try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(payload)) {
                        api = zip.getEntry("spd.mod.json") == null ? null : new ApiArchive(payload, "android", false);
                    }
                    ResourceSource resources = Tier3Runtime.resources(id);
                    parts.add(new LuaMods.JavaPart(id, mixin.modVersion == null ? "" : mixin.modVersion,
                            file, payload, mixin.dependencies, resources, context -> {
                        if (api != null && api.entrypoint != null) instantiate(api, payload, optimized, true).register(context);
                    }));
                    continue;
                } else {
                    payload = pin(file, pins, buffer);
                    archive = Imports.validateDex(payload);
                    if (!ids.add(archive.id)) throw new IOException("Duplicate mod ID: " + archive.id);
                    depends = archive.dependencies;
                }
                parts.add(new LuaMods.JavaPart(archive.id, archive.version, file, payload, depends,
                        archive, context -> instantiate(archive, payload, optimized, woven).register(context)));
            } catch (IOException | RuntimeException error) { LuaMods.report(file.getName(), error); }
        }
        javaMods = ids;
        return parts;
    }

    private static File pin(File file, File pins, byte[] buffer) throws IOException, ErrnoException {
        StructStat original = Os.lstat(file.getPath());
        if (!file.equals(file.getCanonicalFile()) || !OsConstants.S_ISREG(original.st_mode)) {
            throw new IOException("Expected a regular local mod archive: " + file);
        }
        FileDescriptor source = Os.open(file.getPath(), OsConstants.O_RDONLY | OsConstants.O_NOFOLLOW, 0);
        try {
            StructStat opened = Os.fstat(source);
            if (opened.st_dev != original.st_dev || opened.st_ino != original.st_ino || !OsConstants.S_ISREG(opened.st_mode)) {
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


    private static SpdMod instantiate(ApiArchive archive, File file, File optimized, boolean woven) {
        ClassLoader parent = AndroidHost.class.getClassLoader();
        ClassLoader loader = woven ? parent : new DexClassLoader(file.getPath(), optimized.getPath(), null, parent);
        try {
            Class<?> entry = Class.forName(archive.entrypoint, false, loader);
            if (entry.getClassLoader() != loader) throw new IOException("Entrypoint not defined in " + file);
            return entry.asSubclass(SpdMod.class).getConstructor().newInstance();
        } catch (IOException | ReflectiveOperationException | RuntimeException | LinkageError error) {
            throw new IllegalStateException("Cannot initialize " + archive.id + " from " + file, error);
        }
    }
}
