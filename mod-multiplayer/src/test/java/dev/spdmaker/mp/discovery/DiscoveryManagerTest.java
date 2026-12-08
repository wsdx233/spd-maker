package dev.spdmaker.mp.discovery;

import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.transport.NettyTransport;
import dev.spdmaker.mp.transport.nat.AddressGuard;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import static dev.spdmaker.mp.discovery.MainlineDhtCodecTest.*;
import static org.junit.Assert.*;

public class DiscoveryManagerTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();
    private static final InetSocketAddress LOOPBACK = new InetSocketAddress("127.0.0.1", 0);
    private static final String ALIAS = "fixture.invalid";
    private static final int NETWORK_SOURCES = ServerListing.NOSTR | ServerListing.DHT | ServerListing.TRACKER;
    private static final Wire.StatusReply ROOM = new Wire.StatusReply(0, Wire.VERSION, "4.0.3", "Verified room",
            Wire.Mode.SPLIT, 1, Wire.Phase.PLAYING, 2, Wire.MAX_PLAYERS, 1, false);

    @Test(timeout = 12000) public void cacheThenSignedRelayAndMockDhtTrackerMergeAroundPinnedProbe() throws Exception {
        InetAddress ip = LOOPBACK.getAddress();
        AddressGuard guard = new AddressGuard() {
            @Override public boolean allows(InetSocketAddress socket, boolean lan) { return ip.equals(socket.getAddress()); }
            @Override public boolean allowsInfrastructure(InetSocketAddress socket) { return ip.equals(socket.getAddress()); }
            @Override protected InetAddress[] lookup(String host) throws IOException {
                if (host.equals(ALIAS) || host.equals("127.0.0.1")) return new InetAddress[] {ip};
                throw new IOException("No external DNS in tests");
            }
        };
        AtomicInteger probes = new AtomicInteger(), failedProbes = new AtomicInteger(), excessProbes = new AtomicInteger();
        java.io.File directory = tmp.newFolder();
        DiscoveryCache cache = new DiscoveryCache(directory);
        BlockingQueue<List<ServerListing>> views = new LinkedBlockingQueue<>();
        byte[] hostSecret = Secp256k1Schnorr.generateSecret(), p2pSecret = Secp256k1Schnorr.generateSecret();
        try (NettyTransport.Endpoint good = probeListener(probes, true);
             NettyTransport.Endpoint bad = probeListener(failedProbes, false);
             NettyTransport.Endpoint excess = probeListener(excessProbes, true);
             DatagramSocket dht = loopbackSocket(); DatagramSocket tracker = loopbackSocket();
             NostrDiscoveryProviderTest.MockRelay relay = new NostrDiscoveryProviderTest.MockRelay(false)) {
            URI trackerUri = URI.create("udp://127.0.0.1:" + tracker.getLocalPort());
            ServerListing cached = direct("127.0.0.1", good.address().getPort(), null, 0).verified(ROOM, 15);
            ServerListing stale = direct("127.0.0.1", bad.address().getPort(), null, 0).verified(ROOM, 18);
            cache.saveServers(Arrays.asList(cached, stale));
            try (DiscoveryManager manager = new DiscoveryManager(cache, guard,
                    () -> new NostrDiscoveryProvider(Collections.singletonList(relay.endpoint()), Secp256k1Schnorr.generateSecret(), guard),
                    () -> new BtDiscoveryProvider(cache, guard, Collections.singletonList(trackerUri), Collections.singletonList(local(dht))));
                 NostrDiscoveryProvider host = new NostrDiscoveryProvider(Collections.singletonList(relay.endpoint()), hostSecret, guard);
                 NostrDiscoveryProvider p2pHost = new NostrDiscoveryProvider(Collections.singletonList(relay.endpoint()), p2pSecret, guard)) {
                manager.startDiscovery(views::add);
                List<ServerListing> initial = views.poll(2, TimeUnit.SECONDS);
                assertNotNull(initial);
                assertEquals(2, initial.size());
                for (ServerListing listing : initial) assertEquals(ServerListing.VerifyState.CACHED, listing.verifyState);
                assertFalse("Immediate refresh bypassed the cooldown", manager.refresh());
                await(views, rows -> rows.size() == 1 && rows.get(0).verifyState == ServerListing.VerifyState.VERIFIED);
                assertEquals(1, failedProbes.get()); // wrong nonce is not a verified reply

                FutureTask<Void> dhtFixture = start(() -> {
                    for (int i = 0; i < 2; i++) {
                        DatagramPacket query = recv(dht);
                        Map<?, ?> message = (Map<?, ?>) Bencode.decode(query.getData(), query.getOffset(), query.getLength());
                        assertEquals(1L, message.get("ro"));
                        Map<?, ?> arguments = (Map<?, ?>) message.get("a");
                        boolean tcp = Arrays.equals(MainlineDhtClient.infoHash(ServerListing.Transport.TCP),
                                (byte[]) arguments.get("info_hash"));
                        send(dht, query, response((byte[]) message.get("t"), new byte[20], null, null,
                                tcp ? Arrays.asList(compact(good.address()), compact(excess.address())) : null));
                    }
                    return null;
                });
                FutureTask<Void> trackerFixture = start(() -> {
                    DatagramPacket connect = recv(tracker);
                    send(tracker, connect, UdpTrackerCodecTest.connectResponse(ByteBuffer.wrap(connect.getData()).getInt(12), 1));
                    for (int i = 0; i < 2; i++) {
                        DatagramPacket announce = recv(tracker);
                        int tx = ByteBuffer.wrap(announce.getData()).getInt(12);
                        send(tracker, announce, i == 0 ? UdpTrackerCodecTest.announce(tx, 120, good.address())
                                : UdpTrackerCodecTest.announce(tx, 120));
                    }
                    return null;
                });
                relay.await(message -> message.is("REQ", "rooms"));
                host.startPublish(new PublishSpec("room", direct(ALIAS, good.address().getPort(), host.publicKey(), 0),
                        false, false, false, false));
                ServerListing p2p = new ServerListing("UDP room", "", 0, ServerListing.Transport.P2P_KCP,
                        p2pHost.publicKey(), ServerListing.NatHint.P2P_CONE, "4.0.3", Wire.VERSION,
                        Wire.Mode.GROUP, 0, Wire.Phase.LOBBY, 1, Wire.MAX_PLAYERS, 0, epoch(), 0);
                p2pHost.startPublish(new PublishSpec("p2p", p2p, false, false, false, false));
                List<ServerListing> all = await(views, rows -> rows.size() == 2
                        && (rows.get(0).sources & NETWORK_SOURCES) == NETWORK_SOURCES);
                assertEquals("Verified room", all.get(0).name);
                assertEquals(2, all.get(0).playerCount);
                assertEquals(host.publicKey(), all.get(0).hostPubkey);
                assertEquals(p2p.endpoint(), all.get(1).endpoint());
                assertEquals(1, probes.get());
                assertEquals(0, excessProbes.get()); // third port on the same IP is forbidden
                dhtFixture.get(2, TimeUnit.SECONDS);
                trackerFixture.get(2, TimeUnit.SECONDS);

                p2pHost.stopPublish();
                List<ServerListing> online = await(views, rows -> rows.size() == 1 && host.publicKey().equals(rows.get(0).id));
                manager.block(online.get(0));
                await(views, List::isEmpty);
                DiscoveryCache nextOpen = new DiscoveryCache(directory);
                assertTrue(nextOpen.blocked(host.publicKey()));
                assertTrue(nextOpen.blocked(ALIAS));
                assertTrue(nextOpen.blocked("127.0.0.1"));
            }
        }
    }

    @Test public void identityAndBothDiskCachesSurviveReopen() throws Exception {
        java.io.File directory = tmp.newFolder();
        DiscoveryCache first = new DiscoveryCache(directory), reopened = new DiscoveryCache(directory);
        assertArrayEquals(first.identity(), reopened.identity());
        byte[] id = new byte[20];
        id[19] = 4;
        first.saveDhtNodes(Collections.singletonList(new MainlineDhtClient.Node(id,
                new InetSocketAddress("1.2.3.4", 6881), epoch())));
        List<MainlineDhtClient.Node> restored = reopened.loadDhtNodes();
        assertEquals(1, restored.size());
        assertArrayEquals(id, restored.get(0).id);
        assertEquals(6881, restored.get(0).address.getPort());
        first.saveServers(Collections.singletonList(direct("2606:4700::1", 8766, null, 0).verified(ROOM, 12)));
        List<ServerListing> listings = reopened.loadServers();
        assertEquals(1, listings.size());
        assertEquals(URI.create("tcp://[2606:4700::1]:8766"), listings.get(0).endpoint());
        assertEquals(ServerListing.VerifyState.CACHED, listings.get(0).verifyState);
    }

    private static NettyTransport.Endpoint probeListener(AtomicInteger count, boolean valid) throws IOException {
        return NettyTransport.listen(LOOPBACK, false, Wire.MAX_FRAME, new NettyTransport.Listener() {
            @Override public void opened(NettyTransport.Peer peer) { }
            @Override public void closed(NettyTransport.Peer peer) { }
            @Override public void received(NettyTransport.Peer peer, byte[] payload) {
                try {
                    Wire.StatusQuery query = (Wire.StatusQuery) Wire.decode(payload);
                    count.incrementAndGet();
                    peer.sendAndClose(Wire.encodeStatusReply(ROOM, query.nonce + (valid ? 0 : 1)));
                } catch (IOException | ClassCastException e) { peer.close(); }
            }
        });
    }

    private static ServerListing direct(String host, int port, String key, int sources) {
        return new ServerListing("Unconfirmed name", host, port, ServerListing.Transport.TCP, key,
                ServerListing.NatHint.DIRECT, "4.0.3", Wire.VERSION, Wire.Mode.GROUP, 0, Wire.Phase.LOBBY,
                0, Wire.MAX_PLAYERS, 0, epoch(), sources);
    }

    private static List<ServerListing> await(BlockingQueue<List<ServerListing>> views, Predicate<List<ServerListing>> match)
            throws InterruptedException {
        long timeout = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        for (long left; (left = timeout - System.nanoTime()) > 0;) {
            List<ServerListing> frame = views.poll(left, TimeUnit.NANOSECONDS);
            if (frame != null && match.test(frame)) return frame;
        }
        throw new AssertionError("Discovery did not reach the expected snapshot");
    }

    private static void send(DatagramSocket socket, DatagramPacket to, byte[] bytes) throws IOException {
        socket.send(new DatagramPacket(bytes, bytes.length, to.getSocketAddress()));
    }

    private static long epoch() { return System.currentTimeMillis() / 1000; }
}
