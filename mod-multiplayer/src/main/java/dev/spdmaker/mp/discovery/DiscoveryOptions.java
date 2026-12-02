package dev.spdmaker.mp.discovery;

import dev.spdmaker.mp.transport.nat.AddressGuard;
import dev.spdmaker.mp.transport.nat.StunClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Immutable network settings shared by the browser, P2P dialer and publisher. */
public final class DiscoveryOptions {
    public final List<URI> relays, trackers;
    public final List<String> stunServers;
    public final URI udpRelay;

    private DiscoveryOptions(List<URI> relays, List<URI> trackers, List<String> stunServers, URI udpRelay) {
        this.relays = Collections.unmodifiableList(relays);
        this.trackers = Collections.unmodifiableList(trackers);
        this.stunServers = Collections.unmodifiableList(stunServers);
        this.udpRelay = udpRelay;
    }

    public static DiscoveryOptions defaults() { return parse("", "", "", ""); }

    /** Empty fields inherit system options and then built-in defaults; a dash disables a service list. */
    public static DiscoveryOptions parse(String relays, String trackers, String stun, String udpRelay) {
        List<URI> relayUris = list(config(relays, "nostrRelays"), true, NostrDiscoveryProvider.defaultRelays());
        List<URI> trackerUris = list(config(trackers, "btTrackers"), false, UdpTrackerClient.defaultTrackers());
        String configuredStun = config(stun, "stunServers");
        List<String> stunAddresses = new ArrayList<>();
        if (configuredStun.isEmpty()) stunAddresses.addAll(StunClient.defaultServers());
        else for (URI uri : list(configuredStun, false, Collections.emptyList())) {
            if (!uri.getRawPath().isEmpty()) throw new IllegalArgumentException("Invalid STUN address");
            stunAddresses.add(uri.getRawAuthority());
        }
        String relay = config(udpRelay, "udpRelay");
        URI udp = relay.isEmpty() || relay.equals("-") ? null : service(relay, false);
        if (udp != null && (udp.getPort() < 1024 || !udp.getRawPath().isEmpty())) {
            throw new IllegalArgumentException("Invalid UDP relay address");
        }
        return new DiscoveryOptions(relayUris, trackerUris, stunAddresses, udp);
    }

    InetSocketAddress resolveRelay(AddressGuard guard) throws IOException {
        if (udpRelay == null) return null;
        List<InetSocketAddress> resolved = guard.resolve(udpRelay.getHost(), udpRelay.getPort());
        if (resolved.isEmpty()) throw new IOException("Invalid UDP relay address");
        return resolved.get(0);
    }

    private static String config(String value, String key) {
        if (value != null && !value.trim().isEmpty()) return value.trim();
        return System.getProperty("spd.server." + key, "").trim();
    }

    private static List<URI> list(String value, boolean ws, List<URI> defaults) {
        if (value.isEmpty()) return new ArrayList<>(defaults);
        if (value.equals("-")) return Collections.emptyList();
        if (value.length() > 4096) throw new IllegalArgumentException("Too many network endpoints");
        Set<URI> unique = new LinkedHashSet<>();
        for (String part : value.split(",", -1)) {
            unique.add(service(part.trim(), ws));
            if (unique.size() > 16) throw new IllegalArgumentException("Too many network endpoints");
        }
        return new ArrayList<>(unique);
    }

    private static URI service(String value, boolean ws) {
        URI uri = URI.create(!ws && !value.contains("://") ? "udp://" + value : value);
        String scheme = uri.getScheme();
        if (value.length() > 255 || uri.getHost() == null || uri.getRawUserInfo() != null
                || uri.getRawQuery() != null || uri.getRawFragment() != null || uri.getHost().contains("%")
                || (ws ? !("ws".equals(scheme) || "wss".equals(scheme)) : !"udp".equals(scheme))
                || uri.getPort() > 65535 || uri.getPort() == 0 || !ws && uri.getPort() < 1) {
            throw new IllegalArgumentException("Invalid network endpoint");
        }
        return uri;
    }
}
