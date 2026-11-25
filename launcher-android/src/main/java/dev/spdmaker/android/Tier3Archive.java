package dev.spdmaker.android;

import com.shatteredpixel.shatteredpixeldungeon.android.BuildConfig;
import dev.spdmaker.api.runtime.ModDependencies;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Validates Tier 3 class-file archives without defining or executing mod code. */
public final class Tier3Archive {
    static final String SUFFIX = ".mixin.jar";
    static final String MANIFEST = "spd.mixin.json";
    static final int MAX_MODS = 64;
    static final int MAX_BYTES = 128 * 1024 * 1024;
    static final int MAX_ENTRIES = 4096;
    public final String id;
    /** Kernel compatibility constraint, not the mixed package version. */
    public final String version;
    final String[] configs;
    public final boolean multiplayerSafe;
    public final boolean clientOnly;
    public final String modVersion;
    public final Map<String, String> dependencies;

    private Tier3Archive(String id, String version, String[] configs, boolean multiplayerSafe, boolean clientOnly,
                         String modVersion, Map<String, String> dependencies) {
        this.id = id;
        this.version = version;
        this.configs = configs;
        this.multiplayerSafe = multiplayerSafe;
        this.clientOnly = clientOnly;
        this.modVersion = modVersion;
        this.dependencies = java.util.Collections.unmodifiableMap(dependencies);
    }

    // Both declarations opt into multiplayer; neither grants code trust.
    static boolean safeForMultiplayer(Tier3Archive archive) {
        return archive.multiplayerSafe || archive.clientOnly;
    }

    static boolean versionMatches(String declared, String current) {
        if ("*".equals(declared)) return true;
        if (declared.endsWith("*")) return current.startsWith(declared.substring(0, declared.length() - 1));
        return current.equals(declared) || current.startsWith(declared + ".");
    }

    public static Tier3Archive validate(File file) throws IOException {
        return inspect(file, true);
    }

    /** Only for sealed cache inputs whose digest matched a previously validated recipe. */
    static Tier3Archive readVerified(File file) throws IOException { return inspect(file, false); }

    private static Tier3Archive inspect(File file, boolean verifyEntryContents) throws IOException {
        if (!InstanceStore.regular(file) || file.length() > MAX_BYTES) throw new IOException("Expected a local Tier 3 JAR up to 128 MiB.");
        try (ZipFile zip = new ZipFile(file)) {
            List<ZipEntry> entries = Imports.index(zip, MAX_ENTRIES);
            JSONObject manifest = json(zip, MANIFEST);
            keys(manifest, "format", "id", "version", "configs", "depends", "multiplayer_safe", "client_only");
            String id = string(manifest, "id");
            if (!Integer.valueOf(1).equals(manifest.get("format")) || !InstanceStore.validMod(id)) {
                throw new IOException("Invalid Tier 3 format or mod ID.");
            }
            String version = string(manifest, "version");
            if (!versionMatches(version, BuildConfig.SPD_KERNEL_VERSION)) {
                throw new IOException("This Tier 3 mod does not support kernel " + BuildConfig.SPD_KERNEL_VERSION + '.');
            }
            boolean multiplayerSafe = booleanValue(manifest, "multiplayer_safe");
            boolean clientOnly = booleanValue(manifest, "client_only");
            Map<String, String> dependencies = new TreeMap<>(ModDependencies.read(manifest));
            String modVersion = null;
            if (zip.getEntry("spd.mod.json") != null) {
                JSONObject mixed = json(zip, "spd.mod.json");
                if (!id.equals(string(mixed, "id"))) throw new IOException("Mismatched IDs in mixed Tier 3 archive: " + id);
                if (mixed.has("version")) modVersion = string(mixed, "version");
                for (Map.Entry<String, String> dependency : ModDependencies.read(mixed).entrySet()) {
                    String old = dependencies.putIfAbsent(dependency.getKey(), dependency.getValue());
                    if (old != null && !old.equals(dependency.getValue())) {
                        if ("*".equals(old)) dependencies.put(dependency.getKey(), dependency.getValue());
                        else if (!"*".equals(dependency.getValue())) throw new IOException("Conflicting dependency: " + dependency.getKey());
                    }
                }
            }
            JSONArray list = manifest.getJSONArray("configs");
            if (list.length() == 0 || list.length() > 8) throw new IOException("Expected 1–8 Mixin configs.");
            String[] configs = new String[list.length()];
            Set<String> configNames = new HashSet<>();
            Set<String> declared = new HashSet<>();
            for (int i = 0; i < list.length(); i++) {
                Object name = list.get(i);
                if (!(name instanceof String) || !((String) name).matches("[A-Za-z0-9_][A-Za-z0-9_.-]{0,95}\\.mixins\\.json")
                        || !configNames.add((String) name)) throw new IOException("Invalid or repeated Mixin config name.");
                configs[i] = (String) name;
                JSONObject config = json(zip, configs[i]);
                keys(config, "required", "minVersion", "compatibilityLevel", "package", "mixins", "injectors", "priority", "mixinPriority");
                String pkg = string(config, "package");
                String level = string(config, "compatibilityLevel");
                String minimum = string(config, "minVersion");
                if (!Boolean.TRUE.equals(config.get("required")) || !minimum.matches("(?:0\\.(?:[89]|[1-9][0-9]+)|[1-9][0-9]*\\.[0-9]+)(?:\\.[0-9]+){0,2}")
                        || !level.matches("JAVA_(?:8|9|1[0-7])")
                        || !pkg.matches("[A-Za-z_$][A-Za-z0-9_$]*(?:\\.[A-Za-z_$][A-Za-z0-9_$]*)+")) {
                    throw new IOException("Use a required Mixin config with minVersion 0.8 or newer, JAVA_8–JAVA_17, and a named package.");
                }
                if (config.has("injectors")) {
                    JSONObject injectors = config.getJSONObject("injectors");
                    keys(injectors, "defaultRequire");
                    Object require = injectors.has("defaultRequire") ? injectors.get("defaultRequire") : 0;
                    if (!(require instanceof Integer) || (Integer) require < 0) throw new IOException("Invalid Mixin injector defaultRequire.");
                }
                JSONArray mixins = config.getJSONArray("mixins");
                if (mixins.length() == 0 || mixins.length() > 64) throw new IOException("Expected 1–64 Mixins per config.");
                for (int m = 0; m < mixins.length(); m++) {
                    Object namePart = mixins.get(m);
                    if (!(namePart instanceof String) || !((String) namePart).matches("[A-Za-z_$][A-Za-z0-9_$]*(?:\\.[A-Za-z_$][A-Za-z0-9_$]*)*")
                            || !declared.add(pkg.replace('.', '/') + "/" + ((String) namePart).replace('.', '/') + ".class")) {
                        throw new IOException("Bad or repeated Mixin class.");
                    }
                }
            }
            long remaining = MAX_BYTES;
            byte[] buffer = verifyEntryContents ? new byte[16384] : null;
            for (ZipEntry entry : entries) {
                if (entry.isDirectory()) continue;
                String name = entry.getName();
                if (name.matches("classes[0-9]*\\.dex")) throw new IOException("Tier 3 code must be supplied as class files: " + name);
                long size = entry.getSize();
                if (size < 0 || size > remaining) throw new IOException("Expanded Tier 3 JAR exceeds 128 MiB.");
                remaining -= size;
                if (name.endsWith(".class")) {
                    if (!name.matches("[A-Za-z_$][A-Za-z0-9_$]*(?:/[A-Za-z_$][A-Za-z0-9_$]*)+\\.class")
                            || name.toLowerCase(Locale.ROOT).startsWith("meta-inf/")) throw new IOException("Invalid class path: " + name);
                    declared.remove(name);
                }
                if (verifyEntryContents) {
                    try (InputStream in = zip.getInputStream(entry)) { Imports.checkStream(in, null, entry, buffer, null); }
                }
            }
            if (!declared.isEmpty()) throw new IOException("Missing declared Mixin class: " + declared.iterator().next());
            return new Tier3Archive(id, version, configs, multiplayerSafe, clientOnly, modVersion, dependencies);
        } catch (JSONException e) { throw new IOException("Invalid Tier 3 or Mixin JSON: " + e.getMessage(), e); }
    }

    static void requireSupported() throws IOException {
        if (!BuildConfig.SPD_TIER3) throw new IOException("Use the Tier 3-capable Android kernel to install or play Java Mixin mods.");
    }

    static void approve(File root, String id, File archive) throws IOException {
        File receipts = InstanceStore.dir(InstanceStore.dir(root, "config"), ".tier3-trust");
        File receipt = InstanceStore.child(receipts, id);
        File temp = File.createTempFile("approve-", ".tmp", receipts);
        try {
            try (FileOutputStream out = new FileOutputStream(temp)) {
                out.write(digest(archive).getBytes(StandardCharsets.US_ASCII));
                out.getFD().sync();
            }
            InstanceStore.rename(temp, receipt);
        } finally { InstanceStore.delete(temp); }
    }

    static String approvedDigest(File root, Tier3Archive meta, File archive) throws IOException {
        return approvedDigest(root, meta.id, archive);
    }

    static String approvedDigest(File root, String id, File archive) throws IOException {
        if (!InstanceStore.validMod(id)) throw new IOException("Invalid Tier 3 mod ID: " + id);
        File receipts = InstanceStore.child(InstanceStore.child(root, "config"), ".tier3-trust");
        File receipt = InstanceStore.child(receipts, id);
        String actual = digest(archive);
        if (InstanceStore.regular(receipt)) {
            try (InputStream in = new FileInputStream(receipt)) {
                if (actual.equals(new String(Imports.read(in, 64), StandardCharsets.US_ASCII))) return actual;
            }
        }
        throw new IOException("Tier 3 trust is missing or the JAR changed: " + id + ". Remove it and explicitly trust a fresh import.");
    }

    static void forget(File root, String id) throws IOException {
        if (!InstanceStore.validMod(id)) return;
        File receipts = InstanceStore.child(InstanceStore.child(root, "config"), ".tier3-trust");
        InstanceStore.delete(InstanceStore.child(receipts, id));
    }

    static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }

    static String digest(File file) throws IOException {
        MessageDigest hash = sha256();
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[32768];
            int count;
            while ((count = in.read(buffer)) != -1) hash.update(buffer, 0, count);
        }
        byte[] bytes = hash.digest();
        char[] text = new char[bytes.length * 2];
        char[] digits = "0123456789abcdef".toCharArray();
        for (int i = 0; i < bytes.length; i++) {
            text[2 * i] = digits[(bytes[i] & 255) >>> 4];
            text[2 * i + 1] = digits[bytes[i] & 15];
        }
        return new String(text);
    }

    private static JSONObject json(ZipFile zip, String name) throws IOException, JSONException {
        ZipEntry entry = zip.getEntry(name);
        if (entry == null || entry.isDirectory()) throw new IOException("Missing " + name);
        try (InputStream in = zip.getInputStream(entry)) {
            return new JSONObject(new String(Imports.read(in, 65536), StandardCharsets.UTF_8));
        }
    }

    private static String string(JSONObject json, String key) throws JSONException {
        Object value = json.get(key);
        if (!(value instanceof String)) throw new JSONException("Expected string: " + key);
        return (String) value;
    }

    private static boolean booleanValue(JSONObject json, String key) throws JSONException {
        if (!json.has(key)) return false;
        Object value = json.get(key);
        if (!(value instanceof Boolean)) throw new JSONException("Expected boolean: " + key);
        return (Boolean) value;
    }

    private static void keys(JSONObject json, String... allowed) throws IOException {
        List<String> permits = java.util.Arrays.asList(allowed);
        for (Iterator<String> it = json.keys(); it.hasNext();) {
            String key = it.next();
            if (!permits.contains(key)) throw new IOException("Unsupported Tier 3 or Mixin key: " + key);
        }
    }
}
