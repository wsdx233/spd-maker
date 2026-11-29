package dev.spdmaker.mp.client;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import com.badlogic.gdx.backends.headless.HeadlessPreferences;
import com.badlogic.gdx.files.FileHandle;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.WarpingTrap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.custom.Carpet;
import com.watabou.noosa.Game;
import com.watabou.utils.FileUtils;
import com.watabou.utils.GameSettings;
import com.watabou.utils.Random;
import dev.spdmaker.api.Events;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.mp.Multiplayer;
import dev.spdmaker.mp.protocol.MirrorSections;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.server.RoomServer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.zip.GZIPOutputStream;

import static org.junit.Assert.*;

public final class NativeProjectionRoomTest {
    @Rule public final TemporaryFolder files = new TemporaryFolder();

    @Test public void remoteMirrorValidatesAtlasOverridesAndForgetsWarpedCells() throws Throwable {
        Path root = files.newFolder().toPath();
        CompletableFuture<Void> done = new CompletableFuture<>();
        new HeadlessApplication(new ApplicationAdapter() {
            @Override public void create() {
                try { checkProjection(root); done.complete(null); }
                catch (Throwable failure) { done.completeExceptionally(failure); }
                finally { Game.instance = null; Gdx.app.exit(); }
            }
        }, new HeadlessApplicationConfiguration());
        try { done.get(15, TimeUnit.SECONDS); }
        catch (ExecutionException failure) { throw failure.getCause(); }
    }

    private static void checkProjection(Path root) throws Exception {
        Game.version = "4.0.2";
        Game.versionCode = 922;
        GameSettings.set(new HeadlessPreferences(new FileHandle(root.resolve("prefs").toFile())));
        FileUtils.setDefaultFileProperties(FileType.Absolute, Files.createDirectory(root.resolve("saves")) + "/");
        SPDSettings.supportNagged(true);
        Authority.markRenderThread(new Game(null, null) {{ requestedReset = false; }});
        Multiplayer.register();
        Carpet fixture = new Carpet();
        WarpingTrap warp = new WarpingTrap();
        boolean[] activateWarp = {false};
        ModRuntime.load("carpet_fixture", ctx -> ctx.on(Events.ActorTurn.class, 0, event -> {
            if (!Authority.active() || event.kind != Events.ActorTurn.Kind.HERO) return;
            if (activateWarp[0]) {
                activateWarp[0] = false;
                Random.pushGenerator(0L);
                try { warp.activate(); }
                finally { Random.popGenerator(); }
                return;
            }
            if (Dungeon.level.customTiles.contains(fixture)) return;
            int entrance = Dungeon.level.entrance();
            fixture.setRect(entrance % Dungeon.level.width(), entrance / Dungeon.level.width(), 1, 1);
            fixture.overrideTile(0, 0, Carpet.CITY_PEDESTAL_TL);
            Dungeon.level.customTiles.add(fixture);
            warp.visible = true;
            warp.active = false;
            Level.set(Dungeon.hero.pos, Terrain.INACTIVE_TRAP);
            Dungeon.level.setTrap(warp, Dungeon.hero.pos);
        }), path -> null);
        ModRuntime.freeze();
        try (RoomServer server = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false,
                Game.version, 1, Wire.Mode.GROUP);
             RoomClient guest = new RoomClient(URI.create("tcp://127.0.0.1:" + server.address().getPort()),
                     Game.version, "Guest", 0)) {
            until(server, guest, guest::joined);
            guest.start();
            until(server, guest, () -> guest.mirror() != null && guest.deciding());
            MirrorState before = guest.mirror();
            guest.action(Wire.Command.WAIT, 0);
            until(server, guest, () -> guest.mirror().changed(before, MirrorSections.MAP) && !guest.presentationPending());
            MirrorState mirror = guest.mirror();
            JSONObject map = new JSONObject(mirror.text(MirrorSections.MAP));
            JSONObject carpet = map.getJSONArray("customTiles").getJSONObject(0);
            assertEquals(Carpet.class.getName(), carpet.getString("__className"));
            assertEquals(Carpet.CITY_PEDESTAL_TL, carpet.getJSONArray(Carpet.OVERRIDES_VALUES).getInt(0));

            carpet.getJSONArray(Carpet.OVERRIDES_VALUES).put(0, 128);
            byte[] plain = map.toString().getBytes(StandardCharsets.UTF_8);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) { gzip.write(plain); }
            Wire.MirrorSegment segment = new Wire.MirrorSegment(MirrorSections.MAP, plain.length, bytes.toByteArray());
            Wire.Mirror invalid = new Wire.Mirror(mirror.revision + 1, mirror.revision, mirror.depth, mirror.branch,
                    List.of(segment));
            IOException denied = assertThrows(IOException.class, () -> MirrorState.prepareRemote(mirror, invalid, mirror.matchedMods));
            assertTrue(denied.getMessage(), denied.getMessage().contains("custom override tile"));

            assertEquals(Terrain.INACTIVE_TRAP, Byte.toUnsignedInt(guest.snapshot().tiles[warp.pos]));
            assertTrue(hasTrap(mirror, warp.pos));
            activateWarp[0] = true;
            guest.action(Wire.Command.WAIT, 0);
            until(server, guest, () -> guest.mirror().revision > mirror.revision && !guest.presentationPending());
            assertNotEquals("warp must leave the old cell", warp.pos, guest.member().cell);
            assertEquals(255, Byte.toUnsignedInt(guest.snapshot().tiles[warp.pos]));
            assertFalse("the remote client must no longer get the remembered trap", hasTrap(guest.mirror(), warp.pos));
        }
    }

    private static boolean hasTrap(MirrorState mirror, int cell) throws Exception {
        JSONArray traps = new JSONObject(mirror.text(MirrorSections.FEATURES)).getJSONArray("traps");
        for (int i = 0; i < traps.length(); i++) if (traps.getJSONObject(i).getInt("pos") == cell) return true;
        return false;
    }

    private static void until(RoomServer server, RoomClient guest, BooleanSupplier ready) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            server.tick();
            guest.tick();
            assertNull(server.failure(), server.failure());
            if (guest.stopped()) throw new AssertionError(guest.status(), guest.protocolFailure());
            if (ready.getAsBoolean()) return;
            Thread.sleep(2);
        } while (System.nanoTime() < deadline);
        fail(guest.status());
    }
}
