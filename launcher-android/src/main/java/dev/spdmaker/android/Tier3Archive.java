package dev.spdmaker.android;

import com.shatteredpixel.shatteredpixeldungeon.android.BuildConfig;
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
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Narrow, explicitly versioned class-file format. Import does not load or execute any classes. */
final class Tier3Archive {
    static final String SUFFIX = ".mixin.jar";
    static final String MANIFEST = "spd.mixin.json";
    static final int MAX_MODS = 4;
    static final int MAX_BYTES = 8 * 1024 * 1024;
    final String id;
    final String[] configs;

    private Tier3Archive(String id, String[] configs) { this.id = id; this.configs = configs; }

    static Tier3Archive validate(File file) throws IOException {
        if (!InstanceStore.regular(file) || file.length() > MAX_BYTES) throw new IOException("Expected a local Tier 3 JAR up to 8 MiB.");
        Imports.rejectLinks(file);
        try (ZipFile zip = new ZipFile(file)) {
            JSONObject manifest = json(zip, MANIFEST);
            keys(manifest, "format", "id", "version", "configs");
            String id = string(manifest, "id");
            if (!Integer.valueOf(1).equals(manifest.get("format")) || !InstanceStore.validMod(id)) {
                throw new IOException("Invalid Tier 3 format or mod ID.");
            }
            if (!BuildConfig.SPD_KERNEL_VERSION.equals(string(manifest, "version"))) {
                throw new IOException("This Tier 3 mod must target kernel " + BuildConfig.SPD_KERNEL_VERSION + '.');
            }
            JSONArray list = manifest.getJSONArray("configs");
            if (list.length() == 0 || list.length() > 8) throw new IOException("Expected 1–8 Mixin configs.");
            String[] configs = new String[list.length()];
            Set<String> allowed = new HashSet<>();
            allowed.add(MANIFEST);
            allowed.add("META-INF/MANIFEST.MF");
            Set<String> declared = new HashSet<>();
            for (int i = 0; i < list.length(); i++) {
                Object name = list.get(i);
                if (!(name instanceof String) || !((String) name).matches("[A-Za-z0-9_][A-Za-z0-9_.-]{0,95}\\.mixins\\.json")
                        || !allowed.add((String) name)) throw new IOException("Invalid or repeated Mixin config name.");
                configs[i] = (String) name;
                JSONObject config = json(zip, configs[i]);
                keys(config, "required", "minVersion", "compatibilityLevel", "package", "mixins", "injectors", "priority", "mixinPriority");
                String pkg = string(config, "package");
                Object level = config.get("compatibilityLevel");
                if (!Boolean.TRUE.equals(config.get("required")) || !"0.8.7".equals(config.get("minVersion"))
                        || !("JAVA_8".equals(level) || "JAVA_11".equals(level))
                        || !pkg.matches("[A-Za-z_$][A-Za-z0-9_$]*(?:\\.[A-Za-z_$][A-Za-z0-9_$]*)+")) {
                    throw new IOException("Use a required Mixin 0.8.7 config with JAVA_8 or JAVA_11, and a named package.");
                }
                JSONObject injectors = config.getJSONObject("injectors");
                keys(injectors, "defaultRequire");
                Object require = injectors.get("defaultRequire");
                if (!(require instanceof Integer) || (Integer) require < 1) throw new IOException("Mixin injectors must be required.");
                JSONArray mixins = config.getJSONArray("mixins");
                if (mixins.length() == 0 || mixins.length() > 64) throw new IOException("Expected 1–64 Mixins per config.");
                for (int m = 0; m < mixins.length(); m++) {
                    Object namePart = mixins.get(m);
                    if (!(namePart instanceof String) || !((String) namePart).matches("[A-Za-z_$][A-Za-z0-9_$]*")
                            || !declared.add(pkg.replace('.', '/') + "/" + namePart + ".class")) {
                        throw new IOException("Bad or repeated Mixin class.");
                    }
                }
            }
            List<ZipEntry> entries = Imports.index(zip, 512);
            long remaining = MAX_BYTES;
            byte[] buffer = new byte[16384];
            for (ZipEntry entry : entries) {
                if (entry.isDirectory()) continue;
                String name = entry.getName();
                long size = entry.getSize();
                if (size < 0 || size > remaining || size > 2 * 1024 * 1024) throw new IOException("Expanded Tier 3 JAR exceeds its limits.");
                remaining -= size;
                if (name.endsWith(".class")) {
                    if (!name.matches("[A-Za-z_$][A-Za-z0-9_$]*(?:/[A-Za-z_$][A-Za-z0-9_$]*)+\\.class")
                            || name.toLowerCase(Locale.ROOT).startsWith("meta-inf/")) throw new IOException("Invalid class path: " + name);
                    declared.remove(name);
                } else if (!allowed.contains(name)) {
                    throw new IOException("Unsupported Tier 3 payload: " + name);
                }
                try (InputStream in = zip.getInputStream(entry)) { Imports.checkStream(in, null, entry, buffer, null); }
            }
            if (!declared.isEmpty()) throw new IOException("Missing declared Mixin class: " + declared.iterator().next());
            return new Tier3Archive(id, configs);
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
        File receipts = InstanceStore.child(InstanceStore.child(root, "config"), ".tier3-trust");
        File receipt = InstanceStore.child(receipts, meta.id);
        String actual = digest(archive);
        if (InstanceStore.regular(receipt)) {
            try (InputStream in = new FileInputStream(receipt)) {
                if (actual.equals(new String(Imports.read(in, 64), StandardCharsets.US_ASCII))) return actual;
            }
        }
        throw new IOException("Tier 3 trust is missing or the JAR changed: " + meta.id + ". Remove it and explicitly trust a fresh import.");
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
            return new JSONObject(new String(Imports.read(in, 16384), StandardCharsets.UTF_8));
        }
    }

    private static String string(JSONObject json, String key) throws JSONException {
        Object value = json.get(key);
        if (!(value instanceof String)) throw new JSONException("Expected string: " + key);
        return (String) value;
    }

    private static void keys(JSONObject json, String... allowed) throws IOException {
        List<String> permits = java.util.Arrays.asList(allowed);
        for (Iterator<String> it = json.keys(); it.hasNext();) {
            String key = it.next();
            if (!permits.contains(key)) throw new IOException("Unsupported Tier 3 or Mixin key: " + key);
        }
    }
}
