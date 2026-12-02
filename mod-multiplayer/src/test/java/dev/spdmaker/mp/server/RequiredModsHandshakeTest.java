package dev.spdmaker.mp.server;

import dev.spdmaker.mp.LobbyTestFixture;
import dev.spdmaker.mp.RoomRules;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.transport.NettyTransport;
import org.junit.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class RequiredModsHandshakeTest {
    private static final String A = "a".repeat(64), B = "b".repeat(64);
    private static final String GAME_VERSION = "test";

    @Test public void differencesAreCompleteAndFromClientPerspective() {
        Map<String, String> host = Map.of("missing_z", A, "same", A, "changed", A, "missing_a", B);
        Map<String, String> client = Map.of("same", A, "extra_z", A, "extra_a", B, "changed", B);
        Wire.ModMismatch difference = RoomRules.requiredModMismatch(host, client);
        assertEquals(List.of("missing_a", "missing_z"), difference.missing);
        assertEquals(List.of("extra_a", "extra_z"), difference.extra);
        assertEquals(List.of("changed"), difference.changed);
        assertNull(RoomRules.requiredModMismatch(host, Map.copyOf(host)));
    }

    @Test public void localHandshakeChecksProtocolAndModsBeforeSeatsAndChecksResumesAgain() throws IOException {
        LobbyTestFixture.prepareRegistry();
        try (RoomServer server = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false,
                GAME_VERSION, Wire.Mode.SPLIT)) {
            List<Wire.Packet> old = attempt(server, 31, "", Map.of());
            assertEquals(1, old.size());
            assertEquals("Incompatible multiplayer protocol or SPD version", ((Wire.Error) old.get(0)).reason);

            Map<String, String> extra = new java.util.LinkedHashMap<>();
            for (int i = 0; i < 64; i++) extra.put("m" + "x".repeat(61) + i, A);
            List<Wire.Packet> rejected = attempt(server, Wire.VERSION, "", extra);
            assertEquals(1, rejected.size());
            assertEquals(extra.keySet(), new java.util.HashSet<>(((Wire.ModMismatch) rejected.get(0)).extra));

            List<Wire.Packet> accepted = attempt(server, Wire.VERSION, "", Map.of());
            assertEquals(2, accepted.size());
            Wire.Welcome welcome = (Wire.Welcome) accepted.get(0);
            assertEquals(1, welcome.playerId);
            assertEquals(Map.of(), welcome.requiredMods);
            assertTrue(accepted.get(1) instanceof Wire.PacksDone);

            List<Wire.Packet> badResume = attempt(server, Wire.VERSION, welcome.resumeToken, Map.of("extra", B));
            assertEquals(1, badResume.size());
            assertTrue(badResume.get(0) instanceof Wire.ModMismatch);
            List<Wire.Packet> resumed = attempt(server, Wire.VERSION, welcome.resumeToken, Map.of());
            Wire.Welcome same = (Wire.Welcome) resumed.get(0);
            assertEquals(welcome.playerId, same.playerId);
            assertEquals(welcome.resumeToken, same.resumeToken);
            assertTrue(resumed.get(1) instanceof Wire.PacksDone);
        }
    }

    private static List<Wire.Packet> attempt(RoomServer server, int version, String token, Map<String, String> mods)
            throws IOException {
        Client client = new Client();
        try (NettyTransport.Endpoint ignored = server.connectLocal(client)) {
            client.peer.send(Wire.encode(new Wire.Hello(version, GAME_VERSION, "tester", token, 0, "", mods)));
            server.tick();
            if (!client.packets.isEmpty() && client.packets.get(0) instanceof Wire.Welcome) {
                // Enter the Ready stage so closing the link preserves this seat for resume.
                client.peer.send(Wire.encode(new Wire.Ready()));
                List<Wire.Packet> handshake = new ArrayList<>(client.packets);
                server.tick();
                return handshake;
            }
            return client.packets;
        }
    }

    private static final class Client implements RoomServer.LocalListener {
        final List<Wire.Packet> packets = new ArrayList<>();
        NettyTransport.Peer peer;

        @Override public void opened(NettyTransport.Peer peer) { this.peer = peer; }
        @Override public void closed(NettyTransport.Peer peer) { }
        @Override public void received(NettyTransport.Peer peer, byte[] payload) { receivedLocalPacket(peer, payload); }
        @Override public boolean receivedLocalPacket(NettyTransport.Peer peer, byte[] payload) {
            try {
                return packets.add(Wire.decode(payload));
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        }
        @Override public boolean receivedSnapshot(NettyTransport.Peer peer, Wire.Snapshot snapshot) { return true; }
        @Override public boolean receivedMirror(NettyTransport.Peer peer, LocalMirror mirror) { return true; }
    }
}
