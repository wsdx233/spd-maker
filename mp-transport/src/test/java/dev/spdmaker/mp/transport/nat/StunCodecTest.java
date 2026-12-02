package dev.spdmaker.mp.transport.nat;

import dev.spdmaker.mp.transport.NettyTransport;
import dev.spdmaker.mp.transport.kcp.UdpKcpTransport;
import org.junit.Test;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

public class StunCodecTest {
    private static final byte[] TRANSACTION = hex("b7e7a701bc34d686fa87dfae");
    private static final String COOKIED_ID = "2112a442b7e7a701bc34d686fa87dfae";

    @Test public void encodesBindingRequestAndDecodesRfc5769Addresses() throws Exception {
        assertArrayEquals(hex("00010000" + COOKIED_ID), StunClient.bindingRequest(TRANSACTION));
        assertEquals(new InetSocketAddress("192.0.2.1", 32853), decode("0101000c" + COOKIED_ID
                + "002000080001a147e112a643"));
        assertEquals(new InetSocketAddress("2001:db8:1234:5678:11:2233:4455:6677", 32853),
                decode("01010018" + COOKIED_ID + "002000140002a1470113a9faa5d3f179bc25f4b5bed2b9d9"));
    }

    @Test public void fallsBackToMappedAddressAndHonorsAttributePadding() {
        assertEquals(new InetSocketAddress("192.0.2.2", 49152), decode("01010014" + COOKIED_ID
                + "8022000361626300" + "000100080001c000c0000202"));
        assertEquals(new InetSocketAddress("192.0.2.1", 32853), decode("01010018" + COOKIED_ID
                + "000100080001c000c0000202" + "002000080001a147e112a643"));
    }

    @Test public void rejectsInvalidHeaderTransactionAndAttributes() {
        String valid = "0101000c" + COOKIED_ID + "002000080001a147e112a643";
        assertNull(decode("0111" + valid.substring(4))); // Binding Error Response
        assertNull(decode(valid.substring(0, 8) + "00" + valid.substring(10))); // Cookie
        assertNull(decode(valid.substring(0, 16) + "00" + valid.substring(18))); // Transaction
        assertNull(decode(valid.substring(0, valid.length() - 2))); // Truncated datagram
        assertNull(decode(valid + "00000000")); // Trailing bytes beyond the declared body
        assertNull(decode("0101000c" + COOKIED_ID + "0020000c0001a147e112a643")); // Truncated attribute
        assertNull(decode("0101000c" + COOKIED_ID + "002000080002a147e112a643")); // Wrong family size
        assertNull(decode("0101000c" + COOKIED_ID + "0020000800012112e112a643")); // Unusable port zero
    }

    @Test public void classifiesOnlyWithIndependentEvidence() throws Exception {
        InetSocketAddress bind = new InetSocketAddress("192.168.1.2", 12345);
        InetSocketAddress mapped = new InetSocketAddress("8.8.8.8", 23456);
        InetSocketAddress moved = new InetSocketAddress(mapped.getAddress(), 23457);
        assertEquals(StunClient.Nat.OPEN, CandidateGatherer.classify(bind, Collections.singletonList(bind.getAddress()),
                Collections.singletonList(bind)));
        assertEquals(StunClient.Nat.UNKNOWN, CandidateGatherer.classify(bind, Collections.singletonList(bind.getAddress()),
                Collections.singletonList(mapped)));
        assertEquals(StunClient.Nat.CONE, CandidateGatherer.classify(bind, Collections.emptyList(), Arrays.asList(mapped, mapped)));
        assertEquals(StunClient.Nat.SYMMETRIC,
                CandidateGatherer.classify(bind, Collections.emptyList(), Arrays.asList(mapped, moved)));
    }

    @Test public void takesOnlyMatchingRepliesOnTheGameSocketFromDistinctServers() throws Exception {
        InetAddress loopback = InetAddress.getByName("127.0.0.1");
        InetAddress other = InetAddress.getByName("127.0.0.2");
        InetSocketAddress mapped = new InetSocketAddress("8.8.8.8", 43165);
        AddressGuard guard = new AddressGuard() {
            @Override public boolean allows(InetSocketAddress address, boolean lan) {
                return lan && address.getAddress().isLoopbackAddress() || super.allows(address, lan);
            }

            @Override public boolean allowsInfrastructure(InetSocketAddress address) {
                return address.getAddress().isLoopbackAddress();
            }
        };
        NettyTransport.Listener noGameTraffic = new NettyTransport.Listener() {
            @Override public void opened(NettyTransport.Peer peer) { }
            @Override public void received(NettyTransport.Peer peer, byte[] payload) { }
            @Override public void closed(NettyTransport.Peer peer) { }
        };
        try (DatagramSocket first = new DatagramSocket(new InetSocketAddress(loopback, 0));
             DatagramSocket second = new DatagramSocket(new InetSocketAddress(other, 0));
             DatagramSocket wrongPort = new DatagramSocket(new InetSocketAddress(loopback, 0));
             UdpKcpTransport endpoint = UdpKcpTransport.bind(new InetSocketAddress(loopback, 0), 1024, noGameTraffic, guard);
             CandidateGatherer gatherer = new CandidateGatherer(endpoint, guard,
                     Arrays.asList("127.0.0.1:" + first.getLocalPort(), "127.0.0.2:" + second.getLocalPort()))) {
            FutureTask<Void> replies = new FutureTask<>(() -> {
                DatagramPacket a = receive(first);
                assertEquals(endpoint.address(), a.getSocketAddress());
                DatagramPacket b = receive(second);
                assertEquals(endpoint.address(), b.getSocketAddress());
                byte[] wrong = response(a, new InetSocketAddress("9.9.9.9", 43166));
                wrongPort.send(new DatagramPacket(wrong, wrong.length, a.getSocketAddress()));
                wrong[8] ^= 1;
                first.send(new DatagramPacket(wrong, wrong.length, a.getSocketAddress()));
                byte[] good = response(a, mapped);
                first.send(new DatagramPacket(good, good.length, a.getSocketAddress()));
                good = response(b, mapped);
                second.send(new DatagramPacket(good, good.length, b.getSocketAddress()));
                return null;
            });
            Thread mock = new Thread(replies, "test-stun-server");
            mock.setDaemon(true);
            mock.start();
            gatherer.start();
            replies.get(3, TimeUnit.SECONDS);
            CandidateGatherer.Snapshot snapshot = gatherer.initial().get(3, TimeUnit.SECONDS);
            assertEquals(StunClient.Nat.CONE, snapshot.nat);
            assertEquals(mapped, snapshot.mappedAddress);
            assertEquals(2, snapshot.candidates.size());
            assertEquals(Candidate.Type.LAN, snapshot.candidates.get(0).type);
            assertEquals(endpoint.address(), snapshot.candidates.get(0).address);
            assertEquals(Candidate.Type.STUN, snapshot.candidates.get(1).type);
            assertEquals(mapped, snapshot.candidates.get(1).address);
            assertFalse(snapshot.ipv6);
        }
    }

    private static DatagramPacket receive(DatagramSocket socket) throws Exception {
        socket.setSoTimeout(2000);
        DatagramPacket packet = new DatagramPacket(new byte[32], 32);
        socket.receive(packet);
        assertEquals(20, packet.getLength());
        byte[] request = ByteBuffer.allocate(8).putShort((short) 1).putShort((short) 0).putInt(0x2112a442).array();
        assertArrayEquals(request, Arrays.copyOf(packet.getData(), request.length));
        return packet;
    }

    private static byte[] response(DatagramPacket request, InetSocketAddress mapped) {
        return ByteBuffer.allocate(32).putShort((short) 0x0101).putShort((short) 12).putInt(0x2112a442)
                .put(request.getData(), 8, 12).putShort((short) 1).putShort((short) 8).putShort((short) 1)
                .putShort((short) mapped.getPort()).put(mapped.getAddress().getAddress()).array();
    }

    private static InetSocketAddress decode(String packet) {
        return StunClient.bindingResponse(hex(packet), TRANSACTION);
    }

    private static byte[] hex(String value) {
        byte[] bytes = new byte[value.length() / 2];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
        return bytes;
    }
}
