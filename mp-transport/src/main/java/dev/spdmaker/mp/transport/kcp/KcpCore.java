package dev.spdmaker.mp.transport.kcp;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.Consumer;

/** Single-threaded KCP ARQ subset, with one little-endian segment per datagram. */
public final class KcpCore {
    static final int HEADER = 24;
    static final int WINDOW = 64;
    private static final int SLOT_MASK = WINDOW - 1;
    static final int PUSH = 81, ACK = 82, WASK = 83, WINS = 84;
    private static final int MAX_QUEUED_FRAMES = 16;
    private static final int MIN_RTO = 100, MAX_RTO = 2_000;
    private static final int PROBE_INTERVAL = 500;
    private static final int FAST_RESEND = 2;

    public interface Output {
        /** Supplies a writable buffer positioned after any outer transport headers. */
        ByteBuffer startSegment();
        /** Sends the segment synchronously, before the buffer is reused. */
        void sendSegment();
    }

    private final int conv, mss, maxFrame;
    private final Output output;
    private final Consumer<byte[]> receive;
    private final ArrayDeque<Frame> sendQueue = new ArrayDeque<>();
    private final Segment[] inFlight = new Segment[WINDOW];
    private final Fragment[] reordered = new Fragment[WINDOW];
    private int sendUna, sendNext, receiveNext, remoteEdge = WINDOW;
    private int smoothedRtt, rttVariance, rto = 200;
    private long nextProbe = Long.MIN_VALUE;
    private byte[] assembling;
    private int assembled, fragmentsLeft;
    private boolean failed;

    /** {@code mtu} excludes outer transport headers. The receive callback owns its frame. */
    public KcpCore(int conv, int mtu, int maxFrame, Output output, Consumer<byte[]> receive) {
        if (mtu <= HEADER || mtu > 1200 || maxFrame <= 0 || maxFrame > (mtu - HEADER) * 256) {
            throw new IllegalArgumentException("Invalid KCP MTU or maximum frame size");
        }
        this.conv = conv;
        this.mss = mtu - HEADER;
        this.maxFrame = maxFrame;
        this.output = Objects.requireNonNull(output);
        this.receive = Objects.requireNonNull(receive);
    }

    /** Transfers ownership on success; false means the frame queue is full. */
    public boolean send(byte[] payload) {
        if (payload.length == 0 || payload.length > maxFrame) throw new IllegalArgumentException("Invalid frame size");
        if (failed || sendQueue.size() >= MAX_QUEUED_FRAMES) return false;
        sendQueue.add(new Frame(payload));
        return true;
    }

    boolean hasQueueSpace() { return sendQueue.size() < MAX_QUEUED_FRAMES; }
    boolean hasPendingData() { return !sendQueue.isEmpty() || sendNext != sendUna; }
    boolean failed() { return failed; }

    void close() {
        failed = true;
        sendQueue.clear();
        Arrays.fill(inFlight, null);
        Arrays.fill(reordered, null);
        sendUna = sendNext;
        assembling = null;
    }

    /** Consumes a single received datagram; returns false for malformed or irrelevant traffic. */
    public boolean input(ByteBuffer packet, long now) {
        if (failed || packet.remaining() < HEADER) return false;
        packet.order(ByteOrder.LITTLE_ENDIAN);
        if (packet.getInt() != conv) return false;
        int cmd = packet.get() & 0xff;
        int frg = packet.get() & 0xff;
        int wnd = packet.getShort() & 0xffff;
        int ts = packet.getInt();
        int sn = packet.getInt();
        int una = packet.getInt();
        int len = packet.getInt();
        if (len != packet.remaining()) return false;
        if (cmd == PUSH) {
            if (len <= 0 || len > mss || len > maxFrame
                    || (frg > 0 && (len != mss || frg * mss >= maxFrame))) return false;
            int delta = sn - receiveNext;
            if (delta < -WINDOW || delta >= WINDOW) return false;
        } else if ((cmd != ACK && cmd != WASK && cmd != WINS) || len != 0 || frg != 0) {
            return false;
        }
        if (sendNext - una < 0 || una - sendUna < -WINDOW) return false;

        if (cmd == ACK) acknowledge(sn, ts, now);
        while (una - sendUna > 0) inFlight[sendUna++ & SLOT_MASK] = null;
        while (sendUna != sendNext && inFlight[sendUna & SLOT_MASK] == null) sendUna++;
        int edge = una + Math.min(wnd, WINDOW);
        // Our receive edge only advances. Ignore old window advertisements from reordered segments.
        if (edge - remoteEdge >= 0 || (wnd == 0 && una == sendNext)) remoteEdge = edge;

        if (cmd == PUSH) {
            int slot = sn & SLOT_MASK;
            if (sn == receiveNext) {
                receiveNext++;
                assemble(frg, len, packet, null);
                drainInOrder();
            } else if (sn - receiveNext > 0 && reordered[slot] == null) {
                byte[] bytes = new byte[len];
                packet.get(bytes);
                reordered[slot] = new Fragment(frg, bytes);
            }
            if (failed) return false;
            emit(ACK, 0, ts, sn, null, 0, 0);
        } else if (cmd == WASK) {
            emit(WINS, 0, 0, 0, null, 0, 0);
        }
        return true;
    }

    /** Drives immediate sends, window probes and retransmission on a monotonic millisecond clock. */
    public void update(long now) {
        if (failed) return;
        while (!sendQueue.isEmpty() && sendNext - sendUna < WINDOW && remoteEdge - sendNext > 0) {
            Frame frame = sendQueue.peek();
            int len = Math.min(mss, frame.bytes.length - frame.offset);
            int frg = (frame.bytes.length - frame.offset - 1) / mss;
            inFlight[sendNext++ & SLOT_MASK] = new Segment(frame.bytes, frame.offset, len, frg, rto);
            frame.offset += len;
            if (frg == 0) sendQueue.remove();
        }
        if (!sendQueue.isEmpty() && remoteEdge - sendNext <= 0 && now >= nextProbe) {
            if (sendNext == sendUna) emit(WASK, 0, 0, 0, null, 0, 0);
            nextProbe = now + PROBE_INTERVAL;
        }
        for (int sn = sendUna; sn != sendNext; sn++) {
            Segment segment = inFlight[sn & SLOT_MASK];
            if (segment == null) continue;
            if (segment.sent && segment.fastAck < FAST_RESEND && now < segment.retryAt) continue;
            if (segment.sent && now >= segment.retryAt) segment.rto = Math.min(MAX_RTO, segment.rto * 2);
            segment.sent = true;
            segment.lastSent = (int) now;
            segment.retryAt = now + segment.rto;
            segment.fastAck = 0;
            emit(PUSH, segment.frg, segment.lastSent, sn, segment.bytes, segment.offset, segment.len);
        }
    }

    private void acknowledge(int sn, int ts, long now) {
        if (sn - sendUna < 0 || sendNext - sn <= 0) return;
        Segment segment = inFlight[sn & SLOT_MASK];
        if (segment == null || !segment.sent) return;
        inFlight[sn & SLOT_MASK] = null;
        int rtt = (int) now - ts;
        if (ts == segment.lastSent && rtt >= 0 && rtt <= MAX_RTO) {
            if (smoothedRtt == 0) {
                smoothedRtt = Math.max(1, rtt);
                rttVariance = rtt / 2;
            } else {
                rttVariance = (3 * rttVariance + Math.abs(smoothedRtt - rtt)) / 4;
                smoothedRtt = (7 * smoothedRtt + rtt) / 8;
            }
            rto = Math.max(MIN_RTO, Math.min(MAX_RTO, smoothedRtt + 4 * rttVariance));
        }
        for (int cursor = sendUna; cursor != sn; cursor++) {
            Segment earlier = inFlight[cursor & SLOT_MASK];
            if (earlier != null && earlier.sent && ts - earlier.lastSent >= 0) earlier.fastAck++;
        }
    }

    private void drainInOrder() {
        Fragment fragment;
        // The window holds only out-of-order fragments. An in-progress message never consumes
        // window slots, so a message can span several full receive windows without deadlocking.
        while (!failed && (fragment = reordered[receiveNext & SLOT_MASK]) != null) {
            reordered[receiveNext++ & SLOT_MASK] = null;
            assemble(fragment.frg, fragment.bytes.length, null, fragment.bytes);
        }
    }

    private void assemble(int frg, int len, ByteBuffer packet, byte[] reorderedBytes) {
        if (assembling == null) {
            if (frg == 0) {
                byte[] frame = reorderedBytes;
                if (frame == null) {
                    frame = new byte[len];
                    packet.get(frame);
                }
                receive.accept(frame);
                return;
            }
            assembling = new byte[Math.min(maxFrame, (frg + 1) * mss)];
            fragmentsLeft = frg + 1;
            assembled = 0;
        }
        if (frg != --fragmentsLeft || len > assembling.length - assembled) {
            failed = true;
            return;
        }
        if (reorderedBytes == null) packet.get(assembling, assembled, len);
        else System.arraycopy(reorderedBytes, 0, assembling, assembled, len);
        assembled += len;
        if (frg == 0) {
            byte[] frame = assembling.length == assembled ? assembling : Arrays.copyOf(assembling, assembled);
            assembling = null;
            receive.accept(frame);
        }
    }

    private void emit(int cmd, int frg, int ts, int sn, byte[] payload, int offset, int len) {
        ByteBuffer packet = output.startSegment().order(ByteOrder.LITTLE_ENDIAN);
        packet.putInt(conv).put((byte) cmd).put((byte) frg).putShort((short) WINDOW)
                .putInt(ts).putInt(sn).putInt(receiveNext).putInt(len);
        if (len != 0) packet.put(payload, offset, len);
        output.sendSegment();
    }

    private static final class Frame {
        final byte[] bytes;
        int offset;

        Frame(byte[] bytes) { this.bytes = bytes; }
    }

    private static final class Segment {
        final byte[] bytes;
        final int offset, len, frg;
        long retryAt;
        int rto, fastAck, lastSent;
        boolean sent;

        Segment(byte[] bytes, int offset, int len, int frg, int rto) {
            this.bytes = bytes;
            this.offset = offset;
            this.len = len;
            this.frg = frg;
            this.rto = rto;
        }
    }

    private static final class Fragment {
        final int frg;
        final byte[] bytes;

        Fragment(int frg, byte[] bytes) {
            this.frg = frg;
            this.bytes = bytes;
        }
    }
}
