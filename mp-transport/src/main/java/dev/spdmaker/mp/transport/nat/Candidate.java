package dev.spdmaker.mp.transport.nat;

import java.net.InetSocketAddress;
import java.util.Objects;

/** A resolved address at which the local UDP endpoint may be reachable. */
public final class Candidate {
    public enum Type { LAN, IPV6, UPNP, STUN }

    public final Type type;
    public final InetSocketAddress address;

    public Candidate(Type type, InetSocketAddress address) {
        this.type = Objects.requireNonNull(type, "type");
        this.address = Objects.requireNonNull(address, "address");
        if (address.isUnresolved() || address.getPort() == 0) throw new IllegalArgumentException("Unusable candidate address");
    }
}
