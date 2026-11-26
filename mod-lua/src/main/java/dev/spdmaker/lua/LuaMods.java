package dev.spdmaker.lua;

import dev.spdmaker.api.ModContext;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ResourceSource;
import dev.spdmaker.api.SpdMod;
import dev.spdmaker.api.runtime.ModDependencies;
import dev.spdmaker.api.runtime.ModDiagnostics;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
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
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** Owns process-local revisions. Durable game objects refer only to a qualified ID and scalar state. */
public final class LuaMods {
    private static final int MAX_REQUIRED_MODS = 64; // Matches the bounded wire map.
    private static volatile Map<String, Installed> installed = Collections.emptyMap();
    private static volatile RenderThread render;
    private static ScheduledExecutorService reloads;
    private static boolean loaded;
    private static boolean pc;
    private static volatile boolean development;
    private static volatile boolean reflection = true;
    private static volatile ClassLoader gameLoader = LuaMods.class.getClassLoader();
    private static ScriptRuntime.Program debugProgram;
    private static volatile RoomShare roomShare;
    private static volatile int clientRooms;
    private static volatile int matchedClients;
    private static volatile BooleanSupplier roomAuthority = () -> false;
    private static volatile BooleanSupplier roomMirror = () -> false;
    private static volatile BooleanSupplier roomRender = () -> false;
    private static volatile long lastReloadMillis;
    private static Map<String, String> nativeVersions = Collections.emptyMap();
    private static Map<String, ModDependencies.Entry> nativeEntries = Collections.emptyMap();
    private static volatile boolean rescanPending;
    private static File modsDirectory;
    private static Predicate<String> reservedId;

    private LuaMods() { }

    /** Platform-owned Java component. Its path is the identity of the entire package. */
    public static final class JavaPart implements ModDependencies.Entry {
        final String id, version;
        final File file;
        final File payload;
        final Map<String, String> depends;
        final ResourceSource source;
        final SpdMod register;

        public JavaPart(String id, String version, File file, File payload, Map<String, String> depends,
                        ResourceSource source, SpdMod register) throws IOException {
            this.id = id;
            this.version = version;
            this.file = file.getCanonicalFile();
            this.payload = payload;
            this.depends = depends;
            this.source = source;
            this.register = register;
        }

        @Override public String version() { return version; }
        @Override public Map<String, String> dependencies() { return depends; }
    }

    private static final class Candidate implements ModDependencies.Entry {
        final JavaPart java;
        final File path;
        final LuaPack.Manifest manifest;
        final boolean pinned;

        Candidate(JavaPart java, File path, LuaPack.Manifest manifest, boolean pinned) {
            this.java = java;
            this.path = path;
            this.manifest = manifest;
            this.pinned = pinned || java != null;
        }

        @Override public String version() { return java == null ? manifest.version : java.version; }
        @Override public Map<String, String> dependencies() { return java == null ? manifest.dependencies : java.depends; }
    }

    /** Called before ModRuntime.freeze(); each ID is registered once, after its dependencies. */
    public static synchronized Map<String, String> load(File mods, boolean desktop, boolean dev,
            Predicate<String> reserved, Map<String, String> provided, Collection<JavaPart> javaParts,
            Map<String, File> nativePackages) throws IOException {
        if (loaded) throw new IllegalStateException("Lua mods already initialized");
        pc = desktop;
        development = dev;
        modsDirectory = mods.getCanonicalFile();
        reservedId = reserved;
        Map<String, JavaPart> java = new TreeMap<>();
        for (JavaPart part : javaParts) {
            if (java.put(part.id, part) != null) throw new IOException("Duplicate Java mod ID: " + part.id);
        }
        Map<String, Candidate> candidates = discover(mods, reserved, java, nativePackages);
        java.forEach((id, part) -> candidates.putIfAbsent(id, new Candidate(part, part.file, null, true)));
        Map<String, String> active = new TreeMap<>(provided);
        Map<String, String> nativeLoaded = new TreeMap<>(provided);
        Map<String, ModDependencies.Entry> nativeRequirements = new TreeMap<>();
        Map<String, Installed> next = new TreeMap<>();
        ModDependencies.Order order = ModDependencies.order(candidates, provided);
        order.errors.forEach(LuaMods::report);
        for (String id : order.ids) {
            Candidate entry = candidates.get(id);
            try {
                ModDependencies.check(id, entry.dependencies(), active);
                Installed mod = entry.manifest == null ? null : read(id, entry);
                ModRuntime.load(id, context -> {
                    if (entry.java != null) entry.java.register.register(context);
                    if (mod != null) mod.active.program.register(context);
                }, mod == null ? entry.java.source : mod.active.pack);
                if (mod != null) mod.active.program.publish();
                active.put(id, entry.version());
                if (entry.pinned) {
                    nativeLoaded.put(id, entry.version());
                    nativeRequirements.put(id, entry);
                }
                if (mod != null) next.put(id, mod);
            } catch (IOException | RuntimeException | LinkageError e) { report(id, e); }
        }
        nativeVersions = Collections.unmodifiableMap(nativeLoaded);
        nativeEntries = Collections.unmodifiableMap(nativeRequirements);
        installed = Collections.unmodifiableMap(next);
        loaded = true;
        return Collections.unmodifiableMap(active);
    }

    private static Map<String, Candidate> discover(File mods, Predicate<String> reserved, Map<String, JavaPart> java,
                                                   Map<String, File> nativePackages) throws IOException {
        File[] files = mods.getCanonicalFile().listFiles();
        if (files == null) throw new IOException("Cannot list Lua mods directory");
        Arrays.sort(files);
        Map<String, Candidate> candidates = new TreeMap<>();
        Set<String> duplicates = new HashSet<>();
        Map<File, JavaPart> byPath = new java.util.HashMap<>();
        for (JavaPart part : java.values()) byPath.put(part.file, part);
        for (File path : files) {
            String name = path.getName();
            if (name.startsWith(".") || (!path.isDirectory() && !name.endsWith(".jar") && !name.endsWith(".zip"))) continue;
            try {
                File canonical = path.getCanonicalFile();
                if (!pc && !path.equals(canonical)) continue;
                JavaPart part = byPath.get(canonical);
                LuaPack.Manifest manifest = LuaPack.installedManifest(part == null ? path : part.payload, platform());
                if (manifest == null) continue;
                if (part != null && !part.id.equals(manifest.id)) throw new IOException("Package IDs do not match");
                boolean sameArchive = part != null;
                File nativePackage = nativePackages.get(manifest.id);
                boolean nativeCarrier = nativePackage != null && nativePackage.getCanonicalFile().equals(canonical);
                if (!sameArchive && !nativeCarrier && (java.containsKey(manifest.id) || reserved.test(manifest.id))) {
                    continue;
                }
                if (part != null && !part.version.equals(manifest.version)) throw new IOException("Package versions do not match");
                if (candidates.put(manifest.id, new Candidate(part, path, manifest, nativeCarrier)) != null) {
                    duplicates.add(manifest.id);
                    throw new IOException("Duplicate Lua mod ID: " + manifest.id);
                }
            } catch (IOException | RuntimeException e) { report(name, e); }
        }
        candidates.keySet().removeAll(duplicates);
        return candidates;
    }

    private static Installed read(String id, Candidate entry) throws IOException {
        File source = entry.java == null ? entry.path : entry.java.payload;
        Map<String, LuaPack.Stamp> stamps = LuaPack.stamps(source, platform());
        Revision revision = prepare(LuaPack.installed(source, platform()));
        if (!entry.manifest.same(revision.pack.manifest)) throw new IOException("Manifest changed while loading " + id);
        return new Installed(entry.path, stamps, revision, entry.pinned);
    }

    /** Parse local Lua changes off-thread; install new registrations only on a quiescent menu. */
    public static boolean rescan(File mods, Predicate<String> reserved) throws IOException {
        return reconcile(mods, reserved, null, false);
    }

    public static boolean reload(String id) throws IOException {
        return reconcile(modsDirectory, reservedId, id, true);
    }

    private static boolean reconcile(File mods, Predicate<String> reserved, String only, boolean forced) throws IOException {
        RenderThread renderer = render;
        if (renderer == null) throw new IOException("Lua render thread is not ready");
        synchronized (LuaMods.class) {
            if (inRoom()) {
                rescanPending = true;
                notice("Lua changes queued until multiplayer ends.");
                return false;
            }
        }
        Map<String, Installed> old = installed;
        Map<String, Revision> expected = new TreeMap<>();
        old.forEach((id, entry) -> expected.put(id, entry.active));
        Map<String, Candidate> candidates = discover(mods, id -> reserved.test(id) || nativeVersions.containsKey(id),
                Collections.emptyMap(), Collections.emptyMap());
        if (only != null && !candidates.containsKey(only) && !old.containsKey(only)) throw new IOException("Unknown Lua mod: " + only);
        if (only != null && old.containsKey(only) && old.get(only).pinned) throw new IOException("Mixed packages require a restart: " + only);
        if (only != null) {
            for (Map.Entry<String, Installed> active : old.entrySet()) {
                if (!active.getValue().pinned && !active.getKey().equals(only)) {
                    Installed entry = active.getValue();
                    candidates.put(active.getKey(), new Candidate(null, entry.folder, entry.active.pack.manifest, false));
                }
            }
            candidates.keySet().removeIf(id -> !id.equals(only) && !old.containsKey(id));
        }
        ModDependencies.Order order = ModDependencies.order(candidates, nativeVersions);
        if (!order.errors.isEmpty()) throw order.errors.values().iterator().next();
        Map<String, String> versions = new TreeMap<>(nativeVersions);
        candidates.forEach((id, entry) -> versions.put(id, entry.version()));
        for (Map.Entry<String, ModDependencies.Entry> entry : nativeEntries.entrySet()) {
            ModDependencies.check(entry.getKey(), entry.getValue().dependencies(), versions);
        }
        Map<String, Installed> next = new TreeMap<>();
        List<ModContext> additions = new ArrayList<>();
        List<Revision> revisions = new ArrayList<>();
        String changedId = null;
        old.forEach((id, entry) -> { if (entry.pinned) next.put(id, entry); });
        for (String id : order.ids) {
            Candidate entry = candidates.get(id);
            Installed previous = old.get(id);
            if (only != null && !only.equals(id)) { next.put(id, previous); continue; }
            Installed current = previous;
            Map<String, LuaPack.Stamp> stamps = LuaPack.stamps(entry.path, platform());
            if ((forced && (only == null || only.equals(id))) || previous == null || !previous.folder.equals(entry.path) || !previous.stamps.equals(stamps)) {
                current = read(id, entry);
                if (!current.active.pack.manifest.hooks.isEmpty()
                        && (previous == null || !previous.active.pack.manifest.hooks.equals(current.active.pack.manifest.hooks))) {
                    throw new IOException("Lua return hook changes require restart: " + id);
                }
                Revision revision = current.active;
                additions.add(ModRuntime.prepareMod(id, revision.program::register, revision.pack));
                revisions.add(revision);
                changedId = id;
            }
            next.put(id, current);
        }
        if (old.equals(next)) return true;
        final String updated = changedId;
        LuaPack.AssetChanges live = additions.size() == 1 && old.size() == next.size() && expected.containsKey(updated)
                ? liveAssets(expected.get(updated), revisions.get(0)) : null;
        FutureTask<Boolean> publication = new FutureTask<>(() -> {
            synchronized (LuaMods.class) {
                if (installed != old) throw new IOException("Lua mod list changed; retry the update");
                if (inRoom() || live == null && !renderer.idleMenu()) {
                    rescanPending = true;
                    notice("Lua changes queued; return to the title menu to apply them.");
                    return false;
                }
                for (Map.Entry<String, Installed> active : old.entrySet()) {
                    if (active.getValue().active != expected.get(active.getKey())) {
                        throw new IOException("Lua revision changed; retry the update");
                    }
                }
                if (live == null) {
                    for (Revision revision : revisions) revision.pack.validateImages(renderer);
                } else for (byte[] png : live.pngs) renderer.validatePng(png);
                Map<String, ResourceSource> removals = new TreeMap<>();
                for (Map.Entry<String, Installed> entry : old.entrySet()) {
                    if (next.get(entry.getKey()) != entry.getValue()) removals.put(entry.getKey(), entry.getValue().active.pack);
                }
                if (live == null) ModRuntime.replaceMods(removals, additions);
                else ModRuntime.replacePresentation(updated, expected.get(updated).pack, additions.get(0));
                installed = Collections.unmodifiableMap(next);
                for (String id : removals.keySet()) old.get(id).active.program.retire();
                for (Revision revision : revisions) revision.program.publish();
                if (only == null) rescanPending = false;
                lastReloadMillis = System.currentTimeMillis();
                notice("Updated active Lua mods (" + next.size() + ')');
            }
            if (live == null) {
                try { renderer.registryChanged(); }
                catch (RuntimeException error) { report("Refresh Lua resources", error); }
            } else refreshAssets(renderer, !live.pngs.isEmpty(), live.audioChanged, updated);
            return true;
        });
        renderer.post(publication);
        try { return publication.get(10, TimeUnit.SECONDS); }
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

    public static void setDevelopment(boolean enabled) { development = enabled; }
    public static void setReflection(boolean enabled) { reflection = enabled; }
    public static void setGameLoader(ClassLoader loader) { gameLoader = loader; }
    static ClassLoader gameLoader() { return gameLoader; }
    static boolean reflectionEnabled() { return reflection; }

    static boolean inRoom() { return roomShare != null || clientRooms != 0 || dev.spdmaker.api.Perf.isMultiplayer(); }

    static boolean lowLevelAllowed(LuaMultiplayerMode mode) {
        if (roomMirror.getAsBoolean()) return false;
        boolean authority = roomAuthority.getAsBoolean();
        if (!authority && !inRoom()) return true;
        if (mode == LuaMultiplayerMode.CLIENT_ONLY) return !authority && clientRooms != 0;
        return authority && roomShare != null
                && (mode == LuaMultiplayerMode.HOST_ONLY || mode == LuaMultiplayerMode.BOTH_REQUIRED);
    }

    static boolean legacyCallbacksAllowed() { return !roomMirror.getAsBoolean(); }

    static boolean mirrorRestoring() { return roomMirror.getAsBoolean(); }

    static boolean roomPresentation() {
        return matchedClients != 0 && !roomAuthority.getAsBoolean()
                && (roomMirror.getAsBoolean() || roomRender.getAsBoolean());
    }

    /** The game owns these thread-local lane checks; being in a room alone grants no gameplay access. */
    public static void setRoomScopes(BooleanSupplier authority, BooleanSupplier mirror, BooleanSupplier render) {
        roomAuthority = authority;
        roomMirror = mirror;
        roomRender = render;
    }

    /** Pin the exact revisions offered in every Hello, including automatic reconnects. */
    public static synchronized ClientRoom beginClientRoom() {
        ClientRoom room = new ClientRoom(requiredModsForRoom());
        clientRooms++;
        return room;
    }

    public static final class ClientRoom implements AutoCloseable {
        private final Map<String, String> requiredMods;
        private boolean closed;
        private volatile boolean matched;
        private ClientRoom(Map<String, String> requiredMods) { this.requiredMods = requiredMods; }
        public Map<String, String> requiredMods() { return requiredMods; }

        /** Called only after Welcome has matched this lease's pinned map exactly. */
        public void markMatched() {
            synchronized (LuaMods.class) {
                if (closed || matched) return;
                matched = true;
                matchedClients++;
            }
        }

        public void clearMatch() {
            synchronized (LuaMods.class) {
                if (!matched) return;
                matched = false;
                matchedClients--;
            }
        }

        public Set<String> matchedMods() {
            return matched ? requiredMods.keySet() : Collections.emptySet();
        }

        public boolean hasMatchedAsset(String path) {
            if (!matched || path == null || !path.endsWith(".png")) return false;
            int split = path.indexOf(':');
            if (split <= 0 || !requiredMods.containsKey(path.substring(0, split))) return false;
            Installed mod = installed.get(path.substring(0, split));
            return mod != null && mod.active.pack.exists(path.substring(split + 1));
        }

        @Override public void close() {
            synchronized (LuaMods.class) {
                if (closed) return;
                clearMatch();
                closed = true;
                clientRooms--;
                resumeRoomReloads();
            }
        }
    }

    /** Effective mode of the active revision, not of a disk edit queued during a room. */
    public static String multiplayerStatus(String id) {
        Installed mod = installed.get(id);
        if (mod == null) return null;
        LuaMultiplayerMode mode = mod.active.program.multiplayerMode();
        return mode == null ? "legacy" : mode.id;
    }

    public static List<String> multiplayerBlockers() {
        List<String> blockers = new ArrayList<>();
        installed.forEach((id, mod) -> {
            if (mod.active.program.multiplayerMode() == LuaMultiplayerMode.UNSUPPORTED) blockers.add(id);
        });
        return blockers;
    }

    private static Map<String, String> requiredModsForRoom() {
        List<String> blockers = multiplayerBlockers();
        if (!blockers.isEmpty()) {
            throw new IllegalStateException("Disable Lua mods that do not support multiplayer: " + String.join(", ", blockers));
        }
        Map<String, String> required = new TreeMap<>();
        installed.forEach((id, mod) -> {
            Revision revision = mod.active;
            if (revision.pack.manifest.multiplayer == LuaMultiplayerMode.BOTH_REQUIRED) {
                required.put(id, revision.pack.contentSha256());
            }
        });
        if (required.size() > MAX_REQUIRED_MODS) throw new IllegalStateException("Too many required Lua mods (maximum 64)");
        return Collections.unmodifiableMap(required);
    }

    /** Render-lane only. A remote request cannot evaluate while development is disabled. */
    public static org.json.JSONObject evaluate(String id, String source, dev.spdmaker.api.world.World world)
            throws IOException, org.json.JSONException {
        if (!development) throw new IOException("Lua development mode is disabled");
        ScriptRuntime.Program program;
        if (id == null) {
            if (debugProgram == null) debugProgram = ScriptRuntime.compile("spd_debug", new byte[0]);
            program = debugProgram;
        } else {
            Installed mod = installed.get(id);
            if (mod == null) throw new IOException("No active Lua mod: " + id);
            program = mod.active.program;
        }
        return program.evaluate(source, world);
    }

    public static boolean rebuildPending() { return rescanPending; }

    /** Woken by scene creation, never does file or VM initialization work on the render thread. */
    public static synchronized void atIdleMenu() {
        if (!rescanPending || reloads == null || inRoom()) return;
        rescanPending = false;
        reloads.execute(() -> {
            try { rescan(modsDirectory, reservedId); }
            catch (IOException | RuntimeException error) { report("Queued Lua reload", error); }
        });
    }

    // Both leases can coexist on a local host and must release the revision before any reload.
    private static void resumeRoomReloads() {
        if (inRoom()) return;
        atIdleMenu();
        for (Installed mod : installed.values()) request(mod);
    }

    /** PC trampoline dispatch; the installed manifest must declare the hook. */
    public static Object hook(String qualifiedId, Object original, Object[] arguments) {
        if (!pc) return original;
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
        default void registryChanged() { assetsChanged(true, true); }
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

    /** Pin active Lua revisions and collect presentation archives for legacy content. */
    public static RoomShare shareForRoom() throws IOException {
        RoomShare share;
        synchronized (LuaMods.class) {
            if (roomShare != null) throw new IOException("Another room already pins the Lua runtime");
            try { share = new RoomShare(requiredModsForRoom()); }
            catch (IllegalStateException error) { throw new IOException(error.getMessage(), error); }
            roomShare = share;
        }
        try {
            List<LuaRoomPacks.Archive> packs = new ArrayList<>();
            Set<String> shared = new HashSet<>();
            LuaRoomPacks.Budget budget = new LuaRoomPacks.Budget();
            int remaining = LuaRoomPacks.MAX_TRANSFER_BYTES;
            for (Installed mod : installed.values()) {
                Revision revision = mod.active;
                LuaPack pack = revision.pack;
                LuaPack.Manifest info = pack.manifest;
                // Matched and client-only mods already have local assets where their code runs.
                // Share presentation-only PNG packs for host_only and undeclared formal-API content.
                boolean hostOnly = info.multiplayer == LuaMultiplayerMode.HOST_ONLY;
                boolean legacyShared = info.multiplayer == null && info.platform.equals("universal")
                        && !info.side.equals("client") && revision.program.multiplayerMode() == null;
                if (!hostOnly && !legacyShared) continue;
                Map<String, byte[]> items = revision.program.roomItems(pack);
                Map<String, byte[]> assets = pack.roomAssets();
                if (items.isEmpty() && assets.isEmpty()) continue;
                if (packs.size() == LuaRoomPacks.MAX_PACKS) throw new IOException("Too many room mod asset packs");
                byte[] archive = LuaRoomPacks.pack(info.id, items, assets, budget);
                if (archive.length > remaining) throw new IOException("Room mod assets exceed 64 MiB");
                remaining -= archive.length;
                packs.add(new LuaRoomPacks.Archive(info.id, archive));
                shared.addAll(items.keySet());
            }
            LuaRoomPacks.Archive textures = LuaRoomPacks.weaponTextures(shared, budget);
            if (textures != null) {
                if (textures.bytes.length > remaining) throw new IOException("Room mod assets exceed 64 MiB");
                packs.add(textures);
            }
            share.archives = Collections.unmodifiableList(packs);
            return share;
        } catch (IOException | RuntimeException | LinkageError e) {
            share.close();
            throw e;
        }
    }

    public static final class RoomShare implements AutoCloseable {
        private final Map<String, String> requiredMods;
        private List<LuaRoomPacks.Archive> archives;
        private RoomShare(Map<String, String> requiredMods) { this.requiredMods = requiredMods; }
        public Map<String, String> requiredMods() { return requiredMods; }
        public List<LuaRoomPacks.Archive> archives() { return archives; }

        @Override public void close() {
            synchronized (LuaMods.class) {
                if (roomShare == this) {
                    roomShare = null;
                    resumeRoomReloads();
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
        if (inRoom()) {
            notice("Warning: Lua reload is paused in multiplayer.");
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
        if (mod.publishing || inRoom()) return;
        if (mod.pinned || !mod.folder.exists()) return;
        Revision previous = mod.active;
        try {
            Map<String, LuaPack.Stamp> latest = LuaPack.stamps(mod.folder, platform());
            if (!forced && mod.stamps.equals(latest)) return;
            LuaPack pack = LuaPack.installed(mod.folder, platform());
            if (previous.pack.sameFiles(pack)) {
                mod.stamps = latest;
                if (forced) notice("No script or resource changes: " + previous.pack.manifest.id);
                return;
            }
            if (queue(mod, previous, pack)) mod.stamps = latest;
        } catch (IOException | RuntimeException e) {
            report(previous.pack.manifest.id, e);
        }
    }

    /** Validate an uploaded archive without registering or publishing it. */
    public static String validateArchive(File archive, boolean desktop) throws IOException {
        Revision revision = prepare(LuaPack.archive(archive, desktop ? "pc" : "android"));
        revision.program.retire();
        return revision.pack.manifest.id;
    }

    private static LuaPack.AssetChanges liveAssets(Revision previous, Revision candidate) throws IOException {
        if (!previous.pack.manifest.same(candidate.pack.manifest)
                || !previous.program.sameRegistrations(candidate.program)) return null;
        LuaPack.AssetChanges assets = candidate.pack.assetChanges(previous.pack);
        return assets.rebuild ? null : assets;
    }

    private static boolean queue(Installed mod, Revision previous, LuaPack pack) throws IOException {
        if (pack.manifest == null || !previous.pack.manifest.id.equals(pack.manifest.id)) {
            throw new IOException("Lua mod ID changed: " + mod.folder.getName());
        }
        if (!previous.pack.manifest.hooks.equals(pack.manifest.hooks)) throw new IOException("Lua return hooks changed; restart required");
        Revision candidate = prepare(pack);
        LuaPack.AssetChanges assets = liveAssets(previous, candidate);
        if (assets == null) return rescan(modsDirectory, reservedId);
        ModContext context = ModRuntime.prepareMod(pack.manifest.id, candidate.program::register, pack);
        RenderThread renderer = render;
        if (renderer == null) throw new IOException("Lua render thread is not ready");
        Publication publication = new Publication(mod, previous, candidate, context, assets, renderer);
        synchronized (mod) {
            if (mod.publishing || mod.active != previous) throw new IOException("Another revision is already being published");
            mod.publishing = true;
        }
        try { renderer.post(publication); }
        catch (RuntimeException error) {
            mod.publishing = false;
            throw new IOException("Cannot schedule Lua revision", error);
        }
        publication.await();
        return true;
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
    public static void clearNotices() { ModDiagnostics.clear(); }

    /** Snapshot of loaded local Lua IDs and manifest versions for the desktop Mod center. */
    public static Map<String, String> versions() {
        Map<String, String> result = new TreeMap<>();
        for (Map.Entry<String, Installed> mod : installed.entrySet()) result.put(mod.getKey(), mod.getValue().active.pack.manifest.version);
        return result;
    }

    public static String[] notices() {
        List<ModDiagnostics.Entry> entries = ModDiagnostics.since(0);
        String[] result = new String[entries.size()];
        for (int i = 0; i < result.length; i++) {
            ModDiagnostics.Entry entry = entries.get(i);
            result[i] = entry.message + (entry.stacktrace.isEmpty() ? "" : "\n" + entry.stacktrace);
        }
        return result;
    }

    public static String status() { return installed.size() + " Lua mod(s) active"; }

    public static void report(String context, Throwable error) { ModDiagnostics.error(context, error); }

    static void print(String modId, String text) {
        LuaDeveloper.print(text);
        ModDiagnostics.info(modId + ": " + text);
    }

    static void warn(String context, String text) { ModDiagnostics.warning(context + " — " + text); }

    private static void notice(String text) { ModDiagnostics.info(text); }

    private static void refreshAssets(RenderThread renderer, boolean textures, boolean audio, String context) {
        if (!textures && !audio) return;
        try { renderer.assetsChanged(textures, audio); }
        catch (RuntimeException e) { report(context + " assets", e); }
    }

    private static final class Installed {
        final File folder;
        Map<String, LuaPack.Stamp> stamps;
        volatile Revision active;
        final boolean pinned;
        volatile boolean publishing;
        boolean requested;
        int revision;

        Installed(File folder, Map<String, LuaPack.Stamp> stamps, Revision active, boolean pinned) {
            this.folder = folder;
            this.stamps = stamps;
            this.active = active;
            this.pinned = pinned;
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
                    if (inRoom()) throw new IOException("Lua revisions are pinned in multiplayer");
                    if (installed.get(id) != mod || mod.active != previous) throw new IOException("Lua mod was changed or disabled");
                    ModRuntime.replacePresentation(id, previous.pack, context);
                    previous.program.retire();
                    mod.active = candidate;
                    candidate.program.publish();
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
