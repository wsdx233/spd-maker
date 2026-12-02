package dev.spdmaker.mp.transport.nat;

import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One SPDP negotiation over address-guarded paths. All controls are exactly 25 bytes:
 * big-endian magic, one-byte type, 16-byte signaling nonce, and big-endian conversation ID.
 * The initiator nominates a path with COMMIT after SYN/ACK; the responder accepts only on a
 * path it acknowledged and returns COMMIT_ACK. The nonce is a bearer capability from
 * authenticated signaling; this protocol does not protect against on-path observers.
 */
public final class UdpHolePuncher {
    public static final int MAGIC = 0x53504450;
    public static final int NONCE_BYTES = 16, PACKET_BYTES = 25;
    public static final int KEEPALIVE = 5, CLOSE = 6;
    private static final int SYN = 1, ACK = 2, COMMIT = 3, COMMIT_ACK = 4;
    public static final int TIMEOUT_MS = 4_500;
    private static final int RELAY_DELAY_MS = 2_700, ROUND_MS = 120;
    private static final int MAX_PACKETS = 15, PRE_COMMIT_PACKETS = 11;

    public static final class Path {
        public final InetSocketAddress address;
        public final boolean relayed;
        private int packets, syns;
        private long lastAck = Long.MIN_VALUE / 2, lastCommitAck = Long.MIN_VALUE / 2;

        private Path(InetSocketAddress address, boolean relayed) {
            this.address = address;
            this.relayed = relayed;
        }

        public boolean matches(InetSocketAddress from, boolean relayed) {
            return this.relayed == relayed && address.equals(from);
        }
    }

    @FunctionalInterface
    public interface Output {
        void send(Path path, int type);
    }

    private final byte[] nonce;
    private final int conv;
    private final boolean initiator;
    private final long started;
    private final Map<InetSocketAddress, Path> direct = new LinkedHashMap<>();
    private Path relay, selected;
    private long nextRound;
    private boolean established;

    /** The caller retains an immutable nonce and supplies already-validated paths in priority order. */
    public UdpHolePuncher(byte[] nonce, int conv, List<InetSocketAddress> direct, InetSocketAddress relay,
                         boolean initiator, long now) {
        this.nonce = nonce;
        this.conv = conv;
        for (InetSocketAddress address : direct) this.direct.put(address, new Path(address, false));
        this.relay = relay == null ? null : new Path(relay, true);
        this.initiator = initiator;
        started = nextRound = now;
    }

    public boolean expired(long now) { return now - started >= TIMEOUT_MS; }
    public Path establishedPath() { return established ? selected : null; }

    public void update(long now, Output output) {
        if (established || expired(now) || now < nextRound) return;
        nextRound = now + ROUND_MS;
        if (selected != null) {
            if (selected.packets < MAX_PACKETS) send(selected, COMMIT, output);
        } else if (relay != null && (direct.isEmpty() || now - started >= RELAY_DELAY_MS)) {
            sendSyn(relay, output);
        } else {
            for (Path path : direct.values()) sendSyn(path, output);
        }
    }

    /** The caller checks the complete datagram length and, for SPDR, the relay envelope. */
    public void input(ByteBuffer packet, int offset, InetSocketAddress source, boolean relayed, long now,
                      Output output) {
        if (expired(now) || !authenticated(packet, offset, nonce, conv)) return;
        Path path = selected != null ? (selected.matches(source, relayed) ? selected : null)
                : relayed ? relay : direct.get(source);
        if (path == null || !path.matches(source, relayed)) return;
        int type = packet.get(offset + 4) & 0xff;
        if (type == SYN && selected == null) {
            if (path.packets < PRE_COMMIT_PACKETS && now - path.lastAck >= ROUND_MS / 2) {
                path.lastAck = now;
                send(path, ACK, output);
            }
        } else if (type == ACK && initiator && selected == null && path.syns > 0) {
            // Only the initiator can nominate. Never try another route after a COMMIT might have arrived.
            select(path);
            nextRound = now + ROUND_MS;
            send(path, COMMIT, output);
        } else if (type == COMMIT && !initiator && path.lastAck != Long.MIN_VALUE / 2) {
            select(path);
            established = true;
            // Keep answering retransmitted COMMITs on this path until the original deadline.
            if (path.packets < MAX_PACKETS && now - path.lastCommitAck >= ROUND_MS / 2) {
                path.lastCommitAck = now;
                send(path, COMMIT_ACK, output);
            }
        } else if (type == COMMIT_ACK && initiator && path == selected) {
            established = true;
        }
    }

    private void select(Path path) {
        selected = path;
        direct.clear();
        relay = null;
    }

    private void sendSyn(Path path, Output output) {
        // Leave separate credit for replies and reserve at least four sends for COMMIT/COMMIT_ACK.
        if (path.syns < (initiator ? 8 : 5) && path.packets < PRE_COMMIT_PACKETS) {
            path.syns++;
            send(path, SYN, output);
        }
    }

    private static void send(Path path, int type, Output output) {
        path.packets++;
        output.send(path, type);
    }

    public static void encode(ByteBuffer packet, int type, byte[] nonce, int conv) {
        packet.putInt(MAGIC).put((byte) type).put(nonce).putInt(conv);
    }

    public static boolean authenticated(ByteBuffer packet, int offset, byte[] nonce, int conv) {
        return packet.getInt(offset + 21) == conv && nonceEquals(packet, offset + 5, nonce);
    }

    static boolean nonceEquals(ByteBuffer packet, int offset, byte[] nonce) {
        int diff = 0;
        for (int i = 0; i < NONCE_BYTES; i++) diff |= packet.get(offset + i) ^ nonce[i];
        return diff == 0;
    }
}
