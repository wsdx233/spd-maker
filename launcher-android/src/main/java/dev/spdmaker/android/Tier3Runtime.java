package dev.spdmaker.android;

import android.content.Context;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;
import android.util.Log;
import dalvik.system.DexClassLoader;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.ResourceSource;
import dev.spdmaker.api.runtime.ModDependencies;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Private, per-instance selection and atomic publication of offline DEX. */
public final class Tier3Runtime {
    private static final String ASSETS = "spd-tier3/";
    private static final String COMPILER = "dev.spdmaker.android.compiler.Compiler";
    private static volatile Selection live;

    private Tier3Runtime() { }

    static final class Selection implements AutoCloseable {
        final String id, key;
        final Map<String, File> archives;
        final Map<String, Tier3Archive> metadata;
        final boolean multiplayerBlocked;
        final InstanceStore.Lease lease;
        final ClassLoader loader;
        Selection(String id, String key, Map<String, File> archives, Map<String, Tier3Archive> metadata,
                  boolean multiplayerBlocked, InstanceStore.Lease lease, ClassLoader loader) {
            this.id = id;
            this.key = key;
            this.archives = Collections.unmodifiableMap(archives);
            this.metadata = Collections.unmodifiableMap(metadata);
            this.multiplayerBlocked = multiplayerBlocked;
            this.lease = lease;
            this.loader = loader;
        }
        @Override public void close() throws IOException { lease.close(); }
    }

    private static final class Input {
        final File jar;
        final String digest;
        Input(File jar, String digest) { this.jar = jar; this.digest = digest; }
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
            if (!InstanceStore.regular(jar) || jar.length() > Tier3Archive.MAX_BYTES) {
                throw new IOException("Expected a local Tier 3 JAR up to 128 MiB: " + jar.getName());
            }
            if (active.size() >= Tier3Archive.MAX_MODS) throw new IOException("At most " + Tier3Archive.MAX_MODS + " Tier 3 mods can be active.");
            String id = jar.getName().substring(0, jar.getName().length() - Tier3Archive.SUFFIX.length());
            Input input = new Input(jar, Tier3Archive.approvedDigest(root, id, jar));
            if (active.put(id, input) != null) throw new IOException("Duplicate Tier 3 mod ID: " + id);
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
            return prepared(context, id, active, cache(context), bundledPin(context)).getName();
        }
    }

    private static File prepared(Context context, String id, Map<String, Input> active, File cache, String pin) throws IOException {
        File bundle = InstanceStore.dir(cache, pin);
        File artifacts = InstanceStore.dir(InstanceStore.dir(cache, "instances"), id);
        File recipe = recipe(artifacts, pin, active);
        Selection current = live;
        String liveRecipe = current != null && id.equals(current.id) ? current.key : null;
        if (!validDex(recipe, InstanceStore.child(recipe, "game.jar")) || !validPins(recipe, active)) {
            if (recipe.getName().equals(liveRecipe)) throw new IOException("The running Tier 3 snapshot changed; close the game before rebuilding.");
            InstanceStore.delete(recipe);
            rebuild(context, bundle, artifacts, recipe, active);
        }
        for (File old : InstanceStore.contents(artifacts)) {
            if (!old.equals(recipe) && !old.getName().equals(liveRecipe)) InstanceStore.delete(old);
        }
        return recipe;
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
            Map<String, File> archives = new TreeMap<>();
            Map<String, Tier3Archive> metadata = new TreeMap<>();
            boolean multiplayerBlocked = false;
            if (active.isEmpty()) {
                output = bundle(context, InstanceStore.dir(cache, pin), "baseline.zip");
            } else {
                // Rebuild on cold start if Android reclaimed the cache or a setting changed.
                File recipe = prepared(context, id, active, cache, pin);
                key = recipe.getName();
                output = InstanceStore.child(recipe, "game.jar");
                for (String mod : active.keySet()) {
                    File archive = InstanceStore.child(recipe, mod + Tier3Archive.SUFFIX);
                    archives.put(mod, archive);
                    Tier3Archive meta = Tier3Archive.readVerified(archive);
                    metadata.put(mod, meta);
                    multiplayerBlocked |= !Tier3Archive.safeForMultiplayer(meta);
                }
            }
            sealed(output);
            File optimized = InstanceStore.dir(cache, "art");
            ClassLoader game = new DexClassLoader(output.getPath(), optimized.getPath(), context.getApplicationInfo().nativeLibraryDir, parent);
            Selection selected = new Selection(id, key, archives, metadata, multiplayerBlocked, lease, game);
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

    public static Set<String> gameMods() { return live == null ? Collections.emptySet() : live.archives.keySet(); }

    public static boolean multiplayerBlocked() { return live != null && live.multiplayerBlocked; }

    /** The sealed, approved source archive for an already-woven mod, or null. */
    public static File archive(String id) { return live == null ? null : live.archives.get(id); }

    public static Tier3Archive archiveMetadata(String id) { return live == null ? null : live.metadata.get(id); }

    /** Mod-scoped resources do not depend on which archive wins classpath resource collisions. */
    public static ResourceSource resources(String id) {
        File archive = archive(id);
        if (archive == null) return null;
        return new ResourceSource() {
            @Override public InputStream open(String path) throws IOException {
                if (!resourcePath(path)) return null;
                ZipFile zip = new ZipFile(archive);
                try {
                    ZipEntry entry = zip.getEntry(path);
                    if (entry != null && !entry.isDirectory()) {
                        return new FilterInputStream(zip.getInputStream(entry)) {
                            @Override public void close() throws IOException {
                                try { super.close(); } finally { zip.close(); }
                            }
                        };
                    }
                } catch (IOException | RuntimeException e) {
                    try { zip.close(); } catch (IOException close) { e.addSuppressed(close); }
                    throw e;
                }
                zip.close();
                return null;
            }

            @Override public List<String> paths() {
                List<String> paths = new ArrayList<>();
                try (ZipFile zip = new ZipFile(archive)) {
                    zip.stream().filter(e -> !e.isDirectory() && resourcePath(e.getName()))
                            .forEach(e -> paths.add(e.getName()));
                } catch (IOException e) { throw new java.io.UncheckedIOException(e); }
                Collections.sort(paths);
                return paths;
            }
        };
    }

    private static boolean resourcePath(String path) {
        return Names.isResourcePath(path) && !path.startsWith(".") && !path.contains("/.") && !path.endsWith(".class");
    }

    private static boolean validPins(File recipe, Map<String, Input> active) {
        try {
            for (Map.Entry<String, Input> entry : active.entrySet()) {
                File pin = InstanceStore.child(recipe, entry.getKey() + Tier3Archive.SUFFIX);
                sealed(pin);
                if (!entry.getValue().digest.equals(Tier3Archive.digest(pin))) return false;
            }
            return true;
        } catch (IOException e) { return false; }
    }

    private static void rebuild(Context context, File bundle, File artifacts, File recipe, Map<String, Input> active) throws IOException {
        File staging = File.createTempFile("compile-", ".tmp", artifacts);
        if (!staging.delete() || !staging.mkdir()) throw new IOException("Cannot create the private Tier 3 staging directory.");
        try {
            Map<String, Tier3Archive> metadata = new TreeMap<>();
            for (Map.Entry<String, Input> entry : active.entrySet()) {
                String id = entry.getKey();
                Input input = entry.getValue();
                File pin = InstanceStore.child(staging, id + Tier3Archive.SUFFIX);
                publish(pin, out -> {
                    try (InputStream in = new FileInputStream(input.jar)) { Imports.copy(in, out, Tier3Archive.MAX_BYTES); }
                });
                if (!input.digest.equals(Tier3Archive.digest(pin))) throw new IOException("A trusted Tier 3 input changed during compilation.");
                Tier3Archive archive = Tier3Archive.validate(pin);
                if (!id.equals(archive.id)) throw new IOException("Tier 3 filename does not match the mod ID: " + id);
                metadata.put(id, archive);
            }
            List<String> order = compilationOrder(metadata);
            File[] jars = new File[order.size()];
            String[][] configs = new String[order.size()][];
            for (int i = 0; i < order.size(); i++) {
                String id = order.get(i);
                jars[i] = InstanceStore.child(staging, id + Tier3Archive.SUFFIX);
                configs[i] = metadata.get(id).configs;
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
            try (FileOutputStream receipt = new FileOutputStream(InstanceStore.child(staging, "digest"))) {
                receipt.write(Tier3Archive.digest(result).getBytes(StandardCharsets.US_ASCII));
                receipt.getFD().sync();
            }
            if (!validDex(staging, result)) throw new IOException("Generated Tier 3 DEX failed validation.");
            InstanceStore.rename(staging, recipe);
            Log.i("SPD-Tier3", "Compiled " + active.keySet() + " offline");
        } finally { InstanceStore.delete(staging); }
    }

    private static List<String> compilationOrder(Map<String, Tier3Archive> metadata) throws IOException {
        Map<String, ModDependencies.Entry> entries = new TreeMap<>();
        for (Tier3Archive archive : metadata.values()) {
            // AndroidHost resolves dependencies outside the woven classpath at startup.
            Map<String, String> dependencies = new TreeMap<>(archive.dependencies);
            dependencies.keySet().retainAll(metadata.keySet());
            entries.put(archive.id, new ModDependencies.Entry() {
                @Override public String version() { return archive.modVersion == null ? "*" : archive.modVersion; }
                @Override public Map<String, String> dependencies() { return dependencies; }
            });
        }
        ModDependencies.Order order = ModDependencies.order(entries, Collections.emptyMap());
        if (!order.errors.isEmpty()) throw order.errors.values().iterator().next();
        return order.ids;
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
