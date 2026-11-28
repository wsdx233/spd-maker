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
import dev.spdmaker.mp.server.MultiplayerSave;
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

public final class MultiplayerSaveRoomTest {
    @Rule public final TemporaryFolder files = new TemporaryFolder();

    @Test public void prefsPersistAndHostCanSaveAndRestoreMultipleMultiplayerSlots() throws Throwable {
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
        try { result.get(30, TimeUnit.SECONDS); }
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

        // 1. Verify default 4-digit player name + local persistence for name & hero class.
        String initialName = RoomPrefs.loadOrCreateName("玩家");
        assertTrue("Expected default name 玩家XXXX, got: " + initialName, initialName.matches("^玩家\\d{4}$"));
        assertEquals(initialName, RoomPrefs.loadOrCreateName("玩家"));
        RoomPrefs.saveName("队长老王");
        assertEquals("队长老王", RoomPrefs.loadOrCreateName("玩家"));
        RoomPrefs.saveHero(2);
        assertEquals(2, RoomPrefs.loadHero());

        // 2. Host a 3-player expedition, advance one round, and create TWO separate save slots.
        int hostId, aliceId, bobId;
        int savedDepth, savedBranch;
        MultiplayerSave.Summary slotA, slotB;

        RoomClient host = null, alice = null, bob = null;
        try (RoomServer server = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false,
                Game.version, 0x4242L, Wire.Mode.GROUP)) {
            URI uri = URI.create("tcp://127.0.0.1:" + server.address().getPort());
            host = new RoomClient(uri, Game.version, "队长老王", 2, server);
            alice = new RoomClient(uri, Game.version, "Alice", 1);
            bob = new RoomClient(uri, Game.version, "Bob", 3);
            RoomClient fHost = host, fAlice = alice, fBob = bob;
            tickUntil(server, List.of(host, alice, bob), () -> fHost.joined() && fAlice.joined() && fBob.joined());
            hostId = host.playerId();
            aliceId = alice.playerId();
            bobId = bob.playerId();

            assertFalse(server.canSave());
            host.start();
            tickUntil(server, List.of(host, alice, bob),
                    () -> fHost.mirror() != null && fAlice.mirror() != null && fBob.mirror() != null
                            && fHost.deciding() && fAlice.deciding() && fBob.deciding());
            assertTrue(server.canSave());

            // Advance one round so the dungeon has real turn progression before saving.
            int roundBefore = host.snapshot().round;
            host.rest(false);
            alice.rest(false);
            bob.rest(false);
            tickUntil(server, List.of(host, alice, bob),
                    () -> fHost.snapshot().round > roundBefore && fHost.deciding());

            savedDepth = host.mirror().depth;
            savedBranch = host.mirror().branch;

            slotA = server.saveGame(null, "存档一");
            Thread.sleep(15);
            slotB = server.saveGame(null, "存档二");
            assertNotEquals(slotA.id, slotB.id);
            assertEquals(slotB.id, server.activeSaveId());
            assertEquals("存档二", server.activeSaveName());
            assertEquals(3, slotA.seats.size());
            assertEquals(hostId, slotA.hostSeatId);
        } finally {
            for (RoomClient c : new RoomClient[]{bob, alice, host}) if (c != null) c.close();
        }

        // Verify multiple saves are listed newest-first.
        List<MultiplayerSave.Summary> listed = MultiplayerSave.list();
        assertEquals(2, listed.size());
        assertEquals(slotB.id, listed.get(0).id);
        assertEquals("存档二", listed.get(0).name);
        assertEquals(slotA.id, listed.get(1).id);
        assertEquals("存档一", listed.get(1).name);

        // 3. Open a fresh server from slotA and verify host auto-reclaims their seat while guests claim vacant seats.
        RoomClient host2 = null, guest1 = null, guest2 = null;
        try (RoomServer restored = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false,
                Game.version, 0x9999L, slotA.mode, slotA.combatMode)) {
            restored.restoreFromSave(MultiplayerSave.load(slotA.id));
            assertTrue(restored.canSave());
            assertEquals(slotA.id, restored.activeSaveId());

            URI uri2 = URI.create("tcp://127.0.0.1:" + restored.address().getPort());
            host2 = new RoomClient(uri2, Game.version, "队长老王", 0, restored);
            RoomClient fHost2 = host2;
            tickUntil(restored, List.of(host2), () -> fHost2.joined() && fHost2.mirror() != null);
            assertNull(host2.seatOffer());
            assertEquals(hostId, host2.playerId());
            assertEquals(2, host2.member().heroClass);
            assertEquals(savedDepth, host2.mirror().depth);
            assertEquals(savedBranch, host2.mirror().branch);

            // First guest joins -> sees Alice and Bob as the 2 remaining vacant seats.
            guest1 = new RoomClient(uri2, Game.version, "小美", 0);
            RoomClient fGuest1 = guest1;
            tickUntil(restored, List.of(host2, guest1), () -> fGuest1.seatOffer() != null);
            assertEquals(2, guest1.seatOffer().size());
            assertEquals(java.util.Set.of(aliceId, bobId),
                    java.util.Set.of(guest1.seatOffer().get(0).id, guest1.seatOffer().get(1).id));

            guest1.claimSeat(bobId);
            tickUntil(restored, List.of(host2, guest1), () -> fGuest1.joined() && fGuest1.mirror() != null);
            assertEquals(bobId, guest1.playerId());
            assertEquals(3, guest1.member().heroClass);
            assertEquals("小美", guest1.member().name);

            // Second guest joins -> 1 vacant seat left, auto-claims Alice's seat directly.
            guest2 = new RoomClient(uri2, Game.version, "Alice", 0);
            RoomClient fGuest2 = guest2;
            tickUntil(restored, List.of(host2, guest1, guest2),
                    () -> fGuest2.joined() && fGuest2.mirror() != null
                            && fHost2.deciding() && fGuest1.deciding() && fGuest2.deciding());
            assertEquals(aliceId, guest2.playerId());
            assertEquals(1, guest2.member().heroClass);

            // Continue playing a turn in the restored world to confirm scheduler & actors are healthy.
            int restoredRound = host2.snapshot().round;
            host2.rest(false);
            guest1.rest(false);
            guest2.rest(false);
            tickUntil(restored, List.of(host2, guest1, guest2),
                    () -> fHost2.snapshot().round > restoredRound && fHost2.deciding());

            // Overwrite slotA in place.
            MultiplayerSave.Summary updated = restored.saveGame(slotA.id, "存档一-续");
            assertEquals(slotA.id, updated.id);
            assertEquals("存档一-续", updated.name);
        } finally {
            for (RoomClient c : new RoomClient[]{guest2, guest1, host2}) if (c != null) c.close();
            Game.instance = null;
        }

        // Verify overwrite + delete.
        List<MultiplayerSave.Summary> afterUpdate = MultiplayerSave.list();
        assertEquals(2, afterUpdate.size());
        assertEquals(slotA.id, afterUpdate.get(0).id);
        assertEquals("存档一-续", afterUpdate.get(0).name);

        assertTrue(MultiplayerSave.delete(slotB.id));
        List<MultiplayerSave.Summary> afterDelete = MultiplayerSave.list();
        assertEquals(1, afterDelete.size());
        assertEquals(slotA.id, afterDelete.get(0).id);
    }

    private static void tickUntil(RoomServer server, List<RoomClient> clients, BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
        while (!condition.getAsBoolean()) {
            assertTrue("timed out waiting for room state", System.nanoTime() < deadline);
            for (RoomClient client : clients) client.tick();
            server.tick();
            for (RoomClient client : clients) client.tick();
            Thread.sleep(5);
        }
    }
}
