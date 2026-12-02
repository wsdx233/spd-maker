package dev.spdmaker.mp.discovery;

import java.util.Objects;

/** Publication snapshot shared by both discovery tracks. BT eligibility is determined from the observed egress. */
public final class PublishSpec {
    public final String roomUuid;
    public final ServerListing listing;
    public final boolean btAnnounce, btEligible, ipv6, relay;

    public PublishSpec(String roomUuid, ServerListing listing, boolean btAnnounce, boolean btEligible,
                       boolean ipv6, boolean relay) {
        this.roomUuid = Objects.requireNonNull(roomUuid);
        this.listing = Objects.requireNonNull(listing);
        this.btAnnounce = btAnnounce;
        this.btEligible = btEligible;
        this.ipv6 = ipv6;
        this.relay = relay;
    }
}
