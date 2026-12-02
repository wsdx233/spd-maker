package dev.spdmaker.mp.transport.nat;

import java.net.InetSocketAddress;
import java.nio.ByteBuffer;

/**
 * SPDR client wire format (big-endian): magic(4), signaling nonce(16), sender role(1:
 * initiator=1, responder=0), followed by an unmodified SPDP or SPDK datagram. The entire UDP
 * payload is at most 1200 bytes. Both peers must configure the same trusted forwarder.
 *
 * External forwarder contract: provision a short-lived nonce for the two authorized participants
 * via a trusted control plane. Learn/pin each role's source IP and port from that role's valid
 * SPDP SYN; clients retry while waiting for both slots. For an authorized nonce and pinned source,
 * forward each valid envelope unchanged to the opposite pinned slot, using the forwarder's pinned
 * IP and port. Never accept a destination from the packet, echo to the sender, or forward more
 * than one datagram per input. Reject unprovisioned nonces, third sources and role changes;
 * rate-limit registrations and forwarding, and expire idle mappings. No forwarder is bundled.
 * The nonce is a bearer capability, not encryption or protection against the relay itself.
 */
public final class UdpRelayClient {
    public static final int MAGIC = 0x53504452;
    public static final int HEADER = 4 + UdpHolePuncher.NONCE_BYTES + 1;

    private UdpRelayClient() {}

    public static void encodeHeader(ByteBuffer packet, byte[] nonce, boolean initiator) {
        packet.putInt(MAGIC).put(nonce).put((byte) (initiator ? 1 : 0));
    }

    public static boolean accepts(InetSocketAddress pinned, InetSocketAddress source, ByteBuffer packet,
                                  byte[] nonce, boolean initiator) {
        return source.equals(pinned) && packet.get(HEADER - 1) == (initiator ? 0 : 1)
                && UdpHolePuncher.nonceEquals(packet, 4, nonce);
    }
}
