package dev.spdmaker.api.runtime;

import dev.spdmaker.api.Names;
import dev.spdmaker.api.ResourceSource;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Reads the same Tier 2 manifest and assets on JVM and on ART. */
public final class ApiArchive implements ResourceSource {
    private static final int MAX_MANIFEST_BYTES = 8 * 1024 * 1024;
    public final String id;
    public final String name, version;
    public final String entrypoint;
    public final Map<String, String> dependencies;
    public final boolean lua, luaHooks;
    private final File file;

    public ApiArchive(File file, String platform) throws IOException {
        this(file, platform, true);
    }

    public ApiArchive(File file, String platform, boolean requireApi) throws IOException {
        this.file = file;
        try (ZipFile zip = new ZipFile(file)) {
            JSONObject meta;
            try (InputStream in = openEntry(zip, "spd.mod.json")) {
                meta = new JSONObject(readManifest(in));
            }
            id = string(meta, "id");
            if (!Names.isModId(id)) throw bad("invalid mod ID: " + id);
            version = string(meta, "version");
            if (version.trim().isEmpty()) throw bad("empty version");
            name = meta.optString("name", id);
            String target = string(meta, "platform");
            if (!target.equals("universal") && !target.equals(platform)) throw bad("requires platform " + target);
            String side = string(meta, "environment");
            if (!side.equals("both") && !side.equals("client")) throw bad("not a client mod");
            dependencies = ModDependencies.read(meta);
            lua = meta.has("lua_entry");
            JSONObject hooks = meta.optJSONObject("lua_hooks");
            luaHooks = hooks != null && hooks.length() != 0;
            JSONObject entrypoints = meta.optJSONObject("entrypoints");
            if (!requireApi && (entrypoints == null || !entrypoints.has("api"))) {
                entrypoint = null;
            } else {
                JSONArray api = meta.getJSONObject("entrypoints").getJSONArray("api");
                if (api.length() != 1 || !(api.get(0) instanceof String)) {
                    throw bad("expected exactly one entrypoints.api class");
                }
                entrypoint = (String) api.get(0);
                if (!entrypoint.matches("[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)+")) {
                    throw bad("invalid entrypoint: " + entrypoint);
                }
            }
        } catch (JSONException e) {
            throw new IOException("Invalid spd.mod.json in " + file, e);
        }
    }

    @Override
    public InputStream open(String relativePath) throws IOException {
        if (!Names.isResourcePath(relativePath)) throw bad("invalid asset path " + relativePath);
        ZipFile zip = new ZipFile(file);
        try {
            return new FilterInputStream(openEntry(zip, relativePath)) {
                @Override public void close() throws IOException {
                    try { super.close(); } finally { zip.close(); }
                }
            };
        } catch (IOException | RuntimeException e) {
            zip.close();
            throw e;
        }
    }

    @Override public boolean exists(String path) {
        if (!Names.isResourcePath(path)) return false;
        try (ZipFile zip = new ZipFile(file)) {
            ZipEntry entry = zip.getEntry(path);
            return entry != null && !entry.isDirectory();
        } catch (IOException e) { return false; }
    }

    @Override public List<String> paths() {
        List<String> resources = new ArrayList<>();
        try (ZipFile zip = new ZipFile(file)) {
            zip.stream().filter(entry -> !entry.isDirectory()).forEach(entry -> {
                String path = entry.getName();
                if (Names.isResourcePath(path) && !path.startsWith(".") && !path.contains("/.")
                        && !path.endsWith(".class") && !path.endsWith(".dex") && !path.endsWith(".so")) {
                    resources.add(path);
                }
            });
        } catch (IOException e) { throw new java.io.UncheckedIOException(e); }
        resources.sort(String::compareTo);
        return resources;
    }

    private static String string(JSONObject object, String key) throws JSONException {
        Object value = object.get(key);
        if (!(value instanceof String)) throw new JSONException("Expected string: " + key);
        return (String) value;
    }

    private static InputStream openEntry(ZipFile zip, String path) throws IOException {
        ZipEntry entry = zip.getEntry(path);
        if (entry == null || entry.isDirectory()) throw new IOException("Missing " + path + " in " + zip.getName());
        return zip.getInputStream(entry);
    }

    private static String readManifest(InputStream stream) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int count;
        while ((count = stream.read(chunk)) != -1) {
            if (count > MAX_MANIFEST_BYTES - bytes.size()) throw new IOException("spd.mod.json exceeds 8 MiB");
            bytes.write(chunk, 0, count);
        }
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }

    private IOException bad(String reason) { return new IOException(file + ": " + reason); }
}
