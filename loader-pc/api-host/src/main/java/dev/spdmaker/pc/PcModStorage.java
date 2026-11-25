package dev.spdmaker.pc;

import dev.spdmaker.api.Names;
import dev.spdmaker.api.runtime.ApiArchive;
import dev.spdmaker.bridge.DebugRuntime;
import dev.spdmaker.bridge.ui.PlatformHostBridge.Kind;
import dev.spdmaker.bridge.ui.PlatformHostBridge.Mod;
import dev.spdmaker.lua.LuaMods;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.json.JSONObject;

/** Edits only the selected instance's mods. Native edits take effect on restart. */
final class PcModStorage {
    private final Path mods;
    private final Map<String, Mod> running;

    PcModStorage(Path mods, Map<String, Mod> running) { this.mods = mods; this.running = running; }

    synchronized Map<String, Entry> entries() throws IOException {
        Map<String, Entry> result = new TreeMap<>();
        scan(mods, true, result);
        scan(disabledPath(), false, result);
        return result;
    }

    private static void scan(Path dir, boolean enabled, Map<String, Entry> entries) throws IOException {
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) return;
        try (DirectoryStream<Path> paths = Files.newDirectoryStream(dir)) {
            for (Path path : paths) {
                String name = path.getFileName().toString();
                if (name.startsWith(".") || (!Files.isDirectory(path) && !name.endsWith(".jar") && !name.endsWith(".zip"))) continue;
                Entry item;
                try { item = read(path, enabled); }
                catch (IOException | RuntimeException error) { continue; }
                if (item != null && entries.putIfAbsent(item.mod.id, item) != null) {
                    throw new IOException("Duplicate installed mod ID: " + item.mod.id);
                }
            }
        }
    }

    private static Entry read(Path file, boolean enabled) throws IOException {
        if (Files.isDirectory(file)) {
            Path manifest = file.resolve("spd.mod.json");
            if (!Files.isRegularFile(manifest) || Files.size(manifest) > 8 * 1024 * 1024) return null;
            JSONObject meta = new JSONObject(new String(Files.readAllBytes(manifest), StandardCharsets.UTF_8));
            if (!meta.has("lua_entry")) return null;
            String id = meta.getString("id");
            if (!valid(id)) return null;
            JSONObject hooks = meta.optJSONObject("lua_hooks");
            return new Entry(file, new Mod(id, meta.optString("name", id), meta.getString("version"), Kind.LUA, enabled),
                    hooks != null && hooks.length() > 0);
        }
        try (ZipFile zip = new ZipFile(file.toFile())) {
            ZipEntry fabric = zip.getEntry("fabric.mod.json");
            if (fabric != null) {
                byte[] bytes;
                try (InputStream stream = zip.getInputStream(fabric)) {
                    bytes = stream.readNBytes(65537);
                }
                if (bytes.length > 65536) throw new IOException("Fabric metadata exceeds 64 KiB");
                JSONObject meta = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
                String id = meta.getString("id");
                if (!valid(id)) throw new IOException("Invalid or reserved mod ID: " + id);
                return new Entry(file, new Mod(id, meta.optString("name", id), meta.getString("version"), Kind.MIXIN, enabled), true);
            }
            if (zip.getEntry("spd.mod.json") == null) return null;
            ApiArchive archive = new ApiArchive(file.toFile(), "pc", false);
            if (!valid(archive.id) || (archive.entrypoint == null && !archive.lua)) throw new IOException("Invalid SPD package");
            if (zip.getEntry("classes.dex") != null || zip.getEntry("spd.mixin.json") != null) {
                throw new IOException("Android executable archives cannot load on PC");
            }
            Kind kind = archive.entrypoint == null ? Kind.LUA : Kind.JAVA;
            return new Entry(file, new Mod(archive.id, archive.name, archive.version, kind, enabled), kind != Kind.LUA || archive.luaHooks);
        }
    }

    private static boolean valid(String id) {
        return Names.isModId(id) && id.length() <= 64 && !id.equals("vanilla") && !id.equals("spd");
    }

    synchronized JSONObject push(File upload, String filename) throws Exception {
        Entry incoming = read(upload.toPath(), true);
        if (incoming == null) throw new IOException("Expected a PC-compatible mod archive");
        String id = incoming.mod.id;
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded(id) && !running.containsKey(id)) {
            throw new IOException("Reserved mod ID: " + id);
        }
        if (incoming.mod.kind == Kind.LUA) LuaMods.validateArchive(upload, true);
        Entry old = entries().get(id);
        if (old != null && old.mod.kind != incoming.mod.kind) throw new IOException("Mod kind changed; remove the old package first");
        Path parent = old != null && !old.mod.enabled ? disabledPath() : mods;
        String suffix = incoming.mod.kind == Kind.LUA && !incoming.restart && !filename.endsWith(".jar") ? ".zip" : ".jar";
        Path target = parent.resolve(id + suffix);
        if ((old == null || !old.path.equals(target)) && Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Package filename is already occupied: " + target.getFileName());
        }
        Path staging = Files.createTempDirectory(mods, ".debug-edit-");
        Path previous = staging.resolve("old"), replacement = staging.resolve("new");
        boolean movedOld = false, movedNew = false;
        try {
            Files.copy(upload.toPath(), replacement);
            if (old != null) {
                Files.move(old.path, previous);
                movedOld = true;
            }
            Files.move(replacement, target, StandardCopyOption.ATOMIC_MOVE);
            movedNew = true;
            String action = incoming.restart || old != null && old.restart ? "restart_required"
                    : old != null && !old.mod.enabled ? "installed"
                    : !LuaMods.rescan(mods.toFile(), PcModStorage::reserved) ? "queued" : old == null ? "installed" : "reloaded";
            return DebugRuntime.action(id, kind(incoming), action);
        } catch (Exception error) {
            try {
                if (movedNew) Files.delete(target);
                if (movedOld) Files.move(previous, old.path);
            } catch (IOException rollback) {
                error.addSuppressed(rollback);
                // Retain a displaced previous package if the filesystem cannot restore it.
                staging = null;
            }
            throw error;
        } finally { if (staging != null) discard(staging); }
    }

    synchronized JSONObject change(String id, Boolean enable) throws Exception {
        Entry item = entries().get(id);
        if (item == null) throw new IOException("Unknown installed mod: " + id);
        if (enable != null && enable == item.mod.enabled) return DebugRuntime.action(id, kind(item), "unchanged");
        Path holding = enable == null ? Files.createTempDirectory(mods, ".debug-remove-")
                : enable ? mods : disabled();
        Path destination = holding.resolve(item.path.getFileName());
        Files.move(item.path, destination);
        String action;
        try {
            action = item.restart ? "restart_required"
                    : !LuaMods.rescan(mods.toFile(), PcModStorage::reserved) ? "queued"
                    : enable == null ? "removed" : enable ? "enabled" : "disabled";
        } catch (Exception error) {
            try { Files.move(destination, item.path); }
            catch (IOException rollback) { error.addSuppressed(rollback); }
            throw error;
        }
        if (enable == null) discard(holding);
        return DebugRuntime.action(id, kind(item), action);
    }

    private Path disabledPath() { return mods.resolveSibling("disabled-mods"); }

    private Path disabled() throws IOException {
        Path path = disabledPath();
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) Files.createDirectory(path);
        if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Expected a local disabled directory");
        return path;
    }

    private static void discard(Path path) {
        try (java.util.stream.Stream<Path> files = Files.walk(path)) {
            for (Path child : files.sorted(java.util.Comparator.reverseOrder()).toArray(Path[]::new)) Files.deleteIfExists(child);
        } catch (IOException error) { LuaMods.report("Temporary mod files", error); }
    }

    private static boolean reserved(String id) { return !valid(id) || net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded(id); }
    private static String kind(Entry entry) { return entry.mod.kind.name().toLowerCase(java.util.Locale.ROOT); }

    static final class Entry {
        final Path path;
        final Mod mod;
        final boolean restart;
        Entry(Path path, Mod mod, boolean restart) { this.path = path; this.mod = mod; this.restart = restart; }
    }
}
