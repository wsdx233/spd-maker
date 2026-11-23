package dev.spdmaker.pc;

import dev.spdmaker.api.runtime.ApiArchive;
import dev.spdmaker.bridge.ui.PlatformHostBridge;
import dev.spdmaker.lua.LuaMods;
import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

/** Read-only reflection of the running PC instance. Package management stays in the desktop launcher. */
final class PcPlatformHost implements PlatformHostBridge {
    private final Path directory;
    private final Map<String, Mod> javaMods = new TreeMap<>();

    PcPlatformHost(FabricLoader fabric, Collection<ApiArchive> archives) {
        directory = fabric.getGameDir();
        for (ApiArchive archive : archives) javaMods.put(archive.id, new Mod(archive.id, archive.name, archive.version, Kind.JAVA, true));
        Path mods = directory.resolve("mods");
        for (ModContainer container : fabric.getAllMods()) {
            if (container.getOrigin().getKind() != net.fabricmc.loader.api.metadata.ModOrigin.Kind.PATH
                    || container.getOrigin().getPaths().stream().noneMatch(path -> path.toAbsolutePath().normalize().startsWith(mods))) continue;
            String id = container.getMetadata().getId();
            javaMods.put(id, new Mod(id, container.getMetadata().getName(), container.getMetadata().getVersion().getFriendlyString(), Kind.MIXIN, true));
        }
    }

    @Override public void snapshot(Reply<Snapshot> callback) {
        int saves = 0;
        try (Stream<Path> files = Files.list(directory.resolve("saves"))) {
            saves = (int) files.filter(path -> Files.isRegularFile(path.resolve("game.dat"))).count();
        } catch (IOException ignored) { /* A new instance has no saves. */ }
        String id = directory.getFileName().toString();
        Map<String, Mod> mods = new TreeMap<>(javaMods);
        LuaMods.versions().forEach((name, version) -> mods.put(name, new Mod(name, name, version, Kind.LUA, true)));
        List<Mod> rows = new ArrayList<>(mods.values());
        callback.done(new Snapshot(id, directory.toString(), Collections.singletonList(new Instance(id, id, saves)), rows,
                new Push(LuaMods.development(), false, "", 8765)), null);
    }

    @Override public void openModsFolder(Reply<Void> callback) {
        try {
            if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                throw new IOException(directory.resolve("mods").toString());
            }
            Desktop.getDesktop().open(directory.resolve("mods").toFile());
            callback.done(null, null);
        } catch (IOException | RuntimeException e) { callback.done(null, e); }
    }
}
