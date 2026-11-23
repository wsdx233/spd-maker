package dev.spdmaker.android;

import android.content.Context;
import android.system.ErrnoException;
import android.system.Os;
import dev.spdmaker.api.Names;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.net.InetAddress;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;
import org.json.JSONException;
import org.json.JSONObject;

public final class InstanceStore {
    private static final String CONFIG = "lua-push.properties";
    private final File files;

    public InstanceStore(Context context) throws IOException { files = context.getFilesDir().getCanonicalFile(); }

    public static void checkId(String id) {
        if (id == null || !id.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,63}")) {
            throw new IllegalArgumentException("Use 1–64 letters, digits, underscores or hyphens, starting with a letter or digit.");
        }
    }

    public static boolean reservedMod(String id) {
        return "spd".equals(id) || "spd_api".equals(id) || "spd_bridge".equals(id)
                || "spd_lua".equals(id) || "spd_android_launcher".equals(id) || "spd_multiplayer".equals(id);
    }

    static boolean validMod(String id) { return Names.isModId(id) && id.length() <= 64 && !reservedMod(id); }

    File instances() throws IOException { return dir(files, "instances"); }

    public File root(String id) throws IOException {
        checkId(id);
        return child(instances(), id);
    }

    public File ensure(String id) throws IOException {
        checkId(id);
        File root = dir(instances(), id);
        layout(root);
        return root;
    }

    static void layout(File root) throws IOException {
        dir(root, "saves");
        dir(root, "mods");
        dir(root, "config");
    }

    public void create(String id, String label) throws IOException {
        checkId(id);
        try (Lease ignored = edit()) {
            File parent = instances();
            checkNew(parent, id);
            File staged = staging();
            try {
                layout(staged);
                label(staged, label);
                rename(staged, child(parent, id));
            } finally { delete(staged); }
        }
    }

    static void checkNew(File parent, String name) throws IOException {
        for (File old : contents(parent)) {
            if (old.getName().equalsIgnoreCase(name)) throw new IOException("Already exists: " + name);
        }
    }

    File staging() throws IOException {
        File temp = File.createTempFile("stage-", ".tmp", dir(files, ".spd-import"));
        if (!temp.delete() || !temp.mkdir()) throw new IOException("Cannot create private import staging area.");
        return temp;
    }

    public void clearAbandonedImports() throws IOException {
        File imports = child(files, ".spd-import");
        if (!imports.isDirectory()) return;
        for (File staged : contents(imports)) {
            if (staged.getName().startsWith("stage-") && staged.getName().endsWith(".tmp")) delete(staged);
        }
    }

    static void label(File root, String label) throws IOException {
        checkLabel(label);
        try (FileOutputStream out = new FileOutputStream(child(dir(root, "config"), "instance.json"))) {
            out.write(new JSONObject().put("name", label).toString().getBytes(StandardCharsets.UTF_8));
        } catch (JSONException e) { throw new IOException(e); }
    }

    static void checkLabel(String label) throws IOException {
        if (label.trim().isEmpty() || label.length() > 100 || label.matches("(?s).*\\p{Cntrl}.*")) {
            throw new IOException("Enter an instance name of 1–100 characters without control characters.");
        }
    }

    public List<Instance> list() throws IOException {
        List<Instance> result = new ArrayList<>();
        boolean hasDefault = false;
        for (File root : contents(instances())) {
            String id = root.getName();
            try { checkId(id); } catch (IllegalArgumentException e) { continue; }
            if (!root.isDirectory() || !root.equals(root.getCanonicalFile())) continue;
            if ("default".equals(id)) hasDefault = true;
            String label = id;
            File config = new File(root, "config/instance.json");
            if (regular(config) && config.length() <= 4096) {
                try (FileInputStream in = new FileInputStream(config)) {
                    String stored = new JSONObject(new String(Imports.read(in, 4096), StandardCharsets.UTF_8)).getString("name");
                    checkLabel(stored);
                    label = stored;
                } catch (IOException | JSONException ignored) { /* Keep the ID visible if local metadata is damaged. */ }
            }
            result.add(new Instance(id, label, saves(root)));
        }
        if (!hasDefault) result.add(new Instance("default", "default", 0));
        result.sort(Comparator.comparing(row -> row.id));
        return result;
    }

    private static int saves(File root) throws IOException {
        File saves = child(root, "saves");
        if (!saves.isDirectory()) return 0;
        int count = 0;
        for (File slot : contents(saves)) {
            if (!slot.getName().matches("game[1-9][0-9]*") || !slot.isDirectory() || !slot.equals(slot.getCanonicalFile())) continue;
            File save = new File(slot, "game.dat");
            if (regular(save) && save.length() > 1) count++;
        }
        return count;
    }

    public List<Mod> mods(String id) throws IOException {
        File mods = child(root(id), "mods");
        File disabled = child(mods, ".disabled");
        List<Mod> entries = new ArrayList<>();
        scan(mods, true, entries);
        scan(disabled, false, entries);
        entries.sort(Comparator.comparing(entry -> entry.id));
        return entries;
    }

    private static void scan(File dir, boolean enabled, List<Mod> entries) throws IOException {
        if (!dir.isDirectory()) return;
        for (File item : contents(dir)) {
            String filename = item.getName();
            if (filename.startsWith(".") || !item.equals(item.getCanonicalFile())) continue;
            boolean dex = item.isFile() && filename.endsWith(".jar");
            boolean lua = item.isDirectory() && new File(item, "spd.mod.json").isFile();
            if (!dex && !lua) continue;
            String label = filename;
            try { label = Imports.modId(item, dex); } catch (IOException | RuntimeException ignored) { /* Keep invalid entries removable. */ }
            JSONObject meta = Imports.metadata(item, dex);
            entries.add(new Mod(filename, label, meta.optString("name", label),
                    meta.optString("version", ""), dex, enabled));
        }
    }

    private static void checkMixinCapacity(List<Mod> installed) throws IOException {
        int count = 0;
        for (Mod mod : installed) if (mod.enabled && mod.mixin && ++count >= Tier3Archive.MAX_MODS) {
            throw new IOException("At most four Tier 3 mods can be active.");
        }
    }

    public void change(String id, Mod mod, boolean remove) throws IOException {
        File discarded = null;
        try (Lease ignored = edit()) {
            File root = ensure(id);
            File mods = dir(root, "mods");
            File disabled = dir(mods, ".disabled");
            File source = child(mod.enabled ? mods : disabled, mod.filename);
            if (!source.exists()) throw new IOException("This mod is no longer installed.");
            if (remove) {
                discarded = staging();
                rename(source, child(discarded, "mod"));
                if (mod.mixin) Tier3Archive.forget(root, mod.id);
            } else {
                File target = mod.enabled ? disabled : mods;
                if (!mod.enabled) {
                    String candidate = Imports.modId(source, mod.dex);
                    List<Mod> installed = mods(id);
                    for (Mod other : installed) {
                        if (other.enabled && other.id.equals(candidate)) throw new IOException("Mod ID is already enabled: " + candidate);
                    }
                    if (!mod.dex) Imports.checkLuaCapacity(installed);
                    if (mod.mixin) {
                        Tier3Archive.requireSupported();
                        checkMixinCapacity(installed);
                        Tier3Archive.approvedDigest(root, Tier3Archive.validate(source), source);
                    }
                }
                checkNew(target, mod.filename);
                rename(source, child(target, mod.filename));
            }
        } finally { if (discarded != null) delete(discarded); }
    }

    public Properties push(String id) throws IOException {
        File file = child(child(root(id), "config"), CONFIG);
        if (!regular(file) || file.length() > 4096) return null;
        Properties props = new Properties();
        try (FileInputStream in = new FileInputStream(file)) { props.load(in); }
        catch (IllegalArgumentException invalid) { return null; }
        return props;
    }

    public static boolean development(Properties settings) {
        return settings != null && Boolean.parseBoolean(settings.getProperty("development", "true"));
    }

    public static boolean pushEnabled(Properties settings) {
        return development(settings) && Boolean.parseBoolean(settings.getProperty("push",
                Boolean.toString(!settings.getProperty("bind", "").isEmpty())));
    }

    public void setPush(String id, boolean development, boolean enabled, String bind, String portText, String key)
            throws IOException {
        Properties settings = push(id);
        if (settings == null) settings = new Properties();
        if (!bind.isEmpty()) validBind(bind);
        if (!portText.matches("[0-9]{1,5}") || Integer.parseInt(portText) < 1 || Integer.parseInt(portText) > 65535) {
            throw new IOException("Enter a port between 1 and 65535.");
        }
        if (key.isEmpty()) key = settings.getProperty("key", "");
        if ((enabled || !key.isEmpty()) && !key.matches("[0-9A-Fa-f]{64}")) {
            throw new IOException("Enter a 64-character hexadecimal key.");
        }
        settings.setProperty("development", Boolean.toString(development));
        settings.setProperty("push", Boolean.toString(enabled));
        settings.setProperty("bind", bind);
        settings.setProperty("port", portText);
        if (!key.isEmpty()) settings.setProperty("key", key);
        writePush(id, settings);
    }

    public void writePush(String id, Properties settings) throws IOException {
        try (Lease ignored = edit()) {
            File config = dir(ensure(id), "config");
            File file = child(config, CONFIG);
            if (settings == null) {
                if (file.exists() && !file.delete()) throw new IOException("Cannot restore Lua development settings.");
                return;
            }
            File temp = File.createTempFile(".push-", ".tmp", config);
            try {
                try (FileOutputStream out = new FileOutputStream(temp)) {
                    settings.store(out, "SPD Lua development (private)");
                    out.getFD().sync();
                }
                rename(temp, file);
            } finally { delete(temp); }
        }
    }

    private static void validBind(String bind) throws IOException {
        InetAddress address = null;
        if (bind.matches("(0|[1-9][0-9]{0,2})(\\.(0|[1-9][0-9]{0,2})){3}")) {
            String[] octets = bind.split("\\.");
            byte[] bytes = new byte[4];
            for (int i = 0; i < bytes.length; i++) {
                int value = Integer.parseInt(octets[i]);
                if (value > 255) throw new IOException("Invalid Lua push bind address.");
                bytes[i] = (byte) value;
            }
            address = InetAddress.getByAddress(bytes);
        } else if (bind.contains(":") && bind.matches("[0-9A-Fa-f:.]+")) {
            address = InetAddress.getByName(bind); // Numeric IPv6 only; never resolve a hostname.
        }
        if (address != null) {
            byte[] bytes = address.getAddress();
            int first = bytes[0] & 255, second = bytes[1] & 255;
            if (address.isLoopbackAddress() || (bytes.length == 4 && (first == 10 || (first == 172 && second >= 16 && second <= 31)
                    || (first == 192 && second == 168))) || (bytes.length == 16 && (first & 254) == 252)) return;
        }
        throw new IOException("Enter a numeric private or loopback IP address, not a wildcard or hostname.");
    }

    Lease game(String id) throws IOException {
        Lease lease = Lease.open(child(files, ".spd-session.lock"), true);
        if (lease == null) throw new IOException("Instance storage is busy.");
        try {
            lease.file.setLength(0);
            lease.file.write(id.getBytes(StandardCharsets.US_ASCII));
            return lease;
        } catch (IOException e) { lease.close(); throw e; }
    }

    Lease edit() throws IOException {
        // The game owns the cross-process lease; its single host worker serializes all edits.
        if (Lease.gameOwner) return null;
        Lease lease = Lease.open(child(files, ".spd-session.lock"), false);
        if (lease != null && lease.lock != null) return lease;
        if (lease != null) lease.close();
        throw new IOException("Instance storage is busy.");
    }

    boolean sessionIdle() throws IOException {
        try (Lease lease = Lease.open(child(files, ".spd-session.lock"), false)) {
            return lease != null && lease.lock != null;
        }
    }

    public static final class Lease implements AutoCloseable {
        private static boolean localOwner;
        private static volatile boolean gameOwner;
        final RandomAccessFile file;
        final FileLock lock;

        static synchronized Lease open(File path, boolean wait) throws IOException {
            // Closing another fd for the same inode may drop an existing POSIX lock.
            if (localOwner) return null;
            Lease lease = new Lease(path, wait);
            localOwner = true;
            gameOwner = wait;
            return lease;
        }

        private Lease(File path, boolean wait) throws IOException {
            file = new RandomAccessFile(path, "rw");
            try {
                lock = wait ? file.getChannel().lock() : file.getChannel().tryLock();
            } catch (IOException | OverlappingFileLockException e) {
                file.close();
                throw new IOException("Instance storage is busy.", e);
            }
        }

        @Override public void close() throws IOException {
            synchronized (Lease.class) {
                try { file.close(); }
                finally { gameOwner = false; localOwner = false; }
            }
        }
    }

    static void rename(File from, File to) throws IOException {
        try { Os.rename(from.getPath(), to.getPath()); }
        catch (ErrnoException e) { throw new IOException("Cannot commit changes to " + to.getName() + '.', e); }
    }

    static void delete(File file) throws IOException {
        if (!file.exists()) return;
        if (file.isDirectory() && file.equals(file.getCanonicalFile())) {
            for (File child : contents(file)) delete(child);
        }
        if (!file.delete()) throw new IOException("Cannot remove " + file.getName() + '.');
    }

    static File child(File dir, String name) throws IOException {
        if (name.isEmpty() || name.equals(".") || name.equals("..") || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) {
            throw new IOException("Invalid local path component.");
        }
        File file = new File(dir, name);
        if (!file.equals(file.getCanonicalFile())) throw new IOException("Unexpected linked path: " + name);
        return file;
    }

    static File dir(File parent, String name) throws IOException {
        File result = child(parent, name);
        if (!result.isDirectory() && !result.mkdir() && !result.isDirectory()) throw new IOException("Cannot create " + name + '.');
        return result;
    }

    static boolean regular(File file) throws IOException { return file.isFile() && file.equals(file.getCanonicalFile()); }

    static File[] contents(File dir) throws IOException {
        File[] files = dir.listFiles();
        if (files == null) throw new IOException("Cannot read " + dir.getName() + '.');
        return files;
    }

    public static final class Instance {
        public final String id, name;
        public final int saveCount;
        Instance(String id, String name, int saveCount) { this.id = id; this.name = name; this.saveCount = saveCount; }
    }

    public static final class Mod {
        public final String filename, id, name, version;
        public final boolean dex, enabled, mixin;
        Mod(String filename, String id, String name, String version, boolean dex, boolean enabled) {
            this.filename = filename; this.id = id; this.dex = dex; this.enabled = enabled;
            this.name = name; this.version = version;
            this.mixin = dex && filename.endsWith(Tier3Archive.SUFFIX);
        }
    }
}
