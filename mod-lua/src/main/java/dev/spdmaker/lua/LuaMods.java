package dev.spdmaker.lua;

import dev.spdmaker.api.ModContext;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ResourceSource;
import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;

/** Owns process-local revisions. Durable game objects refer only to a qualified ID and scalar state. */
public final class LuaMods {
    private static final int MAX_MODS = 16;
    private static final int MAX_NOTICES = 8;
    private static final ArrayDeque<String> notices = new ArrayDeque<>();
    private static volatile Map<String, Installed> installed = Collections.emptyMap();
    private static volatile RenderThread render;
    private static ScheduledExecutorService reloads;
    private static boolean loaded;
    private static boolean pc;
    private static volatile boolean development;
    private static volatile RoomShare roomShare;
    private static volatile long lastReloadMillis;

    private LuaMods() { }

    /** Called by the platform host before ModRuntime.freeze(). A broken pack cannot prevent startup. */
    public static synchronized void load(File mods, boolean desktop, boolean dev, Predicate<String> reserved) throws IOException {
        if (loaded) throw new IllegalStateException("Lua mods already initialized");
        pc = desktop;
        development = dev;
        Map<String, File> candidates = discover(mods, reserved);
        Map<String, Installed> next = new TreeMap<>();
        for (Map.Entry<String, File> item : candidates.entrySet()) {
            String id = item.getKey();
            try {
                if (next.size() == MAX_MODS) throw new IOException("At most " + MAX_MODS + " Lua mods can be active");
                Installed mod = read(id, item.getValue());
                ModRuntime.load(id, mod.active.program::register, mod.active.pack);
                next.put(id, mod);
            } catch (IOException | RuntimeException e) {
                report(id, e);
            }
        }
        installed = Collections.unmodifiableMap(next);
        loaded = true;
    }

    private static Map<String, File> discover(File mods, Predicate<String> reserved) throws IOException {
        File[] directories = mods.getCanonicalFile().listFiles();
        if (directories == null) throw new IOException("Cannot list Lua mods directory");
        Arrays.sort(directories);
        Map<String, File> candidates = new TreeMap<>();
        Set<String> duplicates = new HashSet<>();
        for (File folder : directories) {
            if (!folder.isDirectory() || folder.getName().startsWith(".")) continue;
            try {
                if (!folder.equals(folder.getCanonicalFile())) continue;
                LuaPack.Manifest manifest = LuaPack.installedManifest(folder, platform());
                if (manifest == null) continue;
                if (reserved.test(manifest.id)) throw new IOException("Reserved mod ID: " + manifest.id);
                if (candidates.put(manifest.id, folder) != null && duplicates.add(manifest.id)) {
                    throw new IOException("Duplicate Lua mod ID: " + manifest.id);
                }
            } catch (IOException | RuntimeException e) {
                report(folder.getName(), e);
            }
        }
        candidates.keySet().removeAll(duplicates);
        return candidates;
    }

    private static Installed read(String id, File folder) throws IOException {
        Map<String, LuaPack.Stamp> stamps = LuaPack.stamps(folder);
        Revision revision = prepare(LuaPack.directory(folder, platform()));
        if (!id.equals(revision.pack.manifest.id)) throw new IOException("Manifest changed while loading " + id);
        return new Installed(folder, stamps, revision);
    }

    /** Parse locally installed Lua off the render thread, then publish on a quiescent menu. */
    public static void rescan(File mods, Predicate<String> reserved) throws IOException {
        RenderThread renderer = render;
        if (pc || renderer == null) throw new IOException("Android Lua host is not ready");
        Map<String, Installed> old = installed;
        Map<String, File> candidates = discover(mods, reserved);
        if (candidates.size() > MAX_MODS) throw new IOException("At most " + MAX_MODS + " Lua mods can be active");
        Map<String, Installed> next = new TreeMap<>();
        List<ModContext> additions = new ArrayList<>();
        List<Revision> revisions = new ArrayList<>();
        for (Map.Entry<String, File> item : candidates.entrySet()) {
            String id = item.getKey();
            Installed previous = old.get(id);
            Installed current = previous;
            if (previous == null || !previous.folder.equals(item.getValue())) {
                current = read(id, item.getValue());
                Revision revision = current.active;
                additions.add(ModRuntime.prepareMod(id, revision.program::register, revision.pack));
                revisions.add(revision);
            }
            next.put(id, current);
        }
        if (old.equals(next)) return;
        FutureTask<Void> publication = new FutureTask<>(() -> {
            synchronized (LuaMods.class) {
                if (installed != old || roomShare != null || !renderer.idleMenu()) throw new IOException("Return to the title menu before changing Lua mods");
                for (Revision revision : revisions) revision.pack.validateImages(renderer);
                Map<String, ResourceSource> removals = new TreeMap<>();
                for (Map.Entry<String, Installed> entry : old.entrySet()) {
                    if (next.get(entry.getKey()) != entry.getValue()) removals.put(entry.getKey(), entry.getValue().active.pack);
                }
                ModRuntime.replaceMods(removals, additions);
                installed = Collections.unmodifiableMap(next);
                for (String id : removals.keySet()) old.get(id).active.program.retire();
                lastReloadMillis = System.currentTimeMillis();
                notice("Updated active Lua mods (" + next.size() + ')');
            }
            refreshAssets(renderer, true, true, "Lua mods");
            return null;
        });
        renderer.post(publication);
        try { publication.get(10, TimeUnit.SECONDS); }
        catch (InterruptedException e) {
            publication.cancel(false);
            Thread.currentThread().interrupt();
            throw new IOException("Lua change interrupted", e);
        } catch (TimeoutException e) {
            publication.cancel(false);
            throw new IOException("Open the game to apply the Lua change", e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            throw new IOException(cause.getMessage(), cause);
        }
    }

    public static void setDevelopment(boolean enabled) {
        if (pc) throw new IllegalStateException("Desktop development mode is set at launch");
        development = enabled;
    }

    /** Trampolines are absent outside PC dev launches, and can run before host initialization. */
    public static Object hook(String qualifiedId, Object original, Object[] arguments) {
        if (!development || !pc) return original;
        int split = qualifiedId.indexOf(':');
        if (split < 1) return original;
        Installed mod = installed.get(qualifiedId.substring(0, split));
        if (mod == null) return original;
        try {
            return mod.active.program.hook(qualifiedId.substring(split + 1), original, arguments);
        } catch (IOException e) {
            report(qualifiedId, e);
            return original;
        }
    }

    public static int damage(String kind, String qualifiedId, int base, Map<String, String> state) {
        if (qualifiedId == null || installed.isEmpty()) return base;
        int split = qualifiedId.indexOf(':');
        if (split < 1) return base;
        Installed mod = installed.get(qualifiedId.substring(0, split));
        if (mod == null) return base;
        try {
            return mod.active.program.damage(kind, qualifiedId.substring(split + 1), base, state);
        } catch (IOException e) {
            report(qualifiedId, e);
            return base;
        }
    }

    public interface RenderThread {
        void post(Runnable task);
        void validatePng(byte[] png) throws IOException;
        void assetsChanged(boolean texturesChanged, boolean audioChanged);
        default boolean idleMenu() { return false; }
    }

    /** Connect after libGDX exists. PC WatchService signals supplement metadata checks. */
    public static synchronized void connect(RenderThread renderer) {
        if (render != null || !loaded) return;
        reloads = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "spd-lua-reload");
            thread.setDaemon(true);
            return thread;
        });
        render = renderer;
        reloads.scheduleWithFixedDelay(() -> {
            if (!development) return;
            for (Installed mod : installed.values()) scan(mod, false);
        }, 0, pc ? 400 : 180, TimeUnit.MILLISECONDS);
    }

    /** Pin active Lua revisions while an authority advertises their exact archives. */
    public static RoomShare shareForRoom() throws IOException {
        RoomShare share = new RoomShare();
        synchronized (LuaMods.class) {
            if (roomShare != null) throw new IOException("Another room already pins the Lua runtime");
            roomShare = share;
        }
        try {
            List<LuaRoomPacks.Archive> packs = new ArrayList<>();
            Set<String> shared = new HashSet<>();
            int remaining = LuaRoomPacks.MAX_TRANSFER_BYTES;
            for (Installed mod : installed.values()) {
                Revision revision = mod.active;
                LuaPack pack = revision.pack;
                LuaPack.Manifest info = pack.manifest;
                if (!info.platform.equals("universal") || !info.hooks.isEmpty()) continue;
                if (packs.size() == LuaRoomPacks.MAX_PACKS) throw new IOException("Too many room Lua packs");
                revision.program.validateRoomItemBudget();
                byte[] archive = pack.roomArchive();
                if (archive.length > remaining) throw new IOException("Room Lua packs exceed 16 MiB");
                remaining -= archive.length;
                packs.add(new LuaRoomPacks.Archive(info.id, archive));
                shared.add(info.id);
            }
            LuaRoomPacks.Archive textures = LuaRoomPacks.weaponTextures(shared);
            if (textures != null) {
                if (textures.bytes.length > remaining) throw new IOException("Room packs exceed 16 MiB");
                packs.add(textures);
            }
            share.archives = Collections.unmodifiableList(packs);
            return share;
        } catch (IOException | RuntimeException e) {
            share.close();
            throw e;
        }
    }

    public static final class RoomShare implements AutoCloseable {
        private List<LuaRoomPacks.Archive> archives;
        private RoomShare() { }
        public List<LuaRoomPacks.Archive> archives() { return archives; }

        @Override public void close() {
            synchronized (LuaMods.class) {
                if (roomShare == this) {
                    roomShare = null;
                    reloadAll();
                }
            }
        }
    }

    public static File[] directories() {
        File[] directories = new File[installed.size()];
        int i = 0;
        for (Installed mod : installed.values()) directories[i++] = mod.folder;
        return directories;
    }

    /** Signal a WatchService edit, including same-size writes with unchanged filesystem timestamps. */
    public static void changed(File folder) {
        for (Installed mod : installed.values()) {
            if (mod.folder.equals(folder)) {
                request(mod);
                break;
            }
        }
    }

    public static void reloadAll() {
        if (roomShare != null) {
            notice("Warning: Lua reload is paused while hosting a room.");
            return;
        }
        if (installed.isEmpty()) notice("No Lua scripts to reload");
        for (Installed mod : installed.values()) request(mod);
    }

    private static synchronized void request(Installed mod) {
        if (reloads == null || mod.requested) return;
        mod.requested = true;
        reloads.schedule(() -> {
            synchronized (LuaMods.class) { mod.requested = false; }
            scan(mod, true);
        }, 80, TimeUnit.MILLISECONDS);
    }

    private static void scan(Installed mod, boolean forced) {
        if (mod.publishing || roomShare != null) return;
        Revision previous = mod.active;
        try {
            Map<String, LuaPack.Stamp> latest = LuaPack.stamps(mod.folder);
            if (!forced && mod.stamps.equals(latest)) return;
            mod.stamps = latest;
            LuaPack pack = LuaPack.directory(mod.folder, platform());
            if (previous.pack.sameFiles(pack)) {
                if (forced) notice("No script or resource changes: " + previous.pack.manifest.id);
                return;
            }
            queue(mod, previous, pack, false);
        } catch (IOException | RuntimeException e) {
            report(previous.pack.manifest.id, e);
        }
    }

    /** Takes ownership of the bytes, not the temp file. The ACK means the revision was published. */
    public static String acceptPush(File archive) throws IOException {
        if (pc || !development || render == null) throw new IOException("Android Lua development session is not ready");
        LuaPack incoming = LuaPack.archive(archive, "android");
        if (incoming.manifest == null) throw new IOException("Expected an Android-compatible Lua mod");
        String id = incoming.manifest.id;
        Installed mod = installed.get(id);
        if (mod == null) throw new IOException("Lua mod is not installed: " + id);
        try {
            queue(mod, mod.active, incoming, true);
            return id;
        } catch (IOException e) {
            report(id, e);
            throw e;
        }
    }

    private static void queue(Installed mod, Revision previous, LuaPack pack, boolean wait) throws IOException {
        if (roomShare != null) throw new IOException("Lua revisions are pinned while hosting a room");
        if (!previous.pack.manifest.same(pack.manifest)) throw new IOException("Manifest changed; restart required");
        Revision candidate = prepare(pack);
        if (!previous.program.sameRegistrations(candidate.program)) {
            throw new IOException("Content declarations changed; restart required");
        }
        LuaPack.AssetChanges assets = pack.assetChanges(previous.pack);
        ModContext context = ModRuntime.prepareMod(pack.manifest.id, candidate.program::register, pack);
        RenderThread renderer = render;
        if (renderer == null) throw new IOException("Lua render thread is not ready");
        Publication publication = new Publication(mod, previous, candidate, context, assets, renderer);
        synchronized (mod) {
            if (mod.publishing || mod.active != previous) throw new IOException("Another revision is already being published");
            mod.publishing = true;
        }
        try {
            renderer.post(publication);
        } catch (RuntimeException e) {
            mod.publishing = false;
            throw new IOException("Cannot schedule Lua revision", e);
        }
        if (wait) publication.await();
    }

    private static Revision prepare(LuaPack pack) throws IOException {
        LuaPack.Manifest manifest = pack.manifest;
        if (manifest == null) throw new IOException("Expected a compatible Lua manifest");
        ScriptRuntime.Program program = ScriptRuntime.compile(pack);
        if (!program.hookIds().equals(manifest.hooks.keySet())) {
            throw new IOException("lua_hooks must match the script's spd.hook declarations");
        }
        pack.validate(program.requiredResources());
        return new Revision(pack, program);
    }

    private static String platform() { return pc ? "pc" : "android"; }

    public static boolean development() { return development; }
    public static int activeCount() { return installed.size(); }
    public static long lastReloadMillis() { return lastReloadMillis; }
    public static synchronized void clearNotices() { notices.clear(); }

    /** Snapshot of loaded local Lua IDs and manifest versions for the desktop Mod center. */
    public static Map<String, String> versions() {
        Map<String, String> result = new TreeMap<>();
        for (Map.Entry<String, Installed> mod : installed.entrySet()) result.put(mod.getKey(), mod.getValue().active.pack.manifest.version);
        return result;
    }

    public static synchronized String[] notices() { return notices.toArray(new String[0]); }

    public static String status() { return installed.size() + " Lua mod(s) active"; }

    public static void report(String context, Exception e) {
        String message = e.getMessage();
        if (message == null) message = e.getClass().getSimpleName();
        // Keep terminal control bytes and huge compiler diagnostics out of both the UI and logs.
        message = message.substring(0, Math.min(300, message.length())).replaceAll("\\p{Cntrl}", " ");
        notice("Error: " + context + " — " + message);
    }

    private static synchronized void notice(String text) {
        if (notices.contains(text)) return;
        if (notices.size() == MAX_NOTICES) notices.removeFirst();
        notices.addLast(text);
        System.err.println("[SPD Lua] " + text);
    }

    private static void refreshAssets(RenderThread renderer, boolean textures, boolean audio, String context) {
        if (!textures && !audio) return;
        try { renderer.assetsChanged(textures, audio); }
        catch (RuntimeException e) { report(context + " assets", e); }
    }

    private static final class Installed {
        final File folder;
        Map<String, LuaPack.Stamp> stamps;
        volatile Revision active;
        volatile boolean publishing;
        boolean requested;
        int revision;

        Installed(File folder, Map<String, LuaPack.Stamp> stamps, Revision active) {
            this.folder = folder;
            this.stamps = stamps;
            this.active = active;
        }
    }

    private static final class Revision {
        final LuaPack pack;
        final ScriptRuntime.Program program;
        Revision(LuaPack pack, ScriptRuntime.Program program) {
            this.pack = pack;
            this.program = program;
        }
    }

    private static final class Publication implements Runnable {
        final Installed mod;
        final Revision previous;
        final Revision candidate;
        final ModContext context;
        final LuaPack.AssetChanges assets;
        final RenderThread renderer;
        boolean done;
        IOException failure;

        Publication(Installed mod, Revision previous, Revision candidate, ModContext context, LuaPack.AssetChanges assets, RenderThread renderer) {
            this.mod = mod;
            this.previous = previous;
            this.candidate = candidate;
            this.context = context;
            this.assets = assets;
            this.renderer = renderer;
        }

        @Override public synchronized void run() {
            if (done) return;
            String id = candidate.pack.manifest.id;
            try {
                for (byte[] png : assets.pngs) renderer.validatePng(png);
                synchronized (LuaMods.class) {
                    if (roomShare != null) throw new IOException("Lua revisions are pinned while hosting a room");
                    if (installed.get(id) != mod || mod.active != previous) throw new IOException("Lua mod was changed or disabled");
                    ModRuntime.replacePresentation(id, previous.pack, context);
                    previous.program.retire();
                    mod.active = candidate;
                }
                refreshAssets(renderer, !assets.pngs.isEmpty(), assets.audioChanged, id);
                lastReloadMillis = System.currentTimeMillis();
                notice("Reloaded " + id + " (revision " + (++mod.revision) + ')');
            } catch (IOException | RuntimeException e) {
                failure = new IOException("Cannot publish " + id + ": " + e.getMessage(), e);
                report(id, failure);
            } finally {
                finish();
            }
        }

        synchronized void await() throws IOException {
            try {
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                while (!done) {
                    long remaining = deadline - System.nanoTime();
                    if (remaining <= 0) {
                        finish();
                        throw new IOException("Render thread is paused; open the game before pushing");
                    }
                    TimeUnit.NANOSECONDS.timedWait(this, remaining);
                }
            } catch (InterruptedException e) {
                finish();
                Thread.currentThread().interrupt();
                throw new IOException("Lua push interrupted", e);
            }
            if (failure != null) throw failure;
        }

        private void finish() {
            mod.publishing = false;
            done = true;
            notifyAll();
        }
    }
}
