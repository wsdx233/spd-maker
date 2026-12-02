package dev.spdmaker.mp.server;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import com.badlogic.gdx.backends.headless.HeadlessPreferences;
import com.badlogic.gdx.files.FileHandle;
import com.watabou.noosa.Game;
import com.watabou.utils.FileUtils;
import com.watabou.utils.GameSettings;
import dev.spdmaker.mp.discovery.DiscoveryCache;
import dev.spdmaker.mp.discovery.ServerPublisher;
import dev.spdmaker.mp.protocol.Wire;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static dev.spdmaker.mp.server.HeadlessSettings.LOG;
import static dev.spdmaker.mp.server.HeadlessSettings.PREFIX;

/** PC-only entrypoint for a room authority or a standalone BitTorrent announcer. */
public final class HeadlessRoom {
    private HeadlessRoom() { }

    public static void main(String[] args) throws IOException {
        if (Boolean.getBoolean(PREFIX + "announceOnly")) {
            AnnounceOnly.main(args);
            return;
        }
        Properties properties = System.getProperties();
        HeadlessSettings settings = new HeadlessSettings(properties, false);
        Path root = Paths.get(properties.getProperty("spd.gamedir"));
        Path config = Files.createDirectories(root.resolve("config"));
        GameLoop.start(root, config, settings, properties);
    }

    /** Only the game-server path links to libGDX or the authority. */
    private static final class GameLoop extends ApplicationAdapter {
        private final RoomServer room;
        private final CountDownLatch stopped = new CountDownLatch(1);
        private final boolean publicRoom;
        private ServerPublisher.State lastStatus;

        private GameLoop(RoomServer room, boolean publicRoom) {
            this.room = room;
            this.publicRoom = publicRoom;
        }

        static void start(Path root, Path config, HeadlessSettings settings, Properties properties) throws IOException {
            Path saves = Files.createDirectories(root.resolve("saves"));
            Game.version = properties.getProperty("Specification-Version");
            Game.versionCode = Integer.parseInt(properties.getProperty("Implementation-Version"));
            GameSettings.set(new HeadlessPreferences(new FileHandle(config.resolve(GameSettings.DEFAULT_PREFS_FILE).toFile())));
            FileUtils.setDefaultFileProperties(FileType.Absolute, saves + "/");

            String modeName = properties.getProperty(PREFIX + "mode", "group");
            Wire.Mode mode;
            if (modeName.equals("group")) mode = Wire.Mode.GROUP;
            else if (modeName.equals("split")) mode = Wire.Mode.SPLIT;
            else throw new IllegalArgumentException("spd.server.mode must be group or split");
            String seedText = properties.getProperty(PREFIX + "seed");
            RoomServer room = seedText == null ? RoomServer.listen(settings.bind, settings.websocket, Game.version, mode)
                    : RoomServer.listen(settings.bind, settings.websocket, Game.version, Long.parseLong(seedText), mode);
            boolean publicRoom = settings.publication != null;
            GameLoop loop = new GameLoop(room, publicRoom);
            HeadlessApplication application;
            try {
                if (publicRoom) {
                    room.publish(new DiscoveryCache(config.toFile()), settings.publication, settings.websocket);
                }
                HeadlessApplicationConfiguration backend = new HeadlessApplicationConfiguration();
                backend.updatesPerSecond = 30;
                application = new HeadlessApplication(loop, backend);
            } catch (RuntimeException | LinkageError e) {
                room.close();
                throw e;
            }
            if (publicRoom) {
                Runtime.getRuntime().addShutdownHook(new Thread(() -> loop.shutdown(application), "spd-room-shutdown"));
            }
            String host = room.address().getHostString();
            if (host.indexOf(':') >= 0) host = '[' + host + ']';
            System.out.println(LOG + "Listening on " + settings.transport + "://" + host
                    + ":" + room.address().getPort() + (settings.websocket ? "/spd" : "")
                    + " (" + modeName + " floors, " + (publicRoom ? "public" : "private") + ")");
            if (publicRoom) {
                System.out.println(LOG + "Public discovery: port " + settings.effectivePublicPort(room.address().getPort())
                        + ", P2P " + (settings.publication.p2p ? "enabled" : "disabled")
                        + ", BitTorrent " + (settings.publication.btAnnounce ? "requested" : "disabled"));
            }
        }

        private void shutdown(HeadlessApplication application) {
            if (stopped.getCount() == 0) return;
            application.exit(); // RoomServer.close() must run on the authority thread.
            try {
                if (!stopped.await(5, TimeUnit.SECONDS)) System.err.println(LOG + "Timed out stopping room");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        @Override public void render() {
            room.tick();
            if (publicRoom) {
                ServerPublisher.State status = room.publicStatus();
                if (status != lastStatus) {
                    System.out.println(LOG + "Public discovery status: " + status);
                    lastStatus = status;
                }
            }
            if (room.failure() != null) Gdx.app.exit();
        }

        @Override public void dispose() {
            try {
                room.close();
            } finally {
                stopped.countDown();
            }
            if (room.failure() != null) System.exit(1);
        }
    }
}
