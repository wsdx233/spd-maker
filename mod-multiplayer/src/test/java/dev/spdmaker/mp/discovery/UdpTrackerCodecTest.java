package dev.spdmaker.mp.discovery;

import dev.spdmaker.mp.discovery.ServerListing.Transport;
import dev.spdmaker.mp.transport.nat.AddressGuard;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static dev.spdmaker.mp.discovery.MainlineDhtCodecTest.*;
import static org.junit.Assert.*;

public final class UdpTrackerCodecTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void encodesConnectAndAnnounceWithExplicitPortsAndNoIpOverride() {
        ByteBuffer connect = ByteBuffer.wrap(UdpTrackerClient.connectRequest(123));
        assertEquals(16, connect.remaining());
        assertEquals(0x41727101980L, connect.getLong());
        assertEquals(0, connect.getInt());
        assertEquals(123, connect.getInt());
        byte[] hash = MainlineDhtClient.infoHash(Transport.TCP);
        byte[] id = new byte[20];
        Arrays.fill(id, (byte) 0x5a);
        ByteBuffer browse = ByteBuffer.wrap(UdpTrackerClient.announceRequest(31, 32, hash, id, 33, 0));
        assertEquals(98, browse.remaining());
        assertEquals(31, browse.getLong());
        assertEquals(1, browse.getInt());
        assertEquals(32, browse.getInt());
        byte[] out = new byte[20];
        browse.get(out);
        assertArrayEquals(hash, out);
        browse.get(out);
        assertArrayEquals(id, out);
        assertEquals(0, browse.getLong()); // downloaded
        assertEquals(1, browse.getLong()); // left
        assertEquals(0, browse.getLong()); // uploaded
        assertEquals(0, browse.getInt()); // event
        assertEquals(0, browse.getInt()); // inferred IP
        assertEquals(33, browse.getInt());
        assertTrue(browse.getInt() > 0);
        assertEquals(0, browse.getShort());
        ByteBuffer publish = ByteBuffer.wrap(UdpTrackerClient.announceRequest(31, 32, hash, id, 33, 62000));
        assertEquals(0, publish.getInt(92));
        assertEquals(62000, publish.getShort(96) & 65535);
    }

    @Test
    public void parsesCompactPeersForTrackerAddressFamilyAndFiltersUnsafeAddresses() {
        int tx = 25;
        InetSocketAddress public4 = new InetSocketAddress("1.2.3.4", 65535);
        InetSocketAddress public6 = new InetSocketAddress("2001:4860::1234", 8766);
        InetSocketAddress private4 = new InetSocketAddress("10.1.2.3", 4321);
        InetSocketAddress lowPort = new InetSocketAddress("1.2.3.4", 443);
        byte[] v4 = announce(tx, 120, public4, private4, lowPort);
        byte[] v6 = announce(tx, 8, public6);
        AddressGuard guard = new AddressGuard();
        UdpTrackerClient.AnnounceResponse ipv4 = UdpTrackerClient.decodeAnnounce(ByteBuffer.wrap(v4), tx, 4, guard);
        UdpTrackerClient.AnnounceResponse ipv6 = UdpTrackerClient.decodeAnnounce(ByteBuffer.wrap(v6), tx, 16, guard);
        assertEquals(Collections.singletonList(public4), ipv4.peers);
        assertEquals(120, ipv4.intervalSeconds);
        assertEquals(Collections.singletonList(public6), ipv6.peers);
        assertNull(UdpTrackerClient.decodeAnnounce(ByteBuffer.wrap(v4), tx + 1, 4, guard));
        assertNull(UdpTrackerClient.decodeAnnounce(ByteBuffer.wrap(Arrays.copyOf(v4, v4.length - 1)), tx, 4, guard));
        assertNull(UdpTrackerClient.decodeAnnounce(ByteBuffer.wrap(new byte[19]), tx, 4, guard));
    }

    @Test
    public void loopbackChecksSourceAndTransactionAndPreservesTrackerIntervalAcrossRefresh() throws Exception {
        try (DatagramSocket tracker = loopbackSocket(); DatagramSocket stranger = loopbackSocket();
             DatagramSocket client = loopbackSocket()) {
            InetSocketAddress first = new InetSocketAddress("1.2.3.4", 8766);
            InetSocketAddress second = new InetSocketAddress("1.2.3.4", 8767);
            InetSocketAddress bogus = new InetSocketAddress("1.2.3.5", 8768);
            long connectionId = 0xfedcba9876543210L;
            FutureTask<Void> fixture = start(() -> {
                DatagramPacket request = recv(tracker);
                InetSocketAddress source = (InetSocketAddress) request.getSocketAddress();
                int connectTx = ByteBuffer.wrap(request.getData()).getInt(12);
                MainlineDhtClient.send(stranger, source, connectResponse(connectTx, 1));
                MainlineDhtClient.send(tracker, source, connectResponse(connectTx ^ 1, 2));
                MainlineDhtClient.send(tracker, source, connectResponse(connectTx, connectionId));
                for (Transport expected : Arrays.asList(Transport.TCP, Transport.WS)) {
                    request = recv(tracker);
                    assertEquals(source, request.getSocketAddress());
                    ByteBuffer announce = ByteBuffer.wrap(request.getData(), 0, request.getLength());
                    assertEquals(connectionId, announce.getLong());
                    assertEquals(1, announce.getInt());
                    int tx = announce.getInt();
                    byte[] hash = new byte[20];
                    announce.get(hash);
                    assertArrayEquals(MainlineDhtClient.infoHash(expected), hash);
                    assertEquals(0, announce.getShort(96));
                    MainlineDhtClient.send(stranger, source, announce(tx, 1, bogus));
                    MainlineDhtClient.send(tracker, source, announce(tx ^ 1, 1, bogus));
                    MainlineDhtClient.send(tracker, source,
                            announce(tx, expected == Transport.TCP ? 90 : 1, expected == Transport.TCP ? first : second));
                }
                return null;
            });
            URI endpoint = URI.create("udp://127.0.0.1:" + tracker.getLocalPort() + "/announce");
            UdpTrackerClient udp = new UdpTrackerClient(allowLocal());
            List<String> seen = new ArrayList<>();
            udp.discover(client, endpoint, (transport, addr) -> seen.add(transport + ":" + addr.getPort()));
            fixture.get(3, TimeUnit.SECONDS);
            assertEquals(Arrays.asList("TCP:8766", "WS:8767"), seen);
            try (DatagramSocket refreshed = loopbackSocket()) {
                udp.discover(refreshed, endpoint.resolve("/another-path"),
                        (transport, address) -> fail("Refresh bypassed cooldown"));
                assertTrue(udp.publish(refreshed, endpoint, Transport.WS, 8766, false) > 85000);
                tracker.setSoTimeout(100);
                assertThrows(SocketTimeoutException.class, () -> recv(tracker));
            }
        }
    }

    @Test
    public void loopbackPublishAdvertisesPublicPortAndAppliesMinimumRefresh() throws Exception {
        try (DatagramSocket tracker = loopbackSocket(); DatagramSocket client = loopbackSocket()) {
            long connectionId = 25;
            FutureTask<Void> fixture = start(() -> {
                DatagramPacket request = recv(tracker);
                InetSocketAddress source = (InetSocketAddress) request.getSocketAddress();
                MainlineDhtClient.send(tracker, source, connectResponse(ByteBuffer.wrap(request.getData()).getInt(12),
                        connectionId));
                request = recv(tracker);
                ByteBuffer data = ByteBuffer.wrap(request.getData(), 0, request.getLength());
                assertEquals(connectionId, data.getLong());
                assertEquals(1, data.getInt());
                assertEquals(62000, data.getShort(96) & 65535);
                MainlineDhtClient.send(tracker, source, announce(data.getInt(), 1));
                return null;
            });
            URI endpoint = URI.create("udp://127.0.0.1:" + tracker.getLocalPort() + "/announce");
            UdpTrackerClient udp = new UdpTrackerClient(allowLocal());
            assertEquals(900000L, udp.publish(client, endpoint, Transport.WS, 62000, false));
            fixture.get(3, TimeUnit.SECONDS);
            long next = udp.publish(client, endpoint, Transport.WS, 62000, false);
            assertTrue(next > 55000 && next <= 60000);
        }
    }

    @Test
    public void providerEmitsUnnamedUnverifiedTrackerListing() throws Exception {
        try (DatagramSocket tracker = loopbackSocket()) {
            URI endpoint = URI.create("udp://127.0.0.1:" + tracker.getLocalPort() + "/announce");
            try (BtDiscoveryProvider provider = new BtDiscoveryProvider(new DiscoveryCache(temporary.getRoot()),
                    allowLocal(), Collections.singletonList(endpoint), Collections.emptyList())) {
                BlockingQueue<ServerListing> listings = new LinkedBlockingQueue<>();
                provider.startDiscovery(listings::add);
                DatagramPacket connect = recv(tracker);
                InetSocketAddress client = (InetSocketAddress) connect.getSocketAddress();
                MainlineDhtClient.send(tracker, client, connectResponse(ByteBuffer.wrap(connect.getData()).getInt(12), 7));
                DatagramPacket query = recv(tracker);
                MainlineDhtClient.send(tracker, client, announce(ByteBuffer.wrap(query.getData()).getInt(12), 60,
                        new InetSocketAddress("1.2.3.4", 8766)));
                ServerListing listing = listings.poll(3, TimeUnit.SECONDS);
                assertNotNull(listing);
                assertEquals("", listing.name);
                assertEquals("1.2.3.4", listing.host);
                assertEquals(8766, listing.port);
                assertEquals(Transport.TCP, listing.transport);
                assertEquals(ServerListing.VerifyState.UNVERIFIED, listing.verifyState);
                assertEquals(ServerListing.TRACKER, listing.sources);
            }
        }
    }

    static byte[] connectResponse(int tx, long connectionId) {
        return ByteBuffer.allocate(16).putInt(0).putInt(tx).putLong(connectionId).array();
    }

    static byte[] announce(int tx, int interval, InetSocketAddress... peers) {
        int bytes = 20;
        for (InetSocketAddress peer : peers) bytes += peer.getAddress().getAddress().length + 2;
        ByteBuffer output = ByteBuffer.allocate(bytes).putInt(1).putInt(tx).putInt(interval).putInt(0).putInt(0);
        for (InetSocketAddress peer : peers) output.put(compact(peer));
        return output.array();
    }
}
