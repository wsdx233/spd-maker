package dev.spdmaker.pc;

import com.badlogic.gdx.Gdx;
import com.watabou.noosa.Game;
import dev.spdmaker.api.debug.RemoteDebugServer;
import dev.spdmaker.api.runtime.ApiArchive;
import dev.spdmaker.api.runtime.DebugConfig;
import dev.spdmaker.bridge.DebugRuntime;
import dev.spdmaker.bridge.ui.PlatformHostBridge;
import dev.spdmaker.lua.LuaMods;
import dev.spdmaker.lua.ScriptRuntime;
import java.awt.Desktop;
import java.io.File;
import java.io.OutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import org.json.JSONArray;
import org.json.JSONObject;

/** PC instance settings and the opt-in debugger. */
final class PcPlatformHost implements PlatformHostBridge {
    private final Path directory;
    private final Map<String, Mod> javaMods = new TreeMap<>();
    private final PcModStorage storage;
    private final Path configFile;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "spd-pc-debug-settings");
        thread.setDaemon(true);
        return thread;
    });
    private volatile Map<String, String> active = Collections.emptyMap();
    private volatile DebugConfig settings;
    private volatile RemoteDebugServer server;

    PcPlatformHost(FabricLoader fabric, Collection<ApiArchive> archives) {
        directory = fabric.getGameDir();
        configFile = directory.resolve("config").resolve(DebugConfig.FILE);
        Properties configuration = new Properties();
        try { configuration = DebugConfig.read(configFile.toFile()); }
        catch (IOException error) { LuaMods.report("Remote debug settings", error); }
        if (Boolean.getBoolean("spd.debug")) {
            configuration.setProperty("development", "true");
            configuration.setProperty("remote_debug", "true");
            configuration.setProperty("password", System.getenv().getOrDefault("SPD_DEBUG_PASSWORD", ""));
            configuration.setProperty("bind", System.getProperty("spd.debug.bind", "0.0.0.0"));
            configuration.setProperty("port", System.getProperty("spd.debug.port", "8765"));
        }
        if (Boolean.getBoolean("spd.lua.java")) configuration.setProperty("reflection", "true");
        String timeout = System.getProperty("spd.lua.timeout_ms");
        if (timeout != null) configuration.setProperty("timeout_ms", timeout);
        settings = DebugConfig.from(configuration, Boolean.getBoolean("spd.lua.dev"));
        LuaMods.setReflection(settings.reflection);
        ScriptRuntime.setTimeoutMillis(settings.timeoutMillis());
        LuaMods.setGameLoader(getClass().getClassLoader());
        storage = new PcModStorage(directory.resolve("mods"), javaMods);
        for (ApiArchive archive : archives) javaMods.put(archive.id, new Mod(archive.id, archive.name, archive.version, Kind.JAVA, true));
        Path mods = directory.resolve("mods");
        for (ModContainer container : fabric.getAllMods()) {
            if (container.getOrigin().getKind() != net.fabricmc.loader.api.metadata.ModOrigin.Kind.PATH
                    || container.getOrigin().getPaths().stream().noneMatch(path -> path.toAbsolutePath().normalize().startsWith(mods))) continue;
            String id = container.getMetadata().getId();
            javaMods.put(id, new Mod(id, container.getMetadata().getName(), container.getMetadata().getVersion().getFriendlyString(), Kind.MIXIN, true));
        }
    }

    boolean development() { return settings.development; }
    void started(Map<String, String> versions) { active = versions; }

    void startDebugger() {
        try { configure(settings); }
        catch (IOException | RuntimeException error) { LuaMods.report("Remote debug listener", error); }
    }

    @Override public boolean supportsRemoteDebug() { return true; }

    private synchronized void configure(DebugConfig next) throws IOException {
        if (server != null) { server.close(); server = null; }
        if (next.enabled) {
            server = RemoteDebugServer.start(next.bind, next.port, next.password, request -> DebugRuntime.handle(debug, request));
        }
        LuaMods.setDevelopment(next.development);
        LuaMods.setReflection(next.reflection);
        ScriptRuntime.setTimeoutMillis(next.timeoutMillis());
    }

    @Override public void setPush(Push config, String password, Reply<Void> callback) {
        worker.execute(() -> {
            Exception failure = null;
            DebugConfig before = settings;
            try {
                DebugConfig next = before.edited(config.development, config.enabled, config.bind, config.port,
                        config.reflection, password.isEmpty() ? before.password : password);
                configure(next);
                persist(next);
                settings = next;
            } catch (IOException | RuntimeException error) {
                try { configure(before); }
                catch (IOException | RuntimeException rollback) { error.addSuppressed(rollback); }
                failure = error;
            }
            Exception delivered = failure;
            Gdx.app.postRunnable(() -> callback.done(null, delivered));
        });
    }

    private void persist(DebugConfig next) throws IOException {
        Files.createDirectories(configFile.getParent());
        Path temporary = Files.createTempFile(configFile.getParent(), ".debug-", ".properties");
        try {
            try (OutputStream output = Files.newOutputStream(temporary)) { next.properties().store(output, "SPD remote debug (private)"); }
            Files.move(temporary, configFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(temporary); }
    }

    private List<String> endpoints() {
        try { return RemoteDebugServer.addresses(settings.bind, settings.port); }
        catch (IllegalArgumentException invalid) { return Collections.emptyList(); }
    }

    private final DebugRuntime.Host debug = new DebugRuntime.Host() {
        @Override public String platform() { return "pc"; }
        @Override public String instance() { return directory.getFileName().toString(); }

        @Override public JSONArray mods() throws IOException {
            JSONArray result = new JSONArray();
            Map<String, String> lua = LuaMods.versions();
            for (PcModStorage.Entry entry : storage.entries().values()) {
                Mod mod = entry.mod;
                result.put(new JSONObject().put("id", mod.id).put("name", mod.name).put("version", mod.version)
                        .put("kind", mod.kind.name().toLowerCase(java.util.Locale.ROOT)).put("enabled", mod.enabled)
                        .put("loaded", mod.kind == Kind.LUA ? lua.containsKey(mod.id) : active.containsKey(mod.id)));
            }
            return result;
        }

        @Override public JSONObject push(File file, String name) throws Exception { return storage.push(file, name); }
        @Override public JSONObject change(String id, Boolean enabled) throws Exception { return storage.change(id, enabled); }

        @Override public Runnable restart(boolean force) throws IOException {
            String game = System.getProperty("spd.gameJar"), builtin = System.getProperty("spd.builtinDir");
            if (game == null || builtin == null) throw new IOException("This desktop launch does not support a managed restart");
            List<String> command = new ArrayList<>();
            command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
            if (System.getProperty("os.name", "").startsWith("Mac")) command.add("-XstartOnFirstThread");
            command.add("-Dspd.gameJar=" + game);
            command.add("-Dspd.gamedir=" + directory);
            command.add("-Dspd.builtinDir=" + builtin);
            command.add("-Dspd.lua.dev=" + settings.development);
            if (Boolean.getBoolean("spd.debug")) {
                command.add("-Dspd.debug=true");
                command.add("-Dspd.debug.bind=" + settings.bind);
                command.add("-Dspd.debug.port=" + settings.port);
            }
            command.add("-cp");
            command.add(System.getProperty("java.class.path"));
            command.add("dev.spdmaker.launcher.PcBootstrap");
            return () -> Gdx.app.postRunnable(() -> {
                if (!force && !DebugRuntime.idle()) {
                    dev.spdmaker.api.runtime.ModDiagnostics.warning("Remote restart canceled because the game left the title menu");
                    return;
                }
                Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                    try {
                        if (server != null) server.close();
                        new ProcessBuilder(command).inheritIO().start();
                    } catch (IOException error) { LuaMods.report("Desktop restart", error); }
                }, "spd-pc-restart"));
                Game.instance.finish();
            });
        }
    };

    @Override public void snapshot(Reply<Snapshot> callback) {
        int saves = 0;
        try (Stream<Path> files = Files.list(directory.resolve("saves"))) {
            saves = (int) files.filter(path -> Files.isRegularFile(path.resolve("game.dat"))).count();
        } catch (IOException ignored) { /* A new instance has no saves. */ }
        String id = directory.getFileName().toString();
        Map<String, Mod> mods = new TreeMap<>(javaMods);
        LuaMods.versions().forEach((name, version) -> mods.putIfAbsent(name, new Mod(name, name, version, Kind.LUA, true)));
        List<Mod> rows = new ArrayList<>(mods.values());
        callback.done(new Snapshot(id, directory.toString(), Collections.singletonList(new Instance(id, id, saves)), rows,
                new Push(settings.development, server != null && server.isRunning(), settings.bind, settings.port,
                        settings.reflection, settings.password, endpoints())), null);
    }

    @Override public void openModsFolder(Reply<Void> callback) {
        try {
            if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                throw new IOException(directory.resolve("mods").toString());
            }
            Desktop.getDesktop().open(directory.resolve("mods").toFile());
            callback.done(null, null);
        } catch (IOException | RuntimeException e) { callback.done(null, e); }
    }
}
