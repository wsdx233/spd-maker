package dev.spdmaker.api.runtime;

import dev.spdmaker.api.Names;
import dev.spdmaker.api.ResourceSource;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Reads the same Tier 2 manifest and assets on JVM and on ART. */
public final class ApiArchive implements ResourceSource {
    private static final int MAX_MANIFEST_BYTES = 64 * 1024;
    public final String id;
    public final String name, version;
    public final String entrypoint;
    private final File file;

    public ApiArchive(File file, String platform) throws IOException {
        this.file = file;
        try (ZipFile zip = new ZipFile(file)) {
            if (zip.getEntry("fabric.mod.json") != null) throw bad("Fabric mods are not pure API mods");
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
            if (meta.has("lua_entry") || (meta.has("mixins") && meta.getJSONArray("mixins").length() != 0)) {
                throw bad("Lua and Mixin declarations are not supported by the API loader");
            }
            if (meta.has("depends")) {
                JSONObject deps = meta.getJSONObject("depends");
                for (Iterator<String> i = deps.keys(); i.hasNext();) {
                    String mod = i.next();
                    String version = string(deps, mod);
                    if (!mod.equals("spd_api") || !(version.equals("1.0.0") || version.equals("=1.0.0") || version.equals("*"))) {
                        throw bad("unresolved dependency " + mod + ": " + version);
                    }
                }
            }
            JSONObject entrypoints = meta.getJSONObject("entrypoints");
            JSONArray api = entrypoints.getJSONArray("api");
            if (entrypoints.length() != 1 || api.length() != 1 || !(api.get(0) instanceof String)) {
                throw bad("expected exactly one entrypoints.api class");
            }
            entrypoint = (String) api.get(0);
            if (!entrypoint.matches("[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)+")) {
                throw bad("invalid entrypoint: " + entrypoint);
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
            if (count > MAX_MANIFEST_BYTES - bytes.size()) throw new IOException("spd.mod.json exceeds 64 KiB");
            bytes.write(chunk, 0, count);
        }
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }

    private IOException bad(String reason) { return new IOException(file + ": " + reason); }
}
