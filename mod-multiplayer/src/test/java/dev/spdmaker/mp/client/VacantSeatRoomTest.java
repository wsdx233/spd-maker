package dev.spdmaker.mp.client;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import com.badlogic.gdx.backends.headless.HeadlessPreferences;
import com.badlogic.gdx.files.FileHandle;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.watabou.noosa.Game;
import com.watabou.utils.FileUtils;
import com.watabou.utils.GameSettings;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.mp.Multiplayer;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.server.RoomServer;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.*;

public final class VacantSeatRoomTest {
    @Rule public final TemporaryFolder files = new TemporaryFolder();

    @Test public void vacantSeatsCanBeSelectedAndTakenOverMidExpedition() throws Throwable {
        Path root = files.newFolder().toPath();
        CompletableFuture<Void> result = new CompletableFuture<>();
        new HeadlessApplication(new ApplicationAdapter() {
            @Override public void create() {
                try {
                    runScenario(root);
                    result.complete(null);
                } catch (Throwable failure) {
                    result.completeExceptionally(failure);
                } finally {
                    Gdx.app.exit();
                }
            }
        }, new HeadlessApplicationConfiguration());
        try { result.get(25, TimeUnit.SECONDS); }
        catch (ExecutionException failure) { throw failure.getCause(); }
    }

    private void runScenario(Path root) throws Exception {
        Game.version = "4.0.2";
        Game.versionCode = 922;
        GameSettings.set(new HeadlessPreferences(new FileHandle(root.resolve("prefs").toFile())));
        FileUtils.setDefaultFileProperties(FileType.Absolute, Files.createDirectory(root.resolve("saves")) + "/");
        SPDSettings.supportNagged(true);
        Game game = new Game(null, null) {{ requestedReset = false; }};
        Authority.markRenderThread(game);
        Multiplayer.register();
        ModRuntime.freeze();

        RoomClient host = null, guestA = null, guestB = null, taker1 = null, taker2 = null, extra = null;
        try (RoomServer server = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false,
                Game.version, 0x777L, Wire.Mode.GROUP)) {
            URI uri = URI.create("tcp://127.0.0.1:" + server.address().getPort());
            host = new RoomClient(uri, Game.version, "Host", 0, server);
            guestA = new RoomClient(uri, Game.version, "Alice", 1);
            guestB = new RoomClient(uri, Game.version, "Bob", 2);
            RoomClient fHost = host, fA = guestA, fB = guestB;
            tickUntil(server, List.of(host, guestA, guestB), () -> fHost.joined() && fA.joined() && fB.joined());
            int aliceId = guestA.playerId();
            int bobId = guestB.playerId();

            host.start();
            tickUntil(server, List.of(host, guestA, guestB),
                    () -> fHost.mirror() != null && fA.mirror() != null && fB.mirror() != null);

            // Both guests leave mid-expedition -> their heroes remain vacant instead of being deleted.
            guestA.close();
            guestB.close();
            tickUntil(server, List.of(host), () -> {
                Wire.Snapshot snap = fHost.snapshot();
                if (snap == null || snap.members.size() != 3) return false;
                int offline = 0;
                for (Wire.Member m : snap.members) if (m.decision == Wire.Decision.OFFLINE) offline++;
                return offline == 2;
            });

            // A fresh client joins with 2 vacant seats -> must receive SeatOffer with both choices.
            taker1 = new RoomClient(uri, Game.version, "Charlie", 3);
            RoomClient fTaker1 = taker1;
            tickUntil(server, List.of(host, taker1), () -> fTaker1.seatOffer() != null);
            List<Wire.VacantSeat> offer = taker1.seatOffer();
            assertEquals(2, offer.size());
            assertEquals(aliceId, offer.get(0).id);
            assertEquals("Alice", offer.get(0).name);
            assertEquals(1, offer.get(0).heroClass);
            assertEquals(bobId, offer.get(1).id);
            assertEquals("Bob", offer.get(1).name);
            assertEquals(2, offer.get(1).heroClass);

            // Pick Bob's seat specifically.
            taker1.claimSeat(bobId);
            tickUntil(server, List.of(host, taker1), () -> fTaker1.joined() && fTaker1.mirror() != null);
            assertEquals(bobId, taker1.playerId());
            assertEquals("Charlie", taker1.member().name);
            assertEquals(2, taker1.member().heroClass);

            // Next fresh client joins with only 1 vacant seat left -> auto-takes over Alice's seat directly.
            taker2 = new RoomClient(uri, Game.version, "Alice", 0);
            RoomClient fTaker2 = taker2;
            tickUntil(server, List.of(host, taker1, taker2), () -> fTaker2.joined() && fTaker2.mirror() != null);
            assertNull(taker2.seatOffer());
            assertEquals(aliceId, taker2.playerId());
            assertEquals("Alice", taker2.member().name);
            assertEquals(1, taker2.member().heroClass);

            // With no vacant seats left, another fresh join is rejected cleanly.
            extra = new RoomClient(uri, Game.version, "Late", 0);
            RoomClient fExtra = extra;
            tickUntil(server, List.of(host, taker1, taker2, extra), fExtra::stopped);
            assertEquals("This expedition has already started", extra.status());
        } finally {
            for (RoomClient c : new RoomClient[]{extra, taker2, taker1, guestB, guestA, host}) {
                if (c != null) c.close();
            }
            Game.instance = null;
        }
    }

    private static void tickUntil(RoomServer server, List<RoomClient> clients, BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!condition.getAsBoolean()) {
            assertTrue("timed out waiting for room state", System.nanoTime() < deadline);
            for (RoomClient client : clients) client.tick();
            server.tick();
            for (RoomClient client : clients) client.tick();
            Thread.sleep(5);
        }
    }
}
