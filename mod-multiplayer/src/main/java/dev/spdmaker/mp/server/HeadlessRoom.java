package dev.spdmaker.mp.server;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import com.badlogic.gdx.backends.headless.HeadlessPreferences;
import com.badlogic.gdx.files.FileHandle;
import com.watabou.noosa.Game;
import com.watabou.utils.FileUtils;
import com.watabou.utils.GameSettings;
import dev.spdmaker.mp.protocol.Wire;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ThreadLocalRandom;

/** PC-only authority launcher. The backend supplies assets and a tick thread, not a Game or GL context. */
public final class HeadlessRoom extends ApplicationAdapter {
    private final RoomServer room;

    private HeadlessRoom(RoomServer room) {
        this.room = room;
    }

    public static void main(String[] args) throws IOException {
        String transport = System.getProperty("spd.server.transport", "tcp");
        if (!transport.equals("tcp") && !transport.equals("ws")) {
            throw new IllegalArgumentException("spd.server.transport must be tcp or ws");
        }
        int port = Integer.parseInt(System.getProperty("spd.server.port", "8766"));
        if (port < 0 || port > 65535) throw new IllegalArgumentException("Invalid spd.server.port");
        String bind = System.getProperty("spd.server.bind", "127.0.0.1");
        InetSocketAddress address = new InetSocketAddress(bind, port);
        if (address.isUnresolved()) throw new IllegalArgumentException("Unknown spd.server.bind address");
        String seedText = System.getProperty("spd.server.seed");
        long seed = seedText == null ? ThreadLocalRandom.current().nextLong() : Long.parseLong(seedText);
        Path root = Path.of(System.getProperty("spd.gamedir"));
        Path config = Files.createDirectories(root.resolve("config"));
        Path saves = Files.createDirectories(root.resolve("saves"));
        Game.version = System.getProperty("Specification-Version");
        Game.versionCode = Integer.parseInt(System.getProperty("Implementation-Version"));
        GameSettings.set(new HeadlessPreferences(new FileHandle(config.resolve(GameSettings.DEFAULT_PREFS_FILE).toFile())));
        FileUtils.setDefaultFileProperties(FileType.Absolute, saves + "/");

        boolean ws = transport.equals("ws");
        HeadlessApplicationConfiguration backend = new HeadlessApplicationConfiguration();
        backend.updatesPerSecond = 30;
        String modeName = System.getProperty("spd.server.mode", "group");
        Wire.Mode mode;
        if (modeName.equals("group")) mode = Wire.Mode.GROUP;
        else if (modeName.equals("split")) mode = Wire.Mode.SPLIT;
        else throw new IllegalArgumentException("spd.server.mode must be group or split");
        RoomServer room = RoomServer.listen(address, ws, Game.version, seed, mode);
        try {
            new HeadlessApplication(new HeadlessRoom(room), backend);
        } catch (RuntimeException | LinkageError e) {
            room.close();
            throw e;
        }
        System.out.println("[SPD Multiplayer] Listening on " + transport + "://" + room.address().getHostString()
                + ":" + room.address().getPort() + (ws ? "/spd" : "") + " (" + modeName + " floors)");
    }

    @Override public void render() {
        room.tick();
        if (room.failure() != null) com.badlogic.gdx.Gdx.app.exit();
    }

    @Override public void dispose() {
        room.close();
        if (room.failure() != null) System.exit(1);
    }
}
