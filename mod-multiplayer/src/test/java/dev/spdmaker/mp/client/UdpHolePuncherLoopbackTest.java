package dev.spdmaker.mp.client;

import dev.spdmaker.mp.LobbyTestFixture;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.server.RoomServer;
import dev.spdmaker.mp.transport.NettyTransport;
import dev.spdmaker.mp.transport.kcp.UdpKcpTransport;
import dev.spdmaker.mp.transport.nat.AddressGuard;
import dev.spdmaker.mp.transport.nat.Candidate;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import org.junit.Test;

import static org.junit.Assert.*;

/** In-memory signaling, real SPDP/UDP/KCP, and real lobby protocol; no game or GL. */
public final class UdpHolePuncherLoopbackTest {
    private static final URI TARGET = URI.create("p2p://"
            + "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
    private static final InetSocketAddress LOOPBACK = new InetSocketAddress("127.0.0.1", 0);

    @Test public void punchesJoinsAndReceivesLobbyChat() throws Exception {
        LobbyTestFixture.prepareRegistry();
        AddressGuard guard = new AddressGuard() {
            @Override public boolean allows(InetSocketAddress address, boolean lan) {
                return lan && address != null && !address.isUnresolved()
                        && address.getPort() > 0 && address.getAddress().isLoopbackAddress();
            }
        };
        String version = "4.0.2";
        try (RoomServer server = RoomServer.listen(LOOPBACK, false, version, Wire.Mode.GROUP)) {
            UdpKcpTransport host = UdpKcpTransport.bind(LOOPBACK, Wire.MAX_FRAME, server, guard);
            boolean attached = false;
            try {
                server.attachP2pEndpoint(host);
                attached = true;
                RoomClient.Dialer dialer = (listener, stage) -> {
                    UdpKcpTransport guest = UdpKcpTransport.bind(LOOPBACK, Wire.MAX_FRAME, listener, guard);
                    boolean connected = false;
                    try {
                        SecureRandom random = new SecureRandom();
                        byte[] nonce = new byte[16];
                        random.nextBytes(nonce);
                        int conv = random.nextInt();
                        Candidate toHost = new Candidate(Candidate.Type.LAN, host.address());
                        Candidate toGuest = new Candidate(Candidate.Type.LAN, guest.address());
                        stage.accept("Punching NAT…");
                        CompletableFuture<NettyTransport.Peer> hostPunch =
                                host.punch(nonce, conv, Collections.singletonList(toGuest), false);
                        guest.punch(nonce, conv, Collections.singletonList(toHost), true).get(5, TimeUnit.SECONDS);
                        hostPunch.get(1, TimeUnit.SECONDS);
                        stage.accept("Connected via P2P");
                        connected = true;
                        return guest;
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IOException("Loopback punch interrupted", e);
                    } catch (ExecutionException | TimeoutException e) {
                        throw new IOException("Loopback punch failed", e);
                    } finally {
                        if (!connected) guest.close();
                    }
                };
                try (RoomClient client = new RoomClient(TARGET, version, "Guest", 0, null, dialer)) {
                    until(server, client, client::joined);
                    assertTrue(client.inLobby());
                    assertEquals("Lobby", client.status());
                    String text = "Hello over UDP";
                    client.chat(text);
                    until(server, client, () -> client.messages().stream().anyMatch(message ->
                            message.playerId == client.playerId() && "Guest".equals(message.name)
                                    && text.equals(message.text)));
                }
            } finally {
                if (!attached) host.close();
            }
        }
    }

    private static void until(RoomServer server, RoomClient client, BooleanSupplier condition)
            throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(7);
        while (!condition.getAsBoolean() && !client.stopped() && System.nanoTime() < end) {
            server.tick();
            client.tick();
            Thread.sleep(5);
        }
        if (client.protocolFailure() != null) throw new AssertionError("Room protocol failed", client.protocolFailure());
        assertTrue(client.status(), condition.getAsBoolean());
    }
}
