package dev.spdmaker.android;

import android.content.Context;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;
import android.util.Log;
import dalvik.system.DexClassLoader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipFile;

/** Private, per-instance selection and atomic publication of offline DEX. */
public final class Tier3Runtime {
    private static final String ASSETS = "spd-tier3/";
    private static final String COMPILER = "dev.spdmaker.android.compiler.Compiler";
    private static Selection live;

    private Tier3Runtime() { }

    static final class Selection implements AutoCloseable {
        final String id, key;
        final Set<String> mods;
        final InstanceStore.Lease lease;
        final ClassLoader loader;
        Selection(String id, String key, Set<String> mods, InstanceStore.Lease lease, ClassLoader loader) {
            this.id = id;
            this.key = key;
            this.mods = mods;
            this.lease = lease;
            this.loader = loader;
        }
        @Override public void close() throws IOException { lease.close(); }
    }

    private static final class Input {
        final File jar;
        final String[] configs;
        final String digest;
        Input(File jar, String[] configs, String digest) { this.jar = jar; this.configs = configs; this.digest = digest; }
    }

    static boolean hasActive(File root) throws IOException {
        File mods = InstanceStore.child(root, "mods");
        if (!mods.isDirectory()) return false;
        for (File file : InstanceStore.contents(mods)) if (candidate(file)) return true;
        return false;
    }

    private static boolean candidate(File file) {
        return !file.isDirectory() && !file.getName().startsWith(".") && file.getName().endsWith(Tier3Archive.SUFFIX);
    }

    private static Map<String, Input> active(File root) throws IOException {
        Map<String, Input> active = new TreeMap<>();
        File mods = InstanceStore.dir(root, "mods");
        for (File jar : InstanceStore.contents(mods)) {
            if (!candidate(jar)) continue;
            sealed(jar);
            Tier3Archive archive = Tier3Archive.validate(jar);
            if (!(archive.id + Tier3Archive.SUFFIX).equals(jar.getName())) throw new IOException("Tier 3 filename does not match the mod ID.");
            if (active.size() >= Tier3Archive.MAX_MODS) throw new IOException("At most four Tier 3 mods can be active.");
            Input input = new Input(jar, archive.configs, Tier3Archive.approvedDigest(root, archive, jar));
            if (active.put(archive.id, input) != null) throw new IOException("Duplicate Tier 3 mod ID: " + archive.id);
        }
        return active;
    }

    /** Launcher worker only; the edit lease protects the installed set for the entire compile. */
    public static String prepare(Context context, InstanceStore store, String id) throws IOException {
        File root = store.root(id);
        if (!hasActive(root)) return null;
        Tier3Archive.requireSupported();
        try (InstanceStore.Lease ignored = store.edit()) {
            Map<String, Input> active = active(root);
            if (active.isEmpty()) return null;
            File cache = cache(context);
            String pin = bundledPin(context);
            File bundle = InstanceStore.dir(cache, pin);
            File artifacts = InstanceStore.dir(InstanceStore.dir(cache, "instances"), id);
            File recipe = recipe(artifacts, pin, active);
            File dex = InstanceStore.child(recipe, "game.jar");
            if (!validDex(recipe, dex)) {
                InstanceStore.delete(recipe);
                rebuild(context, bundle, artifacts, recipe, active);
            }
            for (File old : InstanceStore.contents(artifacts)) if (!old.equals(recipe)) InstanceStore.delete(old);
            return recipe.getName();
        }
    }

    /** Factory only; revalidate under the game lease before defining any game class. */
    static Selection select(Context context, ClassLoader parent) throws IOException {
        if (live != null) return live;
        InstanceStore store = new InstanceStore(context);
        String id = GameLaunch.selected(context, store);
        InstanceStore.Lease lease = store.game(id);
        boolean ready = false;
        try {
            File root = store.ensure(id);
            Map<String, Input> active = active(root);
            File cache = cache(context);
            String pin = bundledPin(context);
            File output;
            String key = null;
            if (active.isEmpty()) {
                output = bundle(context, InstanceStore.dir(cache, pin), "baseline.zip");
            } else {
                // Rebuild on cold start if Android reclaimed the cache or a setting changed.
                key = prepare(context, store, id);
                File artifacts = InstanceStore.child(InstanceStore.child(cache, "instances"), id);
                output = InstanceStore.child(InstanceStore.child(artifacts, key), "game.jar");
            }
            sealed(output);
            File optimized = InstanceStore.dir(cache, "art");
            ClassLoader game = new DexClassLoader(output.getPath(), optimized.getPath(), context.getApplicationInfo().nativeLibraryDir, parent);
            Selection selected = new Selection(id, key, Collections.unmodifiableSet(active.keySet()), lease, game);
            ready = true;
            return selected;
        } finally { if (!ready) lease.close(); }
    }

    static void commit(Selection selection) { live = selection; }
    static void abandoned(Selection selection) throws IOException { if (live != selection) selection.close(); }

    public static InstanceStore.Lease claim(Context context, String id) throws IOException {
        if (live == null) {
            InstanceStore store = new InstanceStore(context);
            InstanceStore.Lease lease = store.game(id);
            try {
                if (hasActive(store.root(id))) throw new IOException("The active Tier 3 mods require a prepared launch.");
                return lease;
            } catch (IOException | RuntimeException e) {
                try { lease.close(); } catch (IOException close) { e.addSuppressed(close); }
                throw e;
            }
        }
        if (!id.equals(live.id)) throw new IOException("Unexpected instance in game process.");
        return live.lease;
    }

    public static Set<String> gameMods() { return live == null ? Collections.emptySet() : live.mods; }

    private static void rebuild(Context context, File bundle, File artifacts, File recipe, Map<String, Input> active) throws IOException {
        File staging = File.createTempFile("compile-", ".tmp", artifacts);
        if (!staging.delete() || !staging.mkdir()) throw new IOException("Cannot create the private Tier 3 staging directory.");
        try {
            File[] jars = new File[active.size()];
            String[][] configs = new String[active.size()][];
            int index = 0;
            for (Input input : active.values()) {
                File pin = InstanceStore.child(staging, "input-" + index + ".jar");
                publish(pin, out -> {
                    try (InputStream in = new FileInputStream(input.jar)) { Imports.copy(in, out, Tier3Archive.MAX_BYTES); }
                });
                if (!input.digest.equals(Tier3Archive.digest(pin))) throw new IOException("A trusted Tier 3 input changed during compilation.");
                jars[index] = pin;
                configs[index++] = input.configs;
            }
            File compiler = bundle(context, bundle, "compiler.jar");
            File game = bundle(context, bundle, "game.jar");
            File parents = bundle(context, bundle, "parent.jar");
            File android = bundle(context, bundle, "android.jar");
            File desugar = bundle(context, bundle, "desugar.json");
            File opt = InstanceStore.dir(bundle, "art");
            ClassLoader tools = new DexClassLoader(compiler.getPath(), opt.getPath(), null, context.getClassLoader());
            File result = InstanceStore.child(staging, "game.jar");
            publish(result, out -> invoke(tools, game, parents, android, desugar, jars, configs, out));
            for (File jar : jars) InstanceStore.delete(jar);
            try (FileOutputStream receipt = new FileOutputStream(InstanceStore.child(staging, "digest"))) {
                receipt.write(Tier3Archive.digest(result).getBytes(StandardCharsets.US_ASCII));
                receipt.getFD().sync();
            }
            if (!validDex(staging, result)) throw new IOException("Generated Tier 3 DEX failed validation.");
            InstanceStore.rename(staging, recipe);
            Log.i("SPD-Tier3", "Compiled " + active.keySet() + " offline");
        } finally { InstanceStore.delete(staging); }
    }

    private static void invoke(ClassLoader tools, File game, File parent, File android, File desugar,
                               File[] jars, String[][] configs, OutputStream out) throws IOException {
        try {
            Class<?> compiler = Class.forName(COMPILER, true, tools);
            if (compiler.getClassLoader() != tools) throw new IOException("Compiler was not defined by the isolated tool loader.");
            // Compiler can close its ZIP stream without taking the publishing file descriptor.
            OutputStream sink = new FilterOutputStream(out) {
                @Override public void write(byte[] b, int off, int len) throws IOException { out.write(b, off, len); }
                @Override public void close() throws IOException { flush(); }
            };
            compiler.getMethod("compile", File.class, File.class, File.class, File.class, File[].class, String[][].class, OutputStream.class)
                    .invoke(null, game, parent, android, desugar, jars, configs, sink);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            Log.e("SPD-Tier3", "Offline compilation failed", cause);
            String detail = cause == null ? null : cause.getMessage();
            throw new IOException("Tier 3 compilation failed" + (detail == null ? "." : ": " + detail), cause);
        } catch (ReflectiveOperationException | LinkageError e) {
            Log.e("SPD-Tier3", "Cannot load bundled compiler", e);
            throw new IOException("Cannot load the bundled Tier 3 compiler.", e);
        }
    }

    private static boolean validDex(File directory, File dex) throws IOException {
        File receipt = InstanceStore.child(directory, "digest");
        if (!InstanceStore.regular(receipt) || !InstanceStore.regular(dex)) return false;
        try {
            sealed(dex);
            try (InputStream in = new FileInputStream(receipt)) {
                String expected = new String(Imports.read(in, 64), StandardCharsets.US_ASCII);
                if (!expected.equals(Tier3Archive.digest(dex))) return false;
            }
            try (ZipFile zip = new ZipFile(dex)) { return zip.getEntry("classes.dex") != null; }
        } catch (IOException e) { return false; }
    }

    private static File recipe(File artifacts, String pin, Map<String, Input> active) throws IOException {
        java.security.MessageDigest sha = Tier3Archive.sha256();
        sha.update(pin.getBytes(StandardCharsets.US_ASCII));
        for (Map.Entry<String, Input> entry : active.entrySet()) {
            sha.update(("\n" + entry.getKey() + ":" + entry.getValue().digest).getBytes(StandardCharsets.US_ASCII));
        }
        return InstanceStore.child(artifacts, android.util.Base64.encodeToString(sha.digest(),
                android.util.Base64.URL_SAFE | android.util.Base64.NO_PADDING | android.util.Base64.NO_WRAP));
    }

    private static File cache(Context context) throws IOException {
        return InstanceStore.dir(context.getCodeCacheDir().getCanonicalFile(), "spd-tier3");
    }

    private static String bundledPin(Context context) throws IOException {
        try (InputStream in = context.getAssets().open(ASSETS + "pin.txt")) {
            String pin = new String(Imports.read(in, 64), StandardCharsets.US_ASCII);
            if (!pin.matches("[0-9a-f]{64}")) throw new IOException("Invalid bundled Tier 3 pin.");
            return pin;
        }
    }

    private static File bundle(Context context, File cache, String name) throws IOException {
        String expected = null;
        try (InputStream in = context.getAssets().open(ASSETS + "checksums.txt")) {
            String index = new String(Imports.read(in, 1024), StandardCharsets.US_ASCII);
            for (String line : index.split("\n")) {
                if (line.startsWith(name + ':')) expected = line.substring(name.length() + 1);
            }
        }
        if (expected == null || !expected.matches("[0-9a-f]{64}")) throw new IOException("Invalid bundled checksum: " + name);
        File target = InstanceStore.child(cache, name);
        if (target.exists()) {
            sealed(target);
            if (expected.equals(Tier3Archive.digest(target))) return target;
            InstanceStore.delete(target);
        }
        publish(target, out -> {
            try (InputStream in = context.getAssets().open(ASSETS + name)) { Imports.copy(in, out, 96L * 1024 * 1024); }
        });
        if (!expected.equals(Tier3Archive.digest(target))) {
            InstanceStore.delete(target);
            throw new IOException("Incorrect bundled checksum: " + name);
        }
        return target;
    }

    private static void sealed(File file) throws IOException {
        try {
            StructStat info = Os.lstat(file.getPath());
            if (!InstanceStore.regular(file) || !OsConstants.S_ISREG(info.st_mode) || (info.st_mode & 0222) != 0 || file.canWrite()) {
                throw new IOException("Refusing writable or linked Tier 3 code: " + file.getName());
            }
        } catch (ErrnoException e) { throw new IOException("Cannot inspect Tier 3 code: " + file.getName(), e); }
    }

    private interface Writer { void write(OutputStream out) throws IOException; }

    private static void publish(File target, Writer writer) throws IOException {
        File temp = File.createTempFile("sealed-", ".tmp", target.getParentFile());
        try {
            try (FileOutputStream out = new FileOutputStream(temp)) {
                if (!temp.setReadOnly()) throw new IOException("Cannot make Tier 3 output read-only.");
                sealed(temp);
                writer.write(out);
                out.getFD().sync();
            }
            InstanceStore.rename(temp, target);
            sealed(target);
        } finally { InstanceStore.delete(temp); }
    }
}
