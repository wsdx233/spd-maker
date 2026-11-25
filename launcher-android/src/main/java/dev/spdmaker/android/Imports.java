package dev.spdmaker.android;

import dev.spdmaker.api.Names;
import dev.spdmaker.api.runtime.ApiArchive;
import dev.spdmaker.lua.LauncherLua;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.Adler32;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.json.JSONException;
import org.json.JSONObject;

/** SAF bytes are copied once into private staging. Nothing is published until every check succeeds. */
public final class Imports {
    private static final int MIB = 1024 * 1024;
    static final int MAX_DEX = 32 * MIB;
    private static final int MAX_PACK = 256 * MIB, MAX_ENTRIES = 16384;
    static final int MAX_LUA = 128 * MIB;

    private Imports() { }

    public static final class Staged implements AutoCloseable {
        final File stage, payload;
        public final String target, label;
        public final boolean pack;
        public final List<String> trusts;
        public boolean includesMixins() {
            if (!pack) return target.endsWith(Tier3Archive.SUFFIX);
            File[] mods = new File(payload, "mods").listFiles();
            if (mods != null) for (File mod : mods) if (mod.getName().endsWith(Tier3Archive.SUFFIX)) return true;
            return false;
        }

        Staged(File stage, File payload, String target, String label, boolean pack, List<String> trusts) {
            this.stage = stage;
            this.payload = payload;
            this.target = target;
            this.label = label;
            this.pack = pack;
            this.trusts = trusts;
        }

        public void install(InstanceStore store, String instance, boolean trusted) throws IOException {
            if (!trusted && !trusts.isEmpty()) throw new IOException("Java mods require explicit trust.");
            try (InstanceStore.Lease ignored = store.edit()) {
                if (pack) {
                    File parent = store.instances();
                    InstanceStore.checkNew(parent, target);
                    for (File mod : InstanceStore.contents(InstanceStore.child(payload, "mods"))) {
                        if (mod.isFile() && mod.getName().endsWith(Tier3Archive.SUFFIX)) {
                            Tier3Archive.approve(payload, Tier3Archive.validate(mod).id, mod);
                        }
                    }
                    InstanceStore.rename(payload, InstanceStore.child(parent, target));
                    return;
                }
                File root = store.ensure(instance);
                File mods = InstanceStore.dir(root, "mods");
                List<InstanceStore.Mod> installed = store.mods(instance);
                for (InstanceStore.Mod mod : installed) {
                    if (mod.id.equals(label)) throw new IOException("Mod ID is already installed: " + label);
                }
                InstanceStore.checkNew(mods, target);
                if (target.endsWith(Tier3Archive.SUFFIX)) {
                    int count = 0;
                    for (InstanceStore.Mod mod : installed) if (mod.enabled && mod.mixin) count++;
                    if (count >= Tier3Archive.MAX_MODS) throw new IOException("At most " + Tier3Archive.MAX_MODS + " Tier 3 mods can be active.");
                    Tier3Archive.approve(root, label, payload);
                }
                InstanceStore.rename(payload, InstanceStore.child(mods, target));
            }
        }

        @FunctionalInterface public interface Applied<T> { T apply(boolean existing, boolean enabled) throws Exception; }

        /** Replace a package of the same kind, retaining its enabled state and rolling back on failure. */
        public <T> T installUpdate(InstanceStore store, String instance, Applied<T> applied) throws Exception {
            if (pack) throw new IOException("Remote updates accept individual mods only.");
            try (InstanceStore.Lease ignored = store.edit()) {
                File root = store.ensure(instance);
                File mods = InstanceStore.dir(root, "mods");
                InstanceStore.Mod existing = null;
                for (InstanceStore.Mod item : store.mods(instance)) {
                    if (!item.id.equals(label)) continue;
                    if (existing != null) throw new IOException("Duplicate installed mod ID: " + label);
                    existing = item;
                }
                boolean woven = includesMixins();
                if (existing != null && (existing.mixin != woven || existing.dex != !trusts.isEmpty())) {
                    throw new IOException("Package kind changed; remove the old package first.");
                }
                boolean enabled = existing == null || existing.enabled;
                File folder = enabled ? mods : InstanceStore.dir(mods, ".disabled");
                File destination = InstanceStore.child(folder, target);
                File original = existing == null ? null : InstanceStore.child(folder, existing.filename);
                if (!destination.equals(original)) InstanceStore.checkNew(folder, target);
                if (woven && enabled && existing == null) {
                    int count = 0;
                    for (InstanceStore.Mod item : store.mods(instance)) if (item.enabled && item.mixin) count++;
                    if (count >= Tier3Archive.MAX_MODS) throw new IOException("Too many active Tier 3 mods.");
                }
                File backup = InstanceStore.child(stage, "previous");
                boolean displaced = false, installed = false;
                try {
                    if (original != null) {
                        InstanceStore.rename(original, backup);
                        displaced = true;
                    }
                    if (woven) Tier3Archive.approve(root, label, payload);
                    InstanceStore.rename(payload, destination);
                    installed = true;
                    return applied.apply(existing != null, enabled);
                } catch (Exception error) {
                    try {
                        if (installed) InstanceStore.rename(destination, payload);
                        if (displaced) InstanceStore.rename(backup, original);
                        if (woven) {
                            if (displaced) Tier3Archive.approve(root, label, original);
                            else Tier3Archive.forget(root, label);
                        }
                    } catch (IOException rollback) {
                        error.addSuppressed(rollback);
                        keepStaging = true;
                    }
                    throw error;
                }
            }
        }

        private boolean keepStaging;
        @Override public void close() throws IOException { if (!keepStaging) InstanceStore.delete(stage); }
    }

    public static Staged stage(InstanceStore store, InputStream source, String version, boolean pack) throws IOException {
        File stage = store.staging();
        boolean complete = false;
        try {
            File candidate = InstanceStore.child(stage, "candidate.jar");
            try (FileOutputStream out = new FileOutputStream(candidate)) {
                copy(source, out, pack ? MAX_PACK : MAX_LUA);
            }
            Staged result;
            if (pack) {
                result = readPack(stage, candidate, version);
            } else {
                try (ZipFile zip = new ZipFile(candidate)) {
                    if (zip.getEntry(Tier3Archive.MANIFEST) != null) {
                        Tier3Archive.requireSupported();
                        String id = Tier3Archive.validate(candidate).id;
                        readOnly(candidate);
                        result = new Staged(stage, candidate, id + Tier3Archive.SUFFIX, id, false, java.util.Collections.singletonList(id));
                    } else if (zip.getEntry("classes.dex") != null) {
                        String id = validateDex(candidate).id;
                        readOnly(candidate);
                        result = new Staged(stage, candidate, id + ".jar", id, false, java.util.Collections.singletonList(id));
                    } else {
                        File payload = InstanceStore.dir(stage, "lua");
                        extractLua(zip, index(zip, 8192), payload);
                        String id = LauncherLua.validate(payload);
                        checkMod(id);
                        result = new Staged(stage, payload, id, id, false, java.util.Collections.emptyList());
                    }
                }
            }
            complete = true;
            return result;
        } finally { if (!complete) InstanceStore.delete(stage); }
    }

    private static Staged readPack(File stage, File candidate, String version) throws IOException {
        File root = InstanceStore.dir(stage, "instance");
        InstanceStore.layout(root);
        File mods = InstanceStore.child(root, "mods");
        try (ZipFile zip = new ZipFile(candidate)) {
            List<ZipEntry> entries = index(zip, MAX_ENTRIES);
            Meta meta = new Meta(zip, version);
            for (ZipEntry entry : entries) {
                String path = path(entry);
                if ("spdpack.json".equals(path) && !entry.isDirectory()) continue;
                if ("mods".equals(path) && entry.isDirectory()) continue;
                if (!path.startsWith("mods/")) throw new IOException("Unexpected .spdpack entry: " + path);
                String[] parts = path.split("/", -1);
                if (parts.length < 2 || parts[1].startsWith(".")) throw new IOException("Invalid mod path.");
                if (parts.length == 2 && !entry.isDirectory() && !parts[1].endsWith(".jar")) {
                    throw new IOException(".spdpack only accepts Java mod JARs or Lua mod directories.");
                }
                if (parts.length > 2) checkLuaResource(path.substring(6 + parts[1].length()), entry.isDirectory());
            }
            // Extract only the already-validated mod subtree. Never read preferences, saves or config from a pack.
            long remaining = MAX_PACK;
            byte[] buffer = new byte[16384];
            for (ZipEntry entry : entries) {
                if (!path(entry).startsWith("mods/")) continue;
                remaining -= extractEntry(zip, entry, root, remaining, buffer);
            }
            Set<String> ids = new HashSet<>();
            List<String> trusts = new ArrayList<>();
            int mixinCount = 0;
            for (File mod : InstanceStore.contents(mods)) {
                String id;
                if (mod.isDirectory()) {
                    id = LauncherLua.validate(mod);
                } else {
                    if (mod.getName().endsWith(Tier3Archive.SUFFIX)) {
                        Tier3Archive.requireSupported();
                        if (++mixinCount > Tier3Archive.MAX_MODS) throw new IOException("At most " + Tier3Archive.MAX_MODS + " Tier 3 mods can be active.");
                        id = Tier3Archive.validate(mod).id;
                        if (!(id + Tier3Archive.SUFFIX).equals(mod.getName())) throw new IOException("Tier 3 archive filename must match its ID.");
                    } else id = validateDex(mod).id;
                    readOnly(mod);
                    trusts.add(id);
                }
                checkMod(id);
                if (!ids.add(id)) throw new IOException("Duplicate mod ID: " + id);
            }
            trusts.sort(String::compareTo);
            InstanceStore.label(root, meta.name);
            return new Staged(stage, root, meta.id, meta.name, true, trusts);
        }
    }

    private static final class Meta {
        final String id, name;
        Meta(ZipFile zip, String version) throws IOException {
            ZipEntry entry = zip.getEntry("spdpack.json");
            if (entry == null || entry.isDirectory()) throw new IOException("Missing .spdpack manifest.");
            try (InputStream in = zip.getInputStream(entry)) {
                JSONObject manifest = new JSONObject(new String(read(in, 16384), StandardCharsets.UTF_8));
                if (!Integer.valueOf(1).equals(manifest.get("format")) || manifest.length() != 3 || !"android".equals(manifest.get("platform"))) {
                    throw new IOException("Expected an Android .spdpack (format 1).");
                }
                JSONObject instance = manifest.getJSONObject("instance");
                if (instance.length() != 4 || !version.equals(instance.get("version")) || !"modded".equals(instance.get("mode"))) {
                    throw new IOException("This Android pack must target the modded " + version + " kernel.");
                }
                Object identifier = instance.get("id"), title = instance.get("name");
                if (!(identifier instanceof String) || !(title instanceof String)) throw new IOException("Invalid instance metadata.");
                id = (String) identifier;
                name = (String) title;
                InstanceStore.checkId(id);
                InstanceStore.checkLabel(name);
            } catch (JSONException e) { throw new IOException("Invalid .spdpack manifest.", e); }
        }
    }

    static JSONObject metadata(File mod, boolean dex) {
        try {
            if (dex) {
                try (ZipFile zip = new ZipFile(mod)) {
                    ZipEntry entry = zip.getEntry(mod.getName().endsWith(Tier3Archive.SUFFIX)
                            ? Tier3Archive.MANIFEST : "spd.mod.json");
                    if (entry != null) try (InputStream in = zip.getInputStream(entry)) {
                        return new JSONObject(new String(read(in, 65536), StandardCharsets.UTF_8));
                    }
                }
            } else try (InputStream in = new FileInputStream(InstanceStore.child(mod, "spd.mod.json"))) {
                return new JSONObject(new String(read(in, 65536), StandardCharsets.UTF_8));
            }
        } catch (IOException | JSONException ignored) { /* Invalid entries remain removable. */ }
        return new JSONObject();
    }

    static String modId(File mod, boolean dex) throws IOException {
        if (dex && mod.getName().endsWith(Tier3Archive.SUFFIX)) return Tier3Archive.validate(mod).id;
        if (dex) return new ApiArchive(mod, "android").id;
        File manifest = InstanceStore.child(mod, "spd.mod.json");
        if (InstanceStore.regular(manifest)) {
            try (InputStream in = new FileInputStream(manifest)) {
                Object id = new JSONObject(new String(read(in, 65536), StandardCharsets.UTF_8)).get("id");
                if (id instanceof String && InstanceStore.validMod((String) id)) return (String) id;
            } catch (JSONException e) { throw new IOException("Invalid Lua manifest.", e); }
        }
        throw new IOException("Invalid Lua manifest.");
    }

    public static ApiArchive validateDex(File archive) throws IOException {
        if (archive.length() > MAX_DEX) throw new IOException("D8 archive exceeds 32 MiB.");
        try (ZipFile zip = new ZipFile(archive)) {
            List<ZipEntry> entries = index(zip, MAX_ENTRIES);
            boolean primary = false;
            long remaining = MAX_DEX;
            byte[] buffer = new byte[16384];
            for (ZipEntry entry : entries) {
                String path = path(entry);
                String lower = path.toLowerCase(Locale.ROOT);
                if (lower.equals("fabric.mod.json") || lower.equals("quilt.mod.json") || lower.equals("androidmanifest.xml")
                        || lower.equals(Tier3Archive.MANIFEST)
                        || lower.endsWith(".class") || lower.endsWith(".so") || lower.endsWith(".jar")) {
                    throw new IOException("Not a pure API D8 archive: " + path);
                }
                if (entry.isDirectory()) continue;
                boolean dex = path.matches("classes(?:[2-9]|[1-9][0-9]+)?\\.dex");
                if (lower.endsWith(".dex") && !dex) throw new IOException("Unexpected DEX entry: " + path);
                if (path.equals("classes.dex")) primary = true;
                try (InputStream in = zip.getInputStream(entry)) {
                    if (entry.getSize() < 0 || entry.getSize() > remaining) throw new IOException("Expanded D8 archive exceeds 32 MiB.");
                    DexIntegrity dexIntegrity = dex ? new DexIntegrity(in, entry) : null;
                    checkStream(in, null, entry, buffer, dexIntegrity);
                    remaining -= entry.getSize();
                }
            }
            if (!primary) throw new IOException("Expected a D8 archive with classes.dex.");
        }
        ApiArchive info = new ApiArchive(archive, "android");
        checkMod(info.id);
        return info;
    }

    private static void checkMod(String id) throws IOException {
        if (!InstanceStore.validMod(id)) throw new IOException("Invalid or reserved mod ID: " + id);
    }


    private static final class DexIntegrity {
        private final byte[] header = new byte[112];
        private final MessageDigest sha;
        private final Adler32 adler = new Adler32();

        DexIntegrity(InputStream in, ZipEntry entry) throws IOException {
            int offset = 0;
            while (offset < header.length) {
                int count = in.read(header, offset, header.length - offset);
                if (count == -1) throw new IOException("Truncated DEX header.");
                offset += count;
            }
            if (header[0] != 'd' || header[1] != 'e' || header[2] != 'x' || header[3] != '\n'
                    || header[4] != '0' || header[5] != '3' || header[6] < '5' || header[6] > '9' || header[7] != 0
                    || u32(header, 32) != entry.getSize() || u32(header, 36) != 112 || u32(header, 40) != 0x12345678L) {
                throw new IOException("Invalid D8 header: " + entry.getName());
            }
            try { sha = MessageDigest.getInstance("SHA-1"); }
            catch (NoSuchAlgorithmException e) { throw new IOException("Cannot verify D8 integrity.", e); }
            sha.update(header, 32, header.length - 32);
            adler.update(header, 12, header.length - 12);
        }

        void update(byte[] buffer, int count) {
            sha.update(buffer, 0, count);
            adler.update(buffer, 0, count);
        }

        void verify() throws IOException {
            byte[] digest = sha.digest();
            boolean matches = adler.getValue() == u32(header, 8);
            for (int i = 0; i < digest.length; i++) matches &= digest[i] == header[12 + i];
            if (!matches) throw new IOException("Invalid D8 checksum or signature.");
        }

        private static long u32(byte[] bytes, int offset) {
            return (bytes[offset] & 0xffL) | (bytes[offset + 1] & 0xffL) << 8
                    | (bytes[offset + 2] & 0xffL) << 16 | (bytes[offset + 3] & 0xffL) << 24;
        }
    }

    private static void readOnly(File archive) throws IOException {
        if (!archive.setReadOnly() || archive.canWrite()) throw new IOException("Cannot make the Java archive read-only.");
    }

    static List<ZipEntry> index(ZipFile zip, int max) throws IOException {
        List<ZipEntry> entries = new ArrayList<>();
        Set<String> actual = new HashSet<>();
        Map<String, String> parents = new HashMap<>();
        Set<String> files = new HashSet<>();
        Set<String> directories = new HashSet<>();
        for (Enumeration<? extends ZipEntry> all = zip.entries(); all.hasMoreElements();) {
            if (entries.size() >= max) throw new IOException("Too many ZIP entries.");
            ZipEntry entry = all.nextElement();
            String name = path(entry);
            if (name.length() > 1024 || !Names.isResourcePath(name) || name.split("/").length > 34) throw new IOException("Unsafe ZIP path.");
            String full = name.toLowerCase(Locale.ROOT);
            if (!actual.add(full)) throw new IOException("Duplicate ZIP entry: " + name);
            for (String prefix = name; ; ) {
                String key = prefix.toLowerCase(Locale.ROOT);
                String old = parents.put(key, prefix);
                if (old != null && !old.equals(prefix)) throw new IOException("Conflicting ZIP path casing: " + name);
                if (prefix.equals(name) && !entry.isDirectory()) files.add(key); else directories.add(key);
                if (files.contains(key) && directories.contains(key)) throw new IOException("Conflicting ZIP entries: " + name);
                int slash = prefix.lastIndexOf('/');
                if (slash < 0) break;
                prefix = prefix.substring(0, slash);
            }
            entries.add(entry);
        }
        return entries;
    }

    private static String path(ZipEntry entry) {
        String name = entry.getName();
        return entry.isDirectory() ? name.substring(0, name.length() - 1) : name;
    }

    private static void checkLuaResource(String path, boolean dir) throws IOException {
        if (path.length() > 1024 || path.split("/").length > (dir ? 32 : 33)) throw new IOException("Lua resource path exceeds its limits.");
        for (String part : path.split("/")) {
            if (part.startsWith(".")) throw new IOException("Hidden Lua resource: " + path);
        }
        String lower = path.toLowerCase(Locale.ROOT);
        if (!dir && (lower.endsWith(".class") || lower.endsWith(".dex") || lower.endsWith(".so"))) {
            throw new IOException("Executable entry in Lua package: " + path);
        }
    }

    private static void extractLua(ZipFile zip, List<ZipEntry> entries, File root) throws IOException {
        long remaining = MAX_LUA;
        byte[] buffer = new byte[16384];
        for (ZipEntry entry : entries) {
            checkLuaResource(path(entry), entry.isDirectory());
            remaining -= extractEntry(zip, entry, root, remaining, buffer);
        }
    }

    private static long extractEntry(ZipFile zip, ZipEntry entry, File root, long remaining, byte[] buffer) throws IOException {
        String[] pieces = path(entry).split("/");
        File dir = root;
        for (int i = 0; i < pieces.length - 1; i++) dir = InstanceStore.dir(dir, pieces[i]);
        if (entry.isDirectory()) {
            InstanceStore.dir(dir, pieces[pieces.length - 1]);
            return 0;
        }
        if (entry.getSize() < 0 || entry.getSize() > remaining) throw new IOException("Expanded ZIP exceeds its size limit.");
        File file = InstanceStore.child(dir, pieces[pieces.length - 1]);
        try (InputStream in = zip.getInputStream(entry); FileOutputStream out = new FileOutputStream(file)) {
            checkStream(in, out, entry, buffer, null);
        }
        return entry.getSize();
    }

    static void checkStream(InputStream in, OutputStream out, ZipEntry entry, byte[] buffer, DexIntegrity dex) throws IOException {
        long size = 0;
        CRC32 crc = new CRC32();
        if (dex != null) {
            size = dex.header.length;
            crc.update(dex.header);
        }
        if (size > entry.getSize()) throw new IOException("Invalid ZIP entry size.");
        int count;
        while ((count = in.read(buffer)) != -1) {
            size += count;
            if (size > entry.getSize()) throw new IOException("Invalid ZIP entry size.");
            crc.update(buffer, 0, count);
            if (dex != null) dex.update(buffer, count);
            if (out != null) out.write(buffer, 0, count);
        }
        if (size != entry.getSize() || crc.getValue() != entry.getCrc()) throw new IOException("Corrupt ZIP entry: " + entry.getName());
        if (dex != null) dex.verify();
    }

    static byte[] read(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        copy(in, out, max);
        return out.toByteArray();
    }

    static void copy(InputStream in, OutputStream out, long max) throws IOException {
        byte[] buffer = new byte[16384];
        int count;
        while ((count = in.read(buffer)) != -1) {
            if (count > max) throw new IOException("File exceeds its import size limit.");
            out.write(buffer, 0, count);
            max -= count;
        }
    }

}
