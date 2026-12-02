package dev.spdmaker.mp.server;

import dev.spdmaker.mp.LobbyTestFixture;
import dev.spdmaker.mp.client.RoomClient;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.transport.NettyTransport;
import org.junit.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.*;

public class StatusProbeTest {
    private static final String GAME_VERSION = "test";
    private static final long NONCE = Long.MIN_VALUE + 17;
    private static final int TIMEOUT_MS = 2000;

    @Test public void tcpProbeClosesAndDoesNotConsumePlayerSeat() throws Exception {
        probeClosesAndDoesNotConsumePlayerSeat(false);
    }

    @Test public void websocketProbeClosesAndDoesNotConsumePlayerSeat() throws Exception {
        probeClosesAndDoesNotConsumePlayerSeat(true);
    }

    private static void probeClosesAndDoesNotConsumePlayerSeat(boolean webSocket) throws Exception {
        LobbyTestFixture.prepareRegistry();
        try (RoomServer room = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), webSocket,
                GAME_VERSION, Wire.Mode.SPLIT, DungeonWorld.CombatMode.FLOW)) {
            URI uri = uri(room, webSocket);
            room.configureStatus("Test\nRoom\u0007", true);
            // Neither reading the reply nor observing the server-side close needs room.tick().
            Frames probe = new Frames();
            try (NettyTransport.Endpoint ignored = NettyTransport.connect(uri, Wire.MAX_FRAME, probe)) {
                probe.peer().send(Wire.encode(new Wire.StatusQuery(NONCE, Wire.VERSION - 1)));
                assertTrue("Room did not close the probe connection", probe.closed.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
                assertEquals(1, probe.frames.size());
                byte[] frame = probe.frames.remove();
                assertTrue(frame.length <= Wire.MAX_STATUS_FRAME);
                assertStatus((Wire.StatusReply) Wire.decode(frame), 0);
            }

            try (RoomClient client = new RoomClient(uri, GAME_VERSION, "tester", 0)) {
                awaitTick(room, client::joined, client::tick);
                assertTrue(client.status(), client.joined());
                assertEquals(1, client.playerId());
                assertEquals(1, room.statusSnapshot().playerCount);
                NettyTransport.ProbeResult result = NettyTransport.probe(uri,
                        Wire.encode(new Wire.StatusQuery(NONCE, Wire.VERSION)), TIMEOUT_MS, Wire.MAX_STATUS_FRAME);
                assertTrue(result.rttMs >= 0);
                assertStatus((Wire.StatusReply) Wire.decode(result.reply), 1);
            }
            awaitTick(room, () -> room.statusSnapshot().playerCount == 0, () -> { });
            assertEquals(0, room.statusSnapshot().playerCount);
        }
    }

    @Test public void rejectsMalformedProbeWithoutReplyAndProbeAfterHello() throws Exception {
        LobbyTestFixture.prepareRegistry();
        try (RoomServer room = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false,
                GAME_VERSION, Wire.Mode.GROUP)) {
            URI uri = uri(room, false);
            byte[] query = Wire.encode(new Wire.StatusQuery(NONCE, Wire.VERSION));
            Frames malformed = new Frames();
            try (NettyTransport.Endpoint ignored = NettyTransport.connect(uri, Wire.MAX_FRAME, malformed)) {
                malformed.peer().send(Arrays.copyOf(query, query.length + 1));
                assertTrue(malformed.closed.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
                assertTrue(malformed.frames.isEmpty());
            }

            Frames game = new Frames();
            try (NettyTransport.Endpoint ignored = NettyTransport.connect(uri, Wire.MAX_FRAME, game)) {
                game.peer().send(Wire.encode(new Wire.Hello(Wire.VERSION, GAME_VERSION, "tester", "", 0, "",
                        Collections.emptyMap())));
                awaitTick(room, () -> game.frames.size() >= 2, () -> { });
                assertTrue(Wire.decode(game.frames.remove()) instanceof Wire.Welcome);
                assertTrue(Wire.decode(game.frames.remove()) instanceof Wire.PacksDone);
                game.peer().send(query);
                awaitTick(room, () -> !game.frames.isEmpty(), () -> { });
                assertTrue(Wire.decode(game.frames.remove()) instanceof Wire.Error);
            }
        }
    }

    @Test public void statusCodecBoundsUtf8FieldsAndRejectsMalformedFrames() throws Exception {
        StringBuilder version = new StringBuilder(), name = new StringBuilder("\n\u202e");
        for (int i = 0; i < 80; i++) {
            version.append('v');
            name.appendCodePoint(0x1f409);
        }
        Wire.StatusReply data = new Wire.StatusReply(NONCE, Wire.VERSION, version.toString(), name.toString(),
                Wire.Mode.GROUP, 0, Wire.Phase.DEFEATED, 4, 4, 32, false);
        byte[] reply = Wire.encode(data);
        Wire.StatusReply decoded = (Wire.StatusReply) Wire.decode(reply);
        assertEquals(NONCE, decoded.nonce);
        assertEquals(32, decoded.gameVersion.getBytes(StandardCharsets.UTF_8).length);
        assertEquals(64, decoded.roomName.getBytes(StandardCharsets.UTF_8).length);
        assertEquals(16, decoded.roomName.codePointCount(0, decoded.roomName.length()));
        assertEquals(Wire.Phase.DEFEATED, decoded.phase);
        assertEquals(32, decoded.requiredModCount);
        assertFalse(decoded.p2pAvailable);
        assertInvalid(Arrays.copyOf(reply, Wire.MAX_STATUS_FRAME + 1));
        assertInvalid(Arrays.copyOf(reply, reply.length + 1));
        assertInvalid(Arrays.copyOf(reply, reply.length - 1));
        reply[reply.length - 1] = 2;
        assertInvalid(reply);

        Wire.StatusQuery query = (Wire.StatusQuery) Wire.decode(Wire.encode(new Wire.StatusQuery(NONCE, Integer.MAX_VALUE)));
        assertEquals(NONCE, query.nonce);
        assertEquals(Integer.MAX_VALUE, query.clientProtocolVersion);
    }

    private static void assertStatus(Wire.StatusReply status, int players) {
        assertEquals(NONCE, status.nonce);
        assertEquals(Wire.VERSION, status.protocolVersion);
        assertEquals(GAME_VERSION, status.gameVersion);
        assertEquals("TestRoom", status.roomName);
        assertEquals(Wire.Mode.SPLIT, status.mode);
        assertEquals(1, status.combatMode);
        assertEquals(Wire.Phase.LOBBY, status.phase);
        assertEquals(players, status.playerCount);
        assertEquals(Wire.MAX_PLAYERS, status.maxPlayers);
        assertEquals(0, status.requiredModCount);
        assertTrue(status.p2pAvailable);
    }

    private static void assertInvalid(byte[] frame) {
        try {
            Wire.decode(frame);
            fail("Accepted malformed status frame");
        } catch (IOException expected) { }
    }

    private static URI uri(RoomServer room, boolean webSocket) {
        return URI.create((webSocket ? "ws" : "tcp") + "://127.0.0.1:" + room.address().getPort()
                + (webSocket ? "/spd" : ""));
    }

    private static void awaitTick(RoomServer room, BooleanSupplier done, Runnable tickClient) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TIMEOUT_MS);
        while (!done.getAsBoolean() && System.nanoTime() - deadline < 0) {
            room.tick();
            tickClient.run();
            Thread.sleep(2);
        }
        assertTrue("Room/client did not finish in time", done.getAsBoolean());
    }

    private static final class Frames implements NettyTransport.Listener {
        final BlockingQueue<byte[]> frames = new LinkedBlockingQueue<>();
        final CountDownLatch opened = new CountDownLatch(1);
        final CountDownLatch closed = new CountDownLatch(1);
        private NettyTransport.Peer peer;

        NettyTransport.Peer peer() throws InterruptedException {
            assertTrue("Transport did not open", opened.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
            return peer;
        }

        @Override public void opened(NettyTransport.Peer peer) {
            this.peer = peer;
            opened.countDown();
        }
        @Override public void closed(NettyTransport.Peer peer) { closed.countDown(); }
        @Override public void received(NettyTransport.Peer peer, byte[] bytes) { frames.add(bytes); }
    }
}
