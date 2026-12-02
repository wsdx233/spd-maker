package dev.spdmaker.mp.transport.kcp;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.function.Consumer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class KcpCoreTest {
    private static final int CONV = 0x82fc1512;
    private static final int MTU = 1171;
    private static final int MAX_FRAME = 128 * 1024;

    @Test public void reliableOrderedFramesAcrossWindowsWithDeterministicLossAndReordering() {
        Network network = new Network();
        byte[][] a = {frame(MAX_FRAME, 1), frame(1, 2), frame(MAX_FRAME - 17, 3)};
        byte[][] b = {frame(6, 4), frame(MAX_FRAME - 1, 5)};
        for (byte[] bytes : a) assertTrue(network.endpoints[0].send(bytes));
        for (byte[] bytes : b) assertTrue(network.endpoints[1].send(bytes));
        long deadline = network.now + 20_000;
        do {
            network.tick();
        } while (network.now < deadline && (network.endpoints[0].hasPendingData()
                || network.endpoints[1].hasPendingData() || !network.packets.isEmpty()));
        assertTrue("ARQ failed to converge", network.now < deadline);
        assertTrue(network.dropped > 0);
        assertTrue(network.reordered > 0);
        verify(a, network.received.get(1));
        verify(b, network.received.get(0));
    }

    @Test public void twoLaterAcksFastRetransmitBeforeRtoAndRespectSendWindow() {
        List<byte[]> outbound = new ArrayList<>();
        KcpCore core = new KcpCore(CONV, MTU, MAX_FRAME, output(outbound::add), bytes -> fail());
        assertTrue(core.send(frame(MAX_FRAME, 6)));
        core.update(10);
        assertEquals(KcpCore.WINDOW, outbound.size());
        assertTrue(core.input(control(KcpCore.ACK, 64, 10, 1, 0), 15));
        core.update(25);
        assertEquals(KcpCore.WINDOW, outbound.size());
        assertTrue(core.input(control(KcpCore.ACK, 64, 10, 2, 0), 30));
        core.update(40);
        assertEquals(KcpCore.WINDOW + 1, outbound.size());
        assertEquals(0, ByteBuffer.wrap(outbound.get(KcpCore.WINDOW)).order(ByteOrder.LITTLE_ENDIAN).getInt(12));
    }

    @Test public void zeroWindowProbeAndReplyResumeSending() {
        List<byte[]> sent = new ArrayList<>(), replies = new ArrayList<>();
        KcpCore a = new KcpCore(CONV, MTU, 16, output(sent::add), bytes -> fail());
        KcpCore b = new KcpCore(CONV, MTU, 16, output(replies::add), bytes -> {});
        assertTrue(a.send(new byte[]{42}));
        assertTrue(a.input(control(KcpCore.WINS, 0, 0, 0, 0), 0));
        a.update(0);
        assertEquals(1, sent.size());
        assertEquals(KcpCore.WASK, sent.get(0)[4] & 0xff);
        assertTrue(b.input(ByteBuffer.wrap(sent.get(0)), 1));
        assertEquals(KcpCore.WINS, replies.get(0)[4] & 0xff);
        assertTrue(a.input(ByteBuffer.wrap(replies.get(0)), 2));
        a.update(15);
        assertEquals(2, sent.size());
        assertEquals(KcpCore.PUSH, sent.get(1)[4] & 0xff);
    }

    @Test public void malformedPacketsNeverDeliverOrAcknowledge() {
        KcpCore small = new KcpCore(CONV, MTU, 2, output(bytes -> fail()), bytes -> fail());
        assertFalse(small.input(ByteBuffer.allocate(23), 1));
        assertFalse(small.input(push(0, 0, 3), 1));
        assertFalse(small.input(push(1, 0, 1), 1));
        assertFalse(small.input(push(0, 64, 1), 1));
        assertFalse(small.input(push(0, 0, 1).putInt(0, CONV + 1), 1));
        assertFalse(small.input(push(0, 0, 1).putInt(20, 2), 1));
    }

    @Test public void applicationQueueIsBounded() {
        KcpCore core = new KcpCore(CONV, MTU, MAX_FRAME, output(bytes -> {}), bytes -> fail());
        for (int i = 0; i < 16; i++) assertTrue(core.send(new byte[]{1}));
        assertFalse(core.send(new byte[]{1}));
        core.update(0);
        assertTrue(core.send(new byte[]{1}));
    }

    private static void verify(byte[][] expected, List<byte[]> actual) {
        assertEquals(expected.length, actual.size());
        for (int i = 0; i < expected.length; i++) assertArrayEquals(expected[i], actual.get(i));
    }

    private static byte[] frame(int size, int seed) {
        byte[] data = new byte[size];
        new Random(seed).nextBytes(data);
        return data;
    }

    private static ByteBuffer control(int cmd, int wnd, int ts, int sn, int una) {
        ByteBuffer data = ByteBuffer.allocate(KcpCore.HEADER).order(ByteOrder.LITTLE_ENDIAN);
        data.putInt(CONV).put((byte) cmd).put((byte) 0).putShort((short) wnd).putInt(ts).putInt(sn).putInt(una).putInt(0);
        data.flip();
        return data;
    }

    private static ByteBuffer push(int frg, int sn, int len) {
        ByteBuffer data = ByteBuffer.allocate(KcpCore.HEADER + len).order(ByteOrder.LITTLE_ENDIAN);
        data.putInt(CONV).put((byte) KcpCore.PUSH).put((byte) frg).putShort((short) 64)
                .putInt(0).putInt(sn).putInt(0).putInt(len);
        data.position(0);
        return data;
    }

    private static KcpCore.Output output(Consumer<byte[]> wire) {
        return new KcpCore.Output() {
            final ByteBuffer buffer = ByteBuffer.allocate(MTU);

            @Override public ByteBuffer startSegment() {
                buffer.clear();
                return buffer;
            }

            @Override public void sendSegment() {
                wire.accept(Arrays.copyOf(buffer.array(), buffer.position()));
            }
        };
    }

    private static final class Network {
        final List<List<byte[]>> received = new ArrayList<>();
        final KcpCore[] endpoints = new KcpCore[2];
        final PriorityQueue<Delivery> packets = new PriorityQueue<>(Comparator
                .comparingLong((Delivery packet) -> packet.when).thenComparingInt(packet -> packet.serial));
        long now = (long) Integer.MAX_VALUE - 70; // timestamps wrap while packets are in flight
        final int[] lastDelivered = new int[2];
        final boolean[] lostFirstPush = new boolean[2];
        int serial, dropped, reordered;

        Network() {
            for (int i = 0; i < 2; i++) {
                final int destination = 1 - i;
                List<byte[]> inbox = new ArrayList<>();
                received.add(inbox);
                endpoints[i] = new KcpCore(CONV, MTU, MAX_FRAME, output(segment -> emit(destination, segment)),
                        inbox::add);
            }
        }

        void emit(int destination, byte[] segment) {
            assertTrue(segment.length <= MTU);
            int index = ++serial;
            if (!lostFirstPush[destination] && (segment[4] & 0xff) == KcpCore.PUSH) {
                lostFirstPush[destination] = true;
                dropped++;
                return;
            }
            if (index % 11 == 0 || index % 17 == 0) {
                dropped++;
            } else {
                int delay = index % 5 == 0 ? 65 : 5 + index % 3 * 10;
                packets.add(new Delivery(now + delay, index, destination, segment));
            }
        }

        void tick() {
            for (KcpCore core : endpoints) core.update(now);
            while (!packets.isEmpty() && packets.peek().when <= now) {
                Delivery packet = packets.remove();
                if (packet.serial < lastDelivered[packet.to]) reordered++;
                lastDelivered[packet.to] = packet.serial;
                endpoints[packet.to].input(ByteBuffer.wrap(packet.payload), now);
            }
            now += 15;
        }
    }

    private static final class Delivery {
        final long when;
        final int serial, to;
        final byte[] payload;

        Delivery(long when, int serial, int to, byte[] payload) {
            this.when = when;
            this.serial = serial;
            this.to = to;
            this.payload = payload;
        }
    }
}
