package dev.spdmaker.mp.transport.kcp;

import dev.spdmaker.mp.transport.NettyTransport;
import dev.spdmaker.mp.transport.nat.AddressGuard;
import dev.spdmaker.mp.transport.nat.Candidate;
import dev.spdmaker.mp.transport.nat.UdpHolePuncher;
import dev.spdmaker.mp.transport.nat.UdpRelayClient;
import org.junit.Assume;
import org.junit.Test;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class UdpKcpTransportLoopbackTest {
    private static final int MAX_FRAME = 128 * 1024, CONV = 12345;
    private static final int SPDK = 0x5350444b, STUN_COOKIE = 0x2112a442;
    private static final InetSocketAddress ANY = new InetSocketAddress(0);
    private static final byte[] NONCE = frame(16, 2);
    private static final AddressGuard LOOPBACK = new AddressGuard() {
        @Override public boolean allows(InetSocketAddress address, boolean lan) { return loopback(address); }
        @Override public boolean allowsInfrastructure(InetSocketAddress address) { return loopback(address); }
    };

    @Test public void retransmitsCommitAndMultiWindowFramesOverSharedUdpPort() throws Exception {
        Inbox aEvents = new Inbox(), bEvents = new Inbox();
        try (UdpKcpTransport a = UdpKcpTransport.bind(ANY, MAX_FRAME, aEvents, LOOPBACK);
             UdpKcpTransport b = UdpKcpTransport.bind(ANY, MAX_FRAME, bEvents, LOOPBACK);
             Forwarder wire = new Forwarder(v4(a.address().getPort()), v4(b.address().getPort()), false);
             DatagramSocket stun = new DatagramSocket(v4(0))) {
            CompletableFuture<NettyTransport.Peer> responder = b.punch(NONCE, CONV, candidate(wire.address()), false);
            NettyTransport.Peer ap = a.punch(NONCE, CONV, candidate(wire.address()), true).get(5, SECONDS);
            NettyTransport.Peer bp = responder.get(1, SECONDS);
            assertSame(ap, aEvents.opened.poll());
            assertSame(bp, bEvents.opened.poll());
            assertFalse(a.viaIpv6(ap));

            verifyStun(a, stun);
            byte[] large = frame(MAX_FRAME, 3), reply = frame(MAX_FRAME - 19, 5), after = {88};
            ap.send(large);
            ap.send(after);
            bp.send(reply);
            assertArrayEquals(large, bEvents.frames.poll(5, SECONDS));
            assertArrayEquals(after, bEvents.frames.poll(1, SECONDS));
            assertArrayEquals(reply, aEvents.frames.poll(5, SECONDS));
            assertTrue(wire.droppedCommit && wire.droppedCommitAck && wire.droppedFirstPush && wire.reorderedPush);

            ap.close();
            assertSame(ap, aEvents.closed.poll(2, SECONDS));
            assertSame(bp, bEvents.closed.poll(2, SECONDS));
            assertNull(aEvents.opened.poll());
            assertNull(bEvents.opened.poll());
        }
    }

    @Test public void wildcardUsesSamePortForIpv4AndIpv6AndReportsSelectedFamily() throws Exception {
        InetSocketAddress local6 = new InetSocketAddress("::1", 0);
        DatagramSocket ipv6;
        try {
            ipv6 = new DatagramSocket(local6);
        } catch (SocketException unavailableIpv6) {
            Assume.assumeNoException(unavailableIpv6);
            return;
        }
        Inbox client = new Inbox(), host = new Inbox();
        try (DatagramSocket stun6 = ipv6;
             UdpKcpTransport a = UdpKcpTransport.bind(ANY, MAX_FRAME, client, LOOPBACK);
             UdpKcpTransport b = UdpKcpTransport.bind(ANY, MAX_FRAME, host, LOOPBACK);
             DatagramSocket stun4 = new DatagramSocket(v4(0))) {
            verifyStun(a, stun4);
            verifyStun(a, stun6);
            List<Candidate> target = Collections.singletonList(new Candidate(Candidate.Type.IPV6,
                    new InetSocketAddress(local6.getAddress(), b.address().getPort())));
            List<Candidate> source = Collections.singletonList(new Candidate(Candidate.Type.IPV6,
                    new InetSocketAddress(local6.getAddress(), a.address().getPort())));
            CompletableFuture<NettyTransport.Peer> responder = b.punch(NONCE, CONV, source, false);
            NettyTransport.Peer peer = a.punch(NONCE, CONV, target, true).get(5, SECONDS);
            assertTrue(a.viaIpv6(peer));
            assertTrue(b.viaIpv6(responder.get(1, SECONDS)));
            peer.send(new byte[]{42});
            assertArrayEquals(new byte[]{42}, host.frames.poll(2, SECONDS));
        }
    }

    @Test public void onlyMatchingNonceConversationAndAnnouncedSourceCanAdvancePunch() throws Exception {
        Inbox events = new Inbox();
        try (UdpKcpTransport endpoint = UdpKcpTransport.bind(v4(0), MAX_FRAME, events, LOOPBACK);
             DatagramSocket candidate = new DatagramSocket(v4(0));
             DatagramSocket wrongSource = new DatagramSocket(v4(0))) {
            InetSocketAddress target = endpoint.address();
            InetSocketAddress announced = (InetSocketAddress) candidate.getLocalSocketAddress();
            CompletableFuture<NettyTransport.Peer> responder = endpoint.punch(NONCE, CONV, candidate(announced), false);
            assertTrue(readType(candidate, 1, 1_000));

            send(candidate, target, control(1, frame(16, 33), CONV));
            send(candidate, target, control(1, NONCE, CONV + 1));
            send(wrongSource, target, control(1, NONCE, CONV));
            assertFalse(readType(candidate, 2, 160));
            assertFalse(readType(wrongSource, 2, 160));
            send(candidate, target, control(3, NONCE, CONV)); // no authenticated SYN/ACK on this path yet
            assertFalse(readType(candidate, 4, 160));
            assertFalse(responder.isDone());

            send(candidate, target, control(1, NONCE, CONV));
            assertTrue(readType(candidate, 2, 1_000));
            send(wrongSource, target, control(3, NONCE, CONV));
            assertFalse(readType(wrongSource, 4, 160));
            assertFalse(responder.isDone());
            send(candidate, target, control(3, NONCE, CONV));
            assertTrue(readType(candidate, 4, 1_000));
            NettyTransport.Peer peer = responder.get(1, SECONDS);
            send(candidate, target, control(UdpHolePuncher.CLOSE, frame(16, 44), CONV));
            send(wrongSource, target, control(UdpHolePuncher.CLOSE, NONCE, CONV));
            assertNull(events.closed.poll(160, MILLISECONDS));
            send(candidate, target, control(UdpHolePuncher.CLOSE, NONCE, CONV));
            assertSame(peer, events.closed.poll(1, SECONDS));
        }
    }

    @Test public void nominationPinsOneCandidateAndCapsHandshakeTraffic() {
        InetSocketAddress winner = v4(12000), alternative = v4(12001);
        UdpHolePuncher puncher = new UdpHolePuncher(NONCE, CONV, Arrays.asList(winner, alternative), null, true, 0);
        int[] sent = new int[2];
        UdpHolePuncher.Output count = (path, type) -> sent[path.address.equals(winner) ? 0 : 1]++;
        ByteBuffer syn = ByteBuffer.wrap(control(1, NONCE, CONV)), ack = ByteBuffer.wrap(control(2, NONCE, CONV));
        ByteBuffer commitAck = ByteBuffer.wrap(control(4, NONCE, CONV));
        for (int time = 0; time <= 600; time += 120) {
            puncher.update(time, count);
            puncher.input(syn, 0, winner, false, time, count);
            puncher.input(syn, 0, alternative, false, time, count);
        }
        puncher.input(ack, 0, winner, false, 601, count);
        puncher.input(ack, 0, alternative, false, 602, count);
        puncher.input(commitAck, 0, alternative, false, 603, count);
        for (int time = 721; time <= 4_400; time += 120) puncher.update(time, count);
        assertNull(puncher.establishedPath());
        assertEquals(15, sent[0]);
        assertEquals(11, sent[1]);
        puncher.input(commitAck, 0, winner, false, 4_499, count);
        assertEquals(winner, puncher.establishedPath().address);
        assertTrue(puncher.expired(4_500));
    }

    @Test public void attemptsAreBoundedAndShutdownTerminatesAllPendingFutures() throws Exception {
        try (UdpKcpTransport endpoint = UdpKcpTransport.bind(v4(0), MAX_FRAME, new Inbox(), LOOPBACK);
             DatagramSocket blackhole = new DatagramSocket(v4(0))) {
            List<Candidate> paths = candidate((InetSocketAddress) blackhole.getLocalSocketAddress());
            List<CompletableFuture<NettyTransport.Peer>> admitted = Arrays.asList(endpoint.punch(NONCE, 1, paths, true),
                    endpoint.punch(NONCE, 2, paths, true), endpoint.punch(NONCE, 3, paths, true),
                    endpoint.punch(NONCE, 4, paths, true));
            for (CompletableFuture<NettyTransport.Peer> attempt : admitted) assertFalse(attempt.isDone());
            assertTrue(endpoint.punch(NONCE, 5, paths, true).isCompletedExceptionally());
            endpoint.close();
            for (CompletableFuture<NettyTransport.Peer> attempt : admitted) {
                try {
                    attempt.get(1, SECONDS);
                    fail("pending punch opened during shutdown");
                } catch (ExecutionException expected) {
                    assertTrue(expected.getCause() instanceof IOException);
                }
            }
        }
    }

    @Test public void optsIntoPinnedRelayOnlyAfterDirectCandidatesFail() throws Exception {
        Inbox aEvents = new Inbox(), bEvents = new Inbox();
        try (UdpKcpTransport a = UdpKcpTransport.bind(v4(0), MAX_FRAME, aEvents, LOOPBACK);
             UdpKcpTransport b = UdpKcpTransport.bind(v4(0), MAX_FRAME, bEvents, LOOPBACK);
             Forwarder relay = new Forwarder(a.address(), b.address(), true);
             DatagramSocket blackhole = new DatagramSocket(v4(0))) {
            a.relay(relay.address());
            b.relay(relay.address());
            List<Candidate> direct = candidate((InetSocketAddress) blackhole.getLocalSocketAddress());
            CompletableFuture<NettyTransport.Peer> responder = b.punch(NONCE, CONV, direct, false);
            CompletableFuture<NettyTransport.Peer> join = a.punch(NONCE, CONV, direct, true);
            assertNull(aEvents.opened.poll(300, MILLISECONDS));
            NettyTransport.Peer peer = join.get(5, SECONDS);
            assertNotNull(responder.get(1, SECONDS));
            byte[] frame = frame(MAX_FRAME - 1, 7);
            peer.send(frame);
            assertArrayEquals(frame, bEvents.frames.poll(5, SECONDS));
        }
    }

    private static void verifyStun(UdpKcpTransport endpoint, DatagramSocket raw) throws Exception {
        InetSocketAddress source = (InetSocketAddress) raw.getLocalSocketAddress();
        BlockingQueue<InetSocketAddress> sources = new LinkedBlockingQueue<>();
        BlockingQueue<byte[]> bytes = new LinkedBlockingQueue<>();
        endpoint.stunListener((remote, data) -> { sources.add(remote); bytes.add(data); });
        byte[] stun = ByteBuffer.allocate(20).putShort((short) 1).putShort((short) 0)
                .putInt(STUN_COOKIE).putInt(42).putLong(87654321L).array();
        endpoint.sendStun(source, stun);
        DatagramPacket outgoing = new DatagramPacket(new byte[100], 100);
        raw.setSoTimeout(2_000);
        raw.receive(outgoing);
        InetSocketAddress sender = (InetSocketAddress) outgoing.getSocketAddress();
        assertEquals(endpoint.address().getPort(), sender.getPort());
        assertEquals(source.getAddress(), sender.getAddress());
        assertArrayEquals(stun, Arrays.copyOf(outgoing.getData(), outgoing.getLength()));
        send(raw, sender, stun);
        assertEquals(source, sources.poll(2, SECONDS));
        assertArrayEquals(stun, bytes.poll(1, SECONDS));
        endpoint.stunListener(null);
    }

    private static boolean loopback(InetSocketAddress address) {
        return address != null && !address.isUnresolved() && address.getPort() > 0
                && address.getAddress().isLoopbackAddress();
    }

    private static InetSocketAddress v4(int port) { return new InetSocketAddress("127.0.0.1", port); }

    private static List<Candidate> candidate(InetSocketAddress address) {
        return Collections.singletonList(new Candidate(Candidate.Type.LAN, address));
    }

    private static byte[] frame(int size, int seed) {
        byte[] bytes = new byte[size];
        new Random(seed).nextBytes(bytes);
        return bytes;
    }

    private static byte[] control(int type, byte[] nonce, int conv) {
        ByteBuffer packet = ByteBuffer.allocate(UdpHolePuncher.PACKET_BYTES);
        UdpHolePuncher.encode(packet, type, nonce, conv);
        return packet.array();
    }

    private static void send(DatagramSocket socket, InetSocketAddress address, byte[] bytes) throws IOException {
        socket.send(new DatagramPacket(bytes, bytes.length, address));
    }

    private static boolean readType(DatagramSocket socket, int type, int timeout) throws IOException {
        DatagramPacket packet = new DatagramPacket(new byte[1201], 1201);
        long limit = System.nanoTime() + MILLISECONDS.toNanos(timeout);
        long remaining;
        while ((remaining = limit - System.nanoTime()) > 0) {
            socket.setSoTimeout((int) Math.max(1, remaining / 1_000_000L));
            packet.setLength(packet.getData().length);
            try {
                socket.receive(packet);
            } catch (SocketTimeoutException ignored) {
                return false;
            }
            if (packet.getLength() == UdpHolePuncher.PACKET_BYTES && packet.getData()[4] == type) return true;
        }
        return false;
    }

    private static final class Inbox implements NettyTransport.Listener {
        final BlockingQueue<NettyTransport.Peer> opened = new LinkedBlockingQueue<>();
        final BlockingQueue<NettyTransport.Peer> closed = new LinkedBlockingQueue<>();
        final BlockingQueue<byte[]> frames = new LinkedBlockingQueue<>();

        @Override public void opened(NettyTransport.Peer peer) { opened.add(peer); }
        @Override public void closed(NettyTransport.Peer peer) { closed.add(peer); }
        @Override public void received(NettyTransport.Peer peer, byte[] payload) { frames.add(payload); }
    }

    private static final class Forwarder implements AutoCloseable {
        final InetSocketAddress left, right;
        final DatagramSocket socket;
        final Thread thread;
        final boolean relay;
        volatile boolean droppedCommit, droppedCommitAck, droppedFirstPush, reorderedPush;
        boolean leftRegistered, rightRegistered;
        byte[] heldPush;

        Forwarder(InetSocketAddress left, InetSocketAddress right, boolean relay) throws IOException {
            this.left = left;
            this.right = right;
            this.relay = relay;
            socket = new DatagramSocket(v4(0));
            thread = new Thread(this::run, "udp-test-forwarder");
            thread.setDaemon(true);
            thread.start();
        }

        InetSocketAddress address() { return (InetSocketAddress) socket.getLocalSocketAddress(); }

        void run() {
            DatagramPacket packet = new DatagramPacket(new byte[1201], 1201);
            try {
                while (!socket.isClosed()) {
                    packet.setLength(packet.getData().length);
                    socket.receive(packet);
                    if (packet.getLength() < 4 || packet.getLength() > 1200) continue;
                    boolean fromLeft = packet.getSocketAddress().equals(left);
                    if (!fromLeft && !packet.getSocketAddress().equals(right)) continue;
                    InetSocketAddress target = fromLeft ? right : left;
                    byte[] data = Arrays.copyOf(packet.getData(), packet.getLength());
                    if (relay) {
                        if (validRelay(data, fromLeft)) send(socket, target, data);
                    } else if (shouldForward(data, fromLeft)) {
                        send(socket, target, data);
                        if (fromLeft && isPush(data) && heldPush != null) {
                            send(socket, target, heldPush);
                            heldPush = null;
                            reorderedPush = true;
                        }
                    }
                }
            } catch (IOException closed) {
                if (!socket.isClosed()) throw new AssertionError(closed);
            }
        }

        private boolean validRelay(byte[] data, boolean fromLeft) {
            int offset = UdpRelayClient.HEADER;
            if (data.length < offset + 4 || ByteBuffer.wrap(data).getInt() != UdpRelayClient.MAGIC
                    || !Arrays.equals(NONCE, Arrays.copyOfRange(data, 4, 20))
                    || data[20] != (fromLeft ? 1 : 0)) return false;
            if (data.length == offset + 25 && ByteBuffer.wrap(data).getInt(offset) == UdpHolePuncher.MAGIC
                    && data[offset + 4] == 1) {
                if (fromLeft) leftRegistered = true;
                else rightRegistered = true;
            }
            return leftRegistered && rightRegistered;
        }

        private boolean shouldForward(byte[] data, boolean fromLeft) {
            if (data.length == 25 && ByteBuffer.wrap(data).getInt() == UdpHolePuncher.MAGIC) {
                if (fromLeft && data[4] == 3 && !droppedCommit) {
                    droppedCommit = true;
                    return false;
                }
                if (!fromLeft && data[4] == 4 && !droppedCommitAck) {
                    droppedCommitAck = true;
                    return false;
                }
            } else if (fromLeft && isPush(data)) {
                if (!droppedFirstPush) {
                    droppedFirstPush = true;
                    return false;
                }
                if (!reorderedPush && heldPush == null) {
                    heldPush = data;
                    return false;
                }
            }
            return true;
        }

        private static boolean isPush(byte[] data) {
            return data.length >= 8 + KcpCore.HEADER && ByteBuffer.wrap(data).getInt() == SPDK
                    && (data[12] & 0xff) == KcpCore.PUSH;
        }

        @Override public void close() throws InterruptedException {
            socket.close();
            thread.join(1_000);
        }
    }
}
