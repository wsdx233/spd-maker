package dev.spdmaker.mp.discovery;

import java.util.Objects;

/** Opt-in configuration; no explicit public host or port means automatic candidate selection. */
public final class PublicRoomOptions {
    public final String name, publicHost;
    public final int publicPort;
    public final boolean p2p, btAnnounce;
    public final DiscoveryOptions network;

    public PublicRoomOptions(String name, String publicHost, int publicPort, boolean p2p, boolean btAnnounce,
                             DiscoveryOptions network) {
        this.name = ServerListing.text(name, 64);
        this.publicHost = ServerListing.normalizeHost(publicHost);
        if (publicPort != 0 && (publicPort < 1024 || publicPort > 65535)) {
            throw new IllegalArgumentException("Invalid public room port");
        }
        if (!this.publicHost.isEmpty()) {
            ServerListing.directUri(this.publicHost, publicPort == 0 ? 8766 : publicPort, ServerListing.Transport.TCP);
        }
        this.publicPort = publicPort;
        this.p2p = p2p;
        this.btAnnounce = btAnnounce;
        this.network = Objects.requireNonNull(network);
    }
}
