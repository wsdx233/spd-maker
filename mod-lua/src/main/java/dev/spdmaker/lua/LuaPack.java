package dev.spdmaker.lua;

import dev.spdmaker.api.Names;
import dev.spdmaker.api.ResourceSource;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.json.JSONException;
import org.json.JSONObject;

/** Bounded, immutable snapshot. The VM never sees a File or a ZIP handle. */
final class LuaPack implements ResourceSource {
    static final String MANIFEST = "spd.mod.json";
    private static final int MAX_FILES = 256;
    private static final int MAX_DEPTH = 8;
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final int MAX_TEXT = 64 * 1024;
    private static final int MAX_PNG_PIXELS = 4 * 1024 * 1024;

    final Manifest manifest;
    private final Map<String, byte[]> files;

    private LuaPack(Builder builder, String platform) throws IOException {
        files = builder.files;
        manifest = Manifest.read(files.get(MANIFEST), platform);
    }

    static LuaPack directory(File root, String platform) throws IOException {
        Builder builder = new Builder();
        walk(root, "", 0, (file, relative) -> {
            try (InputStream input = new FileInputStream(file)) {
                builder.add(relative, file.length(), input);
            }
        });
        return new LuaPack(builder, platform);
    }

    static LuaPack archive(File archive, String platform) throws IOException {
        if (archive.length() > MAX_BYTES) throw new IOException("Lua archive exceeds 8 MiB");
        Builder builder = new Builder();
        try (ZipFile zip = new ZipFile(archive)) {
            int entries = 0;
            for (Enumeration<? extends ZipEntry> it = zip.entries(); it.hasMoreElements();) {
                ZipEntry entry = it.nextElement();
                if (++entries > 2 * MAX_FILES) throw new IOException("Too many entries in Lua archive");
                String name = entry.getName();
                if (entry.isDirectory()) {
                    checkPath(name.substring(0, name.length() - 1));
                    continue;
                }
                try (InputStream input = zip.getInputStream(entry)) {
                    builder.add(name, entry.getSize(), input);
                }
            }
        }
        return new LuaPack(builder, platform);
    }

    // Room archives use STORED entries with known sizes. No extraction, compression bombs,
    // platform-specific destination paths, or ambiguity between local/central directory names.
    static LuaPack roomArchive(byte[] bytes) throws IOException {
        if (bytes.length == 0 || bytes.length > MAX_BYTES) throw new IOException("Invalid room archive size");
        Builder builder = new Builder();
        try (ZipInputStream input = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = input.getNextEntry()) != null) {
                if (entry.isDirectory() || entry.getMethod() != ZipEntry.STORED) {
                    throw new IOException("Unsupported room archive entry");
                }
                builder.add(entry.getName(), entry.getSize(), input);
            }
        }
        return new LuaPack(builder, "universal");
    }

    byte[] roomArchive() throws IOException {
        // Reserve both ZIP headers and the end record before allocating. No comments or ZIP64.
        int bound = 22;
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            bound += 130 + 2 * file.getKey().getBytes(StandardCharsets.UTF_8).length + file.getValue().length;
        }
        if (bound > MAX_BYTES) throw new IOException("Room archive exceeds 8 MiB: " + manifest.id);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(bound);
        CRC32 crc = new CRC32();
        try (ZipOutputStream output = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, byte[]> file : new TreeMap<>(files).entrySet()) {
                byte[] body = file.getValue();
                ZipEntry entry = new ZipEntry(file.getKey());
                entry.setMethod(ZipEntry.STORED);
                entry.setSize(body.length);
                crc.reset();
                crc.update(body);
                entry.setCrc(crc.getValue());
                output.putNextEntry(entry);
                output.write(body);
                output.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    static Map<String, Stamp> stamps(File root) throws IOException {
        Map<String, Stamp> result = new HashMap<>();
        walk(root, "", 0, (file, relative) -> {
            if (result.size() == MAX_FILES) throw new IOException("Too many files in " + root.getName());
            result.put(relative, new Stamp(file.lastModified(), file.length()));
        });
        return result;
    }

    static Manifest installedManifest(File root, String platform) throws IOException {
        File manifest = new File(root, MANIFEST);
        if (!manifest.isFile()) return null;
        if (!manifest.equals(manifest.getCanonicalFile())) throw new IOException("Symlinked Lua manifest");
        try (InputStream input = new FileInputStream(manifest)) {
            return Manifest.read(read(input, manifest.length(), MAX_TEXT, MANIFEST), platform);
        }
    }

    private interface Visitor {
        void visit(File file, String path) throws IOException;
    }

    private static void walk(File dir, String prefix, int depth, Visitor visitor) throws IOException {
        if (depth > MAX_DEPTH) throw new IOException("Lua pack contains deeply nested directories");
        File[] children = dir.listFiles();
        if (children == null) throw new IOException("Cannot list " + dir.getName());
        for (File file : children) {
            String name = file.getName();
            if (name.startsWith(".") || (!file.isDirectory() && !supported(prefix + name))) continue;
            if (!file.equals(file.getCanonicalFile())) throw new IOException("Symlinked Lua resource: " + name);
            String relative = prefix + name;
            checkPath(relative);
            if (file.isDirectory()) walk(file, relative + '/', depth + 1, visitor);
            else if (file.isFile()) visitor.visit(file, relative);
            else throw new IOException("Not a regular Lua resource: " + relative);
        }
    }

    private static boolean supported(String path) {
        return MANIFEST.equals(path) || path.endsWith(".lua") || path.endsWith(".png")
                || path.endsWith(".properties") || path.endsWith(".ogg") || path.endsWith(".mp3") || path.endsWith(".wav");
    }

    private static void checkPath(String path) throws IOException {
        if (path.length() > 240 || !Names.isResourcePath(path)) throw new IOException("Invalid Lua resource path: " + path);
    }

    boolean sameFiles(LuaPack other) {
        if (!files.keySet().equals(other.files.keySet())) return false;
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            if (!Arrays.equals(file.getValue(), other.files.get(file.getKey()))) return false;
        }
        return true;
    }

    void validate(Set<String> required) throws IOException {
        for (String path : required) bytes(path);
        long totalPixels = 0;
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            String path = file.getKey();
            if (path.endsWith(".png")) {
                long size = pngSize(file.getValue(), path);
                totalPixels += (size >>> 32) * (int) size;
                if (totalPixels > MAX_PNG_PIXELS) throw new IOException("Lua pack PNGs exceed pixel budget");
            } else if (path.endsWith(".properties")) {
                try (InputStreamReader reader = new InputStreamReader(new ByteArrayInputStream(file.getValue()),
                        StandardCharsets.UTF_8.newDecoder())) {
                    new Properties().load(reader);
                } catch (IOException | IllegalArgumentException e) {
                    throw new IOException("Invalid properties: " + path, e);
                }
            }
        }
    }

    AssetChanges assetChanges(LuaPack previous) throws IOException {
        AssetChanges changes = new AssetChanges();
        for (Map.Entry<String, byte[]> entry : files.entrySet()) {
            String path = entry.getKey();
            byte[] bytes = entry.getValue();
            byte[] old = previous.files.get(path);
            if (Arrays.equals(old, bytes)) continue;
            if (path.endsWith(".png")) {
                if (old != null && pngSize(old, path) != pngSize(bytes, path)) {
                    throw new IOException("PNG size changed; restart required: " + path);
                }
                changes.pngs.add(bytes);
            } else if (audio(path)) {
                changes.audioChanged = true;
            }
        }
        for (String path : previous.files.keySet()) {
            if (!files.containsKey(path) && audio(path)) changes.audioChanged = true;
        }
        return changes;
    }

    void validateImages(LuaMods.RenderThread renderer) throws IOException {
        for (Map.Entry<String, byte[]> entry : files.entrySet()) {
            if (entry.getKey().endsWith(".png")) {
                pngSize(entry.getValue(), entry.getKey());
                renderer.validatePng(entry.getValue());
            }
        }
    }

    private static boolean audio(String path) {
        return path.endsWith(".wav") || path.endsWith(".mp3") || path.endsWith(".ogg");
    }

    static long pngSize(byte[] bytes, String path) throws IOException {
        if (bytes.length < 33) throw new IOException("Incomplete PNG: " + path);
        ByteBuffer header = ByteBuffer.wrap(bytes);
        if (header.getLong() != 0x89504e470d0a1a0aL || header.getInt() != 13 || header.getInt() != 0x49484452) {
            throw new IOException("Invalid PNG header: " + path);
        }
        int width = header.getInt(), height = header.getInt();
        if (width < 1 || height < 1 || width > 2048 || height > 2048) throw new IOException("PNG dimensions out of range: " + path);
        return ((long) width << 32) | height;
    }

    static final class AssetChanges {
        final List<byte[]> pngs = new ArrayList<>();
        boolean audioChanged;
    }

    void addRoomAssets(Map<String, byte[]> textures) {
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            if (file.getKey().endsWith(".png")) {
                textures.put(LuaRoomPacks.assetKey(manifest.id + ':' + file.getKey()), file.getValue());
            }
        }
    }

    byte[] bytes(String path) throws IOException {
        byte[] bytes = files.get(path);
        if (bytes == null) throw new IOException("Missing Lua resource: " + path);
        return bytes;
    }

    byte[] script(String path) throws IOException {
        checkPath(path);
        if (!path.endsWith(".lua")) throw new IOException("Lua source must end in .lua: " + path);
        return bytes(path).clone();
    }

    @Override public InputStream open(String path) throws IOException {
        return new ByteArrayInputStream(bytes(path));
    }

    private static byte[] read(InputStream input, long length, int limit, String name) throws IOException {
        if (length < 0 || length > limit) throw new IOException("Lua resource too large: " + name);
        byte[] bytes = new byte[(int) length];
        int offset = 0;
        while (offset < bytes.length) {
            int n = input.read(bytes, offset, bytes.length - offset);
            if (n < 0) throw new IOException("Truncated Lua resource: " + name);
            offset += n;
        }
        if (input.read() != -1) throw new IOException("Lua resource changed while reading: " + name);
        return bytes;
    }

    private static final class Builder {
        final Map<String, byte[]> files = new HashMap<>();
        int remaining = MAX_BYTES;

        void add(String path, long size, InputStream input) throws IOException {
            checkPath(path);
            if (files.size() == MAX_FILES || files.containsKey(path) || !supported(path)) {
                throw new IOException("Unexpected or duplicate Lua resource: " + path);
            }
            int cap = path.endsWith(".png") || path.endsWith(".ogg") || path.endsWith(".wav") || path.endsWith(".mp3")
                    ? remaining : Math.min(remaining, MAX_TEXT);
            if (path.endsWith(".lua")) cap = Math.min(remaining, LuaSandbox.SOURCE_BYTES);
            byte[] bytes = read(input, size, cap, path);
            files.put(path, bytes);
            remaining -= bytes.length;
        }
    }

    static final class Stamp {
        final long time;
        final long size;
        Stamp(long time, long size) { this.time = time; this.size = size; }
        @Override public boolean equals(Object other) {
            return other instanceof Stamp && time == ((Stamp) other).time && size == ((Stamp) other).size;
        }
        @Override public int hashCode() { return Objects.hash(time, size); }
    }

    static final class Manifest {
        final String id;
        final String version;
        final String platform;
        final String side;
        final String entry;
        final Map<String, String> dependencies;
        final Map<String, String> hooks;

        private Manifest(String id, String version, String platform, String side, String entry,
                         Map<String, String> dependencies, Map<String, String> hooks) {
            this.id = id;
            this.version = version;
            this.platform = platform;
            this.side = side;
            this.entry = entry;
            this.dependencies = dependencies;
            this.hooks = hooks;
        }

        static Manifest read(byte[] bytes, String platform) throws IOException {
            if (bytes == null) throw new IOException("Missing " + MANIFEST);
            try {
                JSONObject json = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
                if (!json.has("lua_entry")) return null;
                String id = string(json, "id");
                String target = string(json, "platform");
                String side = string(json, "environment");
                if ((!target.equals(platform) && !target.equals("universal")) || (!side.equals("both") && !side.equals("client"))) return null;
                String version = string(json, "version");
                String entry = string(json, "lua_entry");
                if (!Names.isModId(id) || id.length() > 64 || !Names.isResourcePath(entry) || !entry.endsWith(".lua")
                        || json.has("entrypoints") || json.has("mixins")) {
                    throw new IOException("Invalid pure Lua manifest for " + id);
                }
                Map<String, String> deps = new TreeMap<>();
                if (json.has("depends")) {
                    JSONObject required = json.getJSONObject("depends");
                    for (Iterator<String> keys = required.keys(); keys.hasNext();) {
                        String dep = keys.next();
                        String range = string(required, dep);
                        if (!(dep.equals("spd_api") || dep.equals("spd_lua")) ||
                                !(range.equals("1.0.0") || range.equals("=1.0.0") || range.equals("*"))) {
                            throw new IOException("Unresolved Lua dependency in " + id + ": " + dep + ' ' + range);
                        }
                        deps.put(dep, range);
                    }
                }
                Map<String, String> hooks = new TreeMap<>();
                if (json.has("lua_hooks")) {
                    JSONObject all = json.getJSONObject("lua_hooks");
                    for (Iterator<String> keys = all.keys(); keys.hasNext();) {
                        String key = keys.next();
                        JSONObject hook = all.getJSONObject(key);
                        if (hook.length() != 3 || !Names.isQualifiedId(id + ':' + key)) throw new IOException("Invalid Lua Hook " + key);
                        hooks.put(key, string(hook, "class") + '#' + string(hook, "method") + string(hook, "descriptor"));
                    }
                }
                return new Manifest(id, version, target, side, entry, deps, hooks);
            } catch (JSONException e) {
                throw new IOException("Invalid Lua mod manifest: " + e.getMessage(), e);
            }
        }

        boolean same(Manifest other) {
            return other != null && id.equals(other.id) && version.equals(other.version) &&
                    platform.equals(other.platform) && side.equals(other.side) && entry.equals(other.entry)
                    && dependencies.equals(other.dependencies) && hooks.equals(other.hooks);
        }

        private static String string(JSONObject object, String key) throws JSONException {
            Object value = object.get(key);
            if (!(value instanceof String) || ((String) value).trim().isEmpty()) throw new JSONException("Expected string " + key);
            return (String) value;
        }
    }
}
