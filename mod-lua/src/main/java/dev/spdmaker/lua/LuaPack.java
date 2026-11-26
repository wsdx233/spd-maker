package dev.spdmaker.lua;

import dev.spdmaker.api.Names;
import dev.spdmaker.api.ResourceSource;
import dev.spdmaker.api.runtime.ModDependencies;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.json.JSONException;
import org.json.JSONObject;

/** Bounded, immutable snapshot. The VM never sees a File or a ZIP handle. */
final class LuaPack implements ResourceSource {
    static final String MANIFEST = "spd.mod.json";
    static final int MAX_FILES = 4096;
    private static final int MAX_DEPTH = 32;
    static final int MAX_BYTES = 128 * 1024 * 1024;
    private static final int MAX_TEXT = 8 * 1024 * 1024;
    private static final long MAX_PNG_PIXELS = 64L * 1024 * 1024;

    final Manifest manifest;
    private final Map<String, byte[]> files;
    private String contentSha256;

    private LuaPack(Builder builder, String platform) throws IOException {
        files = Collections.unmodifiableMap(builder.files);
        manifest = Manifest.read(files.get(MANIFEST), platform);
    }

    static LuaPack installed(File file, String platform) throws IOException {
        return file.isDirectory() ? directory(file, platform) : archive(file, platform);
    }

    static LuaPack directory(File root, String platform) throws IOException {
        Builder builder = new Builder();
        walk(root, "", 0, "pc".equals(platform), new HashSet<>(), (file, relative) -> {
            try (InputStream input = new FileInputStream(file)) {
                builder.add(relative, file.length(), input);
            }
        });
        return new LuaPack(builder, platform);
    }

    static LuaPack archive(File archive, String platform) throws IOException {
        if (archive.length() > MAX_BYTES) throw new IOException("Lua archive exceeds 128 MiB");
        Builder builder = new Builder();
        try (ZipFile zip = new ZipFile(archive)) {
            int entries = 0;
            for (Enumeration<? extends ZipEntry> it = zip.entries(); it.hasMoreElements();) {
                ZipEntry entry = it.nextElement();
                if (++entries > 2 * MAX_FILES) throw new IOException("Too many entries in Lua archive");
                String name = entry.getName();
                checkPath(entry.isDirectory() ? name.substring(0, name.length() - 1) : name);
                if (hidden(name) || code(name)) continue;
                if (entry.isDirectory()) {
                    continue;
                }
                try (InputStream input = zip.getInputStream(entry)) {
                    builder.add(name, entry.getSize(), input);
                }
            }
        }
        return new LuaPack(builder, platform);
    }


    static Map<String, Stamp> stamps(File root, String platform) throws IOException {
        if (!root.isDirectory()) return Collections.singletonMap("", new Stamp(root.lastModified(), root.length()));
        Map<String, Stamp> result = new HashMap<>();
        walk(root, "", 0, "pc".equals(platform), new HashSet<>(), (file, relative) -> {
            if (result.size() == MAX_FILES) throw new IOException("Too many files in " + root.getName());
            result.put(relative, new Stamp(file.lastModified(), file.length()));
        });
        return result;
    }

    static Manifest installedManifest(File root, String platform) throws IOException {
        if (root.isFile()) {
            try (ZipFile zip = new ZipFile(root)) {
                ZipEntry entry = zip.getEntry(MANIFEST);
                if (entry == null) return null;
                try (InputStream input = zip.getInputStream(entry)) {
                    return Manifest.read(read(input, entry.getSize(), MAX_TEXT, MANIFEST), platform);
                }
            }
        }
        File manifest = new File(root, MANIFEST);
        if (!manifest.isFile()) return null;
        if (!"pc".equals(platform) && !manifest.equals(manifest.getCanonicalFile())) {
            throw new IOException("Symlinked Lua manifest");
        }
        try (InputStream input = new FileInputStream(manifest)) {
            return Manifest.read(read(input, manifest.length(), MAX_TEXT, MANIFEST), platform);
        }
    }

    private interface Visitor {
        void visit(File file, String path) throws IOException;
    }

    private static void walk(File dir, String prefix, int depth, boolean links, Set<File> ancestors,
                             Visitor visitor) throws IOException {
        if (depth > MAX_DEPTH) throw new IOException("Lua pack contains deeply nested directories");
        File canonical = dir.getCanonicalFile();
        if (!links && !dir.equals(canonical)) throw new IOException("Symlinked Lua directory: " + dir);
        if (!ancestors.add(canonical)) throw new IOException("Cyclic Lua directory symlink: " + dir);
        try {
            File[] children = canonical.listFiles();
            if (children == null) throw new IOException("Cannot list " + dir.getName());
            for (File file : children) {
                String name = file.getName();
                if (name.startsWith(".")) continue;
                String relative = prefix + name;
                checkPath(relative);
                if (!links && !file.equals(file.getCanonicalFile())) throw new IOException("Symlinked Lua resource: " + relative);
                if (file.isDirectory()) walk(file, relative + '/', depth + 1, links, ancestors, visitor);
                else if (file.isFile()) {
                    if (!code(relative)) visitor.visit(file, relative);
                } else throw new IOException("Not a regular Lua resource: " + relative);
            }
        } finally {
            ancestors.remove(canonical);
        }
    }

    private static boolean hidden(String path) {
        return path.startsWith(".") || path.contains("/.");
    }

    private static boolean code(String path) {
        return path.endsWith(".class") || path.endsWith(".dex") || path.endsWith(".so");
    }

    private static void checkPath(String path) throws IOException {
        if (path.length() > 1024 || !Names.isResourcePath(path)) throw new IOException("Invalid Lua resource path: " + path);
    }

    /** SHA-256 of the canonical path and raw bytes of each file in snapshot order. */
    synchronized String contentSha256() {
        if (contentSha256 != null) return contentSha256;
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
        // Builder uses a TreeMap of validated, canonical relative paths.
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            byte[] path = file.getKey().getBytes(StandardCharsets.UTF_8);
            byte[] bytes = file.getValue();
            hashLength(digest, path.length);
            digest.update(path);
            hashLength(digest, bytes.length);
            digest.update(bytes);
        }
        char[] hex = new char[64];
        int offset = 0;
        for (byte b : digest.digest()) {
            hex[offset++] = Character.forDigit((b & 0xff) >>> 4, 16);
            hex[offset++] = Character.forDigit(b & 0x0f, 16);
        }
        return contentSha256 = new String(hex);
    }

    private static void hashLength(MessageDigest digest, int length) {
        // Unsigned 32-bit lengths, encoded in network byte order.
        digest.update((byte) (length >>> 24));
        digest.update((byte) (length >>> 16));
        digest.update((byte) (length >>> 8));
        digest.update((byte) length);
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
                if (old != null && pngSize(old, path) != pngSize(bytes, path)) changes.rebuild = true;
                changes.pngs.add(bytes);
            } else if (audio(path)) {
                changes.audioChanged = true;
            }
        }
        for (String path : previous.files.keySet()) {
            if (!files.containsKey(path)) {
                if (audio(path)) changes.audioChanged = true;
                if (path.endsWith(".png")) changes.rebuild = true;
            }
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
        if (width < 1 || height < 1 || width > 4096 || height > 4096) throw new IOException("PNG dimensions out of range: " + path);
        return ((long) width << 32) | height;
    }

    static final class AssetChanges {
        final List<byte[]> pngs = new ArrayList<>();
        boolean audioChanged, rebuild;
    }

    Map<String, byte[]> roomAssets() {
        Map<String, byte[]> textures = new TreeMap<>();
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            if (file.getKey().endsWith(".png")) {
                textures.put(LuaRoomPacks.assetKey(manifest.id + ':' + file.getKey()), file.getValue());
            }
        }
        return textures;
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
    @Override public boolean exists(String path) { return files.containsKey(path); }

    @Override public List<String> paths() { return new ArrayList<>(files.keySet()); }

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
        final Map<String, byte[]> files = new TreeMap<>();
        int remaining = MAX_BYTES;

        void add(String path, long size, InputStream input) throws IOException {
            checkPath(path);
            if (files.size() >= MAX_FILES || files.containsKey(path)) {
                throw new IOException("Unexpected or duplicate Lua resource: " + path);
            }
            int cap = remaining;
            if (path.endsWith(".lua")) cap = Math.min(cap, 16 * 1024 * 1024);
            if (path.endsWith(".json") || path.endsWith(".txt") || path.endsWith(".properties") || path.endsWith(".md")
                    || path.endsWith(".cfg") || path.endsWith(".xml")) cap = Math.min(cap, MAX_TEXT);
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
        final boolean multiplayerSafe;
        final LuaMultiplayerMode multiplayer;
        final Map<String, String> dependencies;
        final Map<String, String> hooks;

        private Manifest(String id, String version, String platform, String side, String entry,
                         boolean multiplayerSafe, LuaMultiplayerMode multiplayer,
                         Map<String, String> dependencies, Map<String, String> hooks) {
            this.id = id;
            this.version = version;
            this.platform = platform;
            this.side = side;
            this.entry = entry;
            this.multiplayerSafe = multiplayerSafe;
            this.multiplayer = multiplayer;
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
                if (!Names.isModId(id) || id.length() > 64 || !Names.isResourcePath(entry) || !entry.endsWith(".lua")) {
                    throw new IOException("Invalid Lua manifest for " + id);
                }
                boolean multiplayerSafe = false;
                if (json.has("multiplayer_safe")) {
                    Object flag = json.get("multiplayer_safe");
                    if (!(flag instanceof Boolean)) throw new IOException("multiplayer_safe must be a boolean: " + id);
                    if (Boolean.TRUE.equals(flag) && !side.equals("client")) {
                        throw new IOException("multiplayer_safe=true requires environment=client: " + id);
                    }
                    multiplayerSafe = (Boolean) flag;
                }
                LuaMultiplayerMode multiplayer = json.has("multiplayer")
                        ? LuaMultiplayerMode.parse(json.get("multiplayer"), id) : null;
                if (multiplayerSafe) {
                    if (multiplayer != null && multiplayer != LuaMultiplayerMode.CLIENT_ONLY) {
                        throw new IOException("multiplayer conflicts with multiplayer_safe=true: " + id);
                    }
                    multiplayer = LuaMultiplayerMode.CLIENT_ONLY;
                }
                Map<String, String> deps = ModDependencies.read(json);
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
                if (!platform.equals("pc") && !hooks.isEmpty()) throw new IOException("Lua return hooks require PC: " + id);
                return new Manifest(id, version, target, side, entry, multiplayerSafe, multiplayer, deps, hooks);
            } catch (JSONException e) {
                throw new IOException("Invalid Lua mod manifest: " + e.getMessage(), e);
            }
        }

        boolean same(Manifest other) {
            return other != null && id.equals(other.id) && version.equals(other.version) &&
                    platform.equals(other.platform) && side.equals(other.side) && entry.equals(other.entry)
                    && multiplayerSafe == other.multiplayerSafe && multiplayer == other.multiplayer
                    && dependencies.equals(other.dependencies) && hooks.equals(other.hooks);
        }

        private static String string(JSONObject object, String key) throws JSONException {
            Object value = object.get(key);
            if (!(value instanceof String) || ((String) value).trim().isEmpty()) throw new JSONException("Expected string " + key);
            return (String) value;
        }
    }
}
