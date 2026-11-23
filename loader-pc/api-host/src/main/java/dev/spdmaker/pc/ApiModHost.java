package dev.spdmaker.pc;

import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.SpdMod;
import dev.spdmaker.api.runtime.ApiArchive;
import dev.spdmaker.bridge.ui.PlatformHostBridge;
import dev.spdmaker.bridge.ui.TitleMenuView;
import dev.spdmaker.lua.LuaMods;
import dev.spdmaker.mp.Multiplayer;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipFile;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/** Loads trusted pure-Java API extensions into child loaders of Knot. */
public final class ApiModHost implements ModInitializer {
    @Override
    public void onInitialize() {
        FabricLoader fabric = FabricLoader.getInstance();
        Map<String, Path> paths = new TreeMap<>();
        Map<String, ApiArchive> archives = new TreeMap<>();
        try (DirectoryStream<Path> mods = Files.newDirectoryStream(fabric.getGameDir().resolve("mods"), "*.jar")) {
            for (Path path : mods) {
                if (!Files.isRegularFile(path)) continue;
                try (ZipFile zip = new ZipFile(path.toFile())) {
                    if (zip.getEntry("fabric.mod.json") != null || zip.getEntry("spd.mod.json") == null) continue;
                }
                ApiArchive archive = new ApiArchive(path.toFile(), "pc");
                if (paths.put(archive.id, path) != null || fabric.isModLoaded(archive.id)) {
                    throw new IOException("Duplicate mod id " + archive.id + " in " + path);
                }
                archives.put(archive.id, archive);
            }
            for (ApiArchive mod : archives.values()) load(paths.get(mod.id), mod);
            boolean dev = "true".equals(System.getProperty("spd.lua.dev"));
            LuaMods.load(fabric.getGameDir().resolve("mods").toFile(), true, dev,
                    id -> paths.containsKey(id) || fabric.isModLoaded(id));
            if (!Boolean.getBoolean("spd.server")) {
                Multiplayer.register();
                PlatformHostBridge.Host.install(new PcPlatformHost(fabric, archives.values()));
                TitleMenuView.registerBuiltins();
            }
            ModRuntime.freeze();
            if (dev) PcLuaWatch.start(LuaMods.directories());
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load SPD API mods", e);
        }
    }

    private void load(Path path, ApiArchive mod) throws IOException {
        URLClassLoader loader = new URLClassLoader(new URL[]{path.toUri().toURL()}, getClass().getClassLoader());
        try {
            Class<?> type = Class.forName(mod.entrypoint, false, loader);
            if (type.getClassLoader() != loader) throw new IllegalArgumentException("Entrypoint is not in " + path);
            ModRuntime.load(mod.id, type.asSubclass(SpdMod.class).getConstructor().newInstance(), mod);
            // Keep the loader open: its own classes may be resolved by listeners during play.
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            try { loader.close(); } catch (IOException close) { e.addSuppressed(close); }
            throw new IOException("Cannot initialize " + mod.id + " from " + path, e);
        }
    }
}
