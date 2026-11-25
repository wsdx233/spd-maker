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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipFile;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModOrigin;

/** Registers local native and Lua package components in dependency order. */
public final class ApiModHost implements ModInitializer {
    @Override
    public void onInitialize() {
        FabricLoader fabric = FabricLoader.getInstance();
        Path mods = fabric.getGameDir().resolve("mods");
        Map<String, String> provided = new TreeMap<>();
        Map<String, java.io.File> nativePackages = new TreeMap<>();
        for (ModContainer container : fabric.getAllMods()) {
            String id = container.getMetadata().getId();
            provided.put(id, container.getMetadata().getVersion().getFriendlyString());
            if (container.getOrigin().getKind() == ModOrigin.Kind.PATH) {
                for (Path path : container.getOrigin().getPaths()) {
                    if (path.toAbsolutePath().normalize().startsWith(mods)) nativePackages.put(id, path.toFile());
                }
            }
        }
        List<LuaMods.JavaPart> parts = new ArrayList<>();
        Map<String, ApiArchive> archives = new TreeMap<>();
        try (DirectoryStream<Path> packages = Files.newDirectoryStream(mods, "*.jar")) {
            for (Path path : packages) {
                if (!Files.isRegularFile(path) || path.getFileName().toString().startsWith(".")) continue;
                try (ZipFile zip = new ZipFile(path.toFile())) {
                    if (zip.getEntry("spd.mod.json") == null) continue;
                    boolean woven = zip.getEntry("fabric.mod.json") != null;
                    ApiArchive archive = new ApiArchive(path.toFile(), "pc", false);
                    if (archive.entrypoint == null) continue;
                    java.io.File origin = nativePackages.get(archive.id);
                    if (provided.containsKey(archive.id) && (!woven || origin == null || !Files.isSameFile(path, origin.toPath()))) {
                        throw new IOException("Duplicate package ID: " + archive.id);
                    }
                    if (woven && origin == null) throw new IOException("Fabric package must be loaded before its API component");
                    if (archives.putIfAbsent(archive.id, archive) != null) throw new IOException("Duplicate API package ID: " + archive.id);
                    parts.add(new LuaMods.JavaPart(archive.id, archive.version, path.toFile(), path.toFile(), archive.dependencies,
                            archive, context -> instantiate(path, archive, woven).register(context)));
                } catch (IOException | RuntimeException error) { LuaMods.report(path.getFileName().toString(), error); }
            }
            boolean client = !Boolean.getBoolean("spd.server");
            PcPlatformHost host = client ? new PcPlatformHost(fabric, archives.values()) : null;
            boolean dev = host != null ? host.development() : Boolean.getBoolean("spd.lua.dev");
            Map<String, String> active = LuaMods.load(mods.toFile(), true, dev,
                    id -> "vanilla".equals(id) || archives.containsKey(id) || provided.containsKey(id), provided, parts, nativePackages);
            if (client) {
                Multiplayer.register();
                host.started(active);
                PlatformHostBridge.Host.install(host);
                TitleMenuView.registerBuiltins();
            }
            ModRuntime.freeze();
            if (host != null) host.startDebugger();
            if (dev) PcLuaWatch.start(LuaMods.directories());
        } catch (IOException error) {
            throw new IllegalStateException("Cannot load SPD instance mods", error);
        }
    }

    private SpdMod instantiate(Path path, ApiArchive mod, boolean woven) {
        URLClassLoader loader = null;
        try {
            ClassLoader parent = getClass().getClassLoader();
            if (!woven) loader = new URLClassLoader(new URL[]{path.toUri().toURL()}, parent);
            Class<?> type = Class.forName(mod.entrypoint, false, woven ? parent : loader);
            if (!woven && type.getClassLoader() != loader) throw new IOException("Entrypoint is not in " + path);
            return type.asSubclass(SpdMod.class).getConstructor().newInstance();
        } catch (IOException | ReflectiveOperationException | RuntimeException | LinkageError error) {
            if (loader != null) try { loader.close(); } catch (IOException close) { error.addSuppressed(close); }
            throw new IllegalStateException("Cannot initialize " + mod.id + " from " + path, error);
        }
    }

}
