package dev.spdmaker.mp.discovery;

import dev.spdmaker.mp.discovery.MainlineDhtClient.Node;
import dev.spdmaker.mp.discovery.ServerListing.NatHint;
import dev.spdmaker.mp.discovery.ServerListing.Transport;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.transport.nat.AddressGuard;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public final class MainlineDhtCodecTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void isolatesSwarmsAndUsesReadOnlyAndExplicitPort() throws Exception {
        byte[] id = new byte[20];
        byte[] tx = {3, 7};
        byte[] token = {5, 9};
        MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
        byte[] tcp = sha1.digest("spd-maker-mp-v1:tcp".getBytes(StandardCharsets.US_ASCII));
        byte[] ws = sha1.digest("spd-maker-mp-v1:ws".getBytes(StandardCharsets.US_ASCII));
        assertArrayEquals(tcp, MainlineDhtClient.infoHash(Transport.TCP));
        assertArrayEquals(ws, MainlineDhtClient.infoHash(Transport.WS));
        assertFalse(Arrays.equals(tcp, ws));
        byte[] bytes = MainlineDhtClient.getPeersRequest(tx, id, tcp, null);
        Map<?, ?> get = (Map<?, ?>) Bencode.decode(bytes);
        assertArrayEquals(tx, (byte[]) get.get("t"));
        assertEquals(1L, get.get("ro"));
        assertEquals("get_peers", text(get.get("q")));
        Map<?, ?> args = args(get);
        assertArrayEquals(id, (byte[]) args.get("id"));
        assertArrayEquals(tcp, (byte[]) args.get("info_hash"));
        Map<?, ?> announce = (Map<?, ?>) Bencode.decode(MainlineDhtClient.announceRequest(tx, id, ws, token, 8766));
        assertEquals(1L, announce.get("ro"));
        assertEquals("announce_peer", text(announce.get("q")));
        assertEquals(0L, args(announce).get("implied_port"));
        assertEquals(8766L, args(announce).get("port"));
        assertArrayEquals(token, (byte[]) args(announce).get("token"));
        assertArrayEquals(ws, (byte[]) args(announce).get("info_hash"));
    }

    @Test
    public void filtersCompactPeersAndRejectsUnmatchedTransaction() throws Exception {
        byte[] tx = {3, 7};
        InetSocketAddress public4 = new InetSocketAddress("1.2.3.4", 8766);
        InetSocketAddress public6 = new InetSocketAddress("2001:4860::1234", 8766);
        InetSocketAddress private4 = new InetSocketAddress("127.0.0.1", 8766);
        byte[] id = new byte[20];
        byte[] records = ByteBuffer.allocate(26 * 2).put(id).put(compact(public4)).put(id).put(compact(private4)).array();
        byte[] encoded = response(tx, id, new byte[]{1}, records,
                Arrays.asList(compact(public4), compact(public6), compact(private4), new byte[7]));
        MainlineDhtClient.Response parsed = MainlineDhtClient.decodeResponse(encoded, encoded.length, tx, new AddressGuard());
        assertNotNull(parsed);
        assertEquals(Arrays.asList(public4, public6), parsed.peers);
        assertEquals(1, parsed.nodes.size());
        assertEquals(public4, parsed.nodes.get(0).address);
        assertNull(MainlineDhtClient.decodeResponse(encoded, encoded.length, new byte[]{0, 0}, new AddressGuard()));
    }

    @Test
    public void iterativeLookupChecksSourceAndTransactionAndNeverAnswersQueries() throws Exception {
        try (DatagramSocket seed = loopbackSocket(); DatagramSocket learned = loopbackSocket();
             DatagramSocket stranger = loopbackSocket(); DatagramSocket client = loopbackSocket()) {
            byte[] seedId = new byte[20];
            seedId[0] = 1;
            byte[] learnedId = new byte[20];
            learnedId[0] = 2;
            InetSocketAddress seedAddress = local(seed);
            InetSocketAddress learnedAddress = local(learned);
            InetSocketAddress peer = new InetSocketAddress("1.2.3.4", 8766);
            InetSocketAddress bogus = new InetSocketAddress("1.2.3.5", 8766);
            byte[] nodes = ByteBuffer.allocate(26).put(learnedId).put(compact(learnedAddress)).array();
            FutureTask<Void> fixture = start(() -> {
                DatagramPacket getPacket = recv(seed);
                InetSocketAddress source = (InetSocketAddress) getPacket.getSocketAddress();
                Map<?, ?> get = message(getPacket);
                byte[] tx = (byte[]) get.get("t");
                assertEquals(1L, get.get("ro"));
                MainlineDhtClient.send(stranger, source, response(tx, seedId, null, null,
                        Collections.singletonList(compact(bogus))));
                byte[] wrongTx = tx.clone();
                wrongTx[0] ^= 1;
                MainlineDhtClient.send(seed, source, response(wrongTx, seedId, null, null,
                        Collections.singletonList(compact(bogus))));
                Map<String, Object> ping = new HashMap<>();
                ping.put("y", "q");
                ping.put("q", "ping");
                ping.put("t", tx);
                ping.put("a", Collections.singletonMap("id", seedId));
                MainlineDhtClient.send(seed, source, Bencode.encode(ping));
                MainlineDhtClient.send(seed, source, response(tx, seedId, null, nodes, null));
                DatagramPacket walk = recv(learned);
                assertEquals(source, walk.getSocketAddress());
                MainlineDhtClient.send(learned, source, response((byte[]) message(walk).get("t"), learnedId,
                        null, null, Collections.singletonList(compact(peer))));
                seed.setSoTimeout(100);
                assertThrows(SocketTimeoutException.class, () -> recv(seed));
                return null;
            });
            List<InetSocketAddress> peers = new ArrayList<>();
            MainlineDhtClient dht = new MainlineDhtClient(allowLocal(), Collections.singletonList(seedAddress));
            List<Node> good = dht.discover(client, Transport.TCP, Collections.emptyList(), peers::add);
            fixture.get(3, TimeUnit.SECONDS);
            assertEquals(Collections.singletonList(peer), peers);
            assertEquals(2, good.size());
            assertArrayEquals(seedId, good.get(0).id);
            assertArrayEquals(learnedId, good.get(1).id);
        }
    }

    @Test
    public void publishGetsTokenAndUsesTheConfiguredGamePort() throws Exception {
        try (DatagramSocket seed = loopbackSocket(); DatagramSocket client = loopbackSocket()) {
            byte[] seedId = new byte[20];
            byte[] token = {4, 7, 2};
            long now = TimeUnit.MILLISECONDS.toSeconds(System.currentTimeMillis());
            FutureTask<Void> fixture = start(() -> {
                DatagramPacket get = recv(seed);
                Map<?, ?> request = message(get);
                MainlineDhtClient.send(seed, (InetSocketAddress) get.getSocketAddress(),
                        response((byte[]) request.get("t"), seedId, token, null, null));
                DatagramPacket out = recv(seed);
                assertEquals(get.getSocketAddress(), out.getSocketAddress());
                Map<?, ?> announce = message(out);
                assertEquals("announce_peer", text(announce.get("q")));
                assertEquals(1L, announce.get("ro"));
                assertEquals(0L, args(announce).get("implied_port"));
                assertEquals(8766L, args(announce).get("port"));
                assertArrayEquals(token, (byte[]) args(announce).get("token"));
                assertArrayEquals(MainlineDhtClient.infoHash(Transport.WS), (byte[]) args(announce).get("info_hash"));
                return null;
            });
            MainlineDhtClient dht = new MainlineDhtClient(allowLocal(), Collections.emptyList());
            List<Node> good = dht.publish(client, Transport.WS, Collections.singletonList(new Node(seedId, local(seed), now)),
                    8766, false);
            fixture.get(3, TimeUnit.SECONDS);
            assertEquals(1, good.size());
            assertTrue(good.get(0).lastSeen >= now);
        }
    }

    @Test
    public void goodNodeCacheKeepsOnlyRecentValidatedUniqueEndpoints() {
        MainlineDhtClient dht = new MainlineDhtClient(new AddressGuard(), Collections.emptyList());
        long now = TimeUnit.MILLISECONDS.toSeconds(System.currentTimeMillis());
        List<Node> candidates = new ArrayList<>();
        for (int i = 0; i < 128; i++) {
            candidates.add(new Node(new byte[20], new InetSocketAddress("1.2.3." + (i + 1), 8766), now - i));
        }
        byte[] mostRecentId = {1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
        InetSocketAddress refreshed = candidates.get(127).address;
        candidates.add(new Node(mostRecentId, refreshed, now));
        candidates.add(new Node(new byte[20], new InetSocketAddress("127.0.0.1", 8766), now));
        candidates.add(new Node(new byte[20], new InetSocketAddress("1.2.3.240", 8766), now + 120));
        candidates.add(new Node(new byte[20], new InetSocketAddress("1.2.3.241", 8766), now - TimeUnit.DAYS.toSeconds(8)));
        List<Node> good = dht.goodNodes(candidates);
        assertEquals(120, good.size());
        assertTrue(good.stream().allMatch(node -> candidates.subList(0, 128).stream()
                .anyMatch(candidate -> candidate.address.equals(node.address))));
        assertEquals(1L, good.stream().filter(node -> node.address.equals(refreshed) && node.lastSeen == now
                && Arrays.equals(node.id, mostRecentId)).count());
        assertTrue(dht.goodNodes(candidates.subList(129, 132)).isEmpty());
    }

    @Test
    public void stoppingDiscoveryClosesItsSocketsWithoutStoppingEligiblePublication() throws Exception {
        try (DatagramSocket seed = loopbackSocket();
             BtDiscoveryProvider provider = new BtDiscoveryProvider(new DiscoveryCache(temporary.getRoot()),
                     allowLocal(), Collections.emptyList(), Collections.singletonList(local(seed)))) {
            provider.startPublish(new PublishSpec("room", listing(NatHint.DIRECT), true, false, false, false));
            provider.updatePublish(new PublishSpec("room", listing(NatHint.FRP), true, true, false, false));
            seed.setSoTimeout(100);
            assertThrows(SocketTimeoutException.class, () -> recv(seed));
            seed.setSoTimeout(2500);

            AtomicInteger emitted = new AtomicInteger();
            provider.startDiscovery(ignored -> emitted.incrementAndGet());
            DatagramPacket firstBrowse = recv(seed);
            DatagramPacket secondBrowse = recv(seed);
            provider.startPublish(new PublishSpec("room", listing(NatHint.DIRECT), true, true, false, false));
            DatagramPacket publish = recv(seed);
            assertNotEquals(firstBrowse.getSocketAddress(), publish.getSocketAddress());
            assertNotEquals(secondBrowse.getSocketAddress(), publish.getSocketAddress());
            provider.stopDiscovery();

            byte[] id = new byte[20];
            byte[] token = {99};
            InetSocketAddress peer = new InetSocketAddress("1.2.3.4", 8766);
            for (DatagramPacket request : Arrays.asList(firstBrowse, secondBrowse, publish)) {
                MainlineDhtClient.send(seed, (InetSocketAddress) request.getSocketAddress(),
                        response((byte[]) message(request).get("t"), id, token, null,
                                Collections.singletonList(compact(peer))));
            }
            DatagramPacket announce = recv(seed);
            assertEquals(publish.getSocketAddress(), announce.getSocketAddress());
            assertEquals("announce_peer", text(message(announce).get("q")));
            assertEquals(8766L, args(message(announce)).get("port"));
            assertEquals(0, emitted.get());
        }
    }

    private static ServerListing listing(NatHint hint) {
        return new ServerListing("test", "1.2.3.4", 8766, Transport.TCP, null, hint, "", 0, Wire.Mode.GROUP,
                0, Wire.Phase.LOBBY, 0, Wire.MAX_PLAYERS, 0, 0, 0);
    }

    static byte[] response(byte[] tx, byte[] id, byte[] token, byte[] nodes, List<byte[]> values) {
        Map<String, Object> args = new HashMap<>();
        args.put("id", id);
        if (token != null) args.put("token", token);
        if (nodes != null) args.put("nodes", nodes);
        if (values != null) args.put("values", values);
        Map<String, Object> packet = new HashMap<>();
        packet.put("r", args);
        packet.put("t", tx);
        packet.put("y", "r");
        return Bencode.encode(packet);
    }

    static byte[] compact(InetSocketAddress address) {
        byte[] ip = address.getAddress().getAddress();
        return ByteBuffer.allocate(ip.length + 2).put(ip).putShort((short) address.getPort()).array();
    }

    private static String text(Object bytes) {
        return new String((byte[]) bytes, StandardCharsets.US_ASCII);
    }

    private static Map<?, ?> args(Map<?, ?> message) {
        return (Map<?, ?>) message.get("a");
    }

    private static Map<?, ?> message(DatagramPacket packet) {
        return (Map<?, ?>) Bencode.decode(packet.getData(), packet.getOffset(), packet.getLength());
    }

    static DatagramSocket loopbackSocket() throws Exception {
        DatagramSocket socket = new DatagramSocket(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0));
        socket.setSoTimeout(2500);
        return socket;
    }

    static InetSocketAddress local(DatagramSocket socket) {
        return (InetSocketAddress) socket.getLocalSocketAddress();
    }

    static DatagramPacket recv(DatagramSocket socket) throws Exception {
        DatagramPacket packet = new DatagramPacket(new byte[4096], 4096);
        socket.receive(packet);
        return packet;
    }

    static FutureTask<Void> start(java.util.concurrent.Callable<Void> fixture) {
        FutureTask<Void> task = new FutureTask<>(fixture);
        Thread worker = new Thread(task, "BT-fixture");
        worker.setDaemon(true);
        worker.start();
        return task;
    }

    static AddressGuard allowLocal() {
        return new AddressGuard() {
            @Override public boolean allowsInfrastructure(InetSocketAddress address) {
                return address.getAddress().isLoopbackAddress() || super.allowsInfrastructure(address);
            }

            @Override public boolean allows(InetSocketAddress address, boolean lan) {
                return address.getAddress().isLoopbackAddress() || super.allows(address, lan);
            }
        };
    }
}
