package dev.spdmaker.mp.server;

import dev.spdmaker.mp.discovery.DiscoveryOptions;
import dev.spdmaker.mp.discovery.PublicRoomOptions;

import java.net.InetSocketAddress;
import java.util.Properties;

/** Shared system properties for the room authority and the standalone announcer. */
final class HeadlessSettings {
    static final String PREFIX = "spd.server.";
    static final String LOG = "[SPD Multiplayer] ";

    final String transport;
    final boolean websocket;
    final int port;
    final InetSocketAddress bind;
    final PublicRoomOptions publication;

    HeadlessSettings(Properties properties, boolean announceOnly) {
        transport = properties.getProperty(PREFIX + "transport", "tcp");
        if (!transport.equals("tcp") && !transport.equals("ws")) {
            throw new IllegalArgumentException("spd.server.transport must be tcp or ws");
        }
        websocket = transport.equals("ws");
        port = parsePort(properties.getProperty(PREFIX + "port", "8766"), "port");
        boolean publicRoom = enabled(properties, "public", false);
        String host = properties.getProperty(PREFIX + "bind");
        if (announceOnly) {
            bind = null;
        } else if (host != null) {
            bind = new InetSocketAddress(host, port);
            if (bind.isUnresolved()) throw new IllegalArgumentException("Unknown spd.server.bind address");
        } else {
            bind = publicRoom ? new InetSocketAddress(port) : new InetSocketAddress("127.0.0.1", port);
        }

        if (publicRoom || announceOnly) {
            String publicPort = properties.getProperty(PREFIX + "publicPort", "").trim();
            publication = new PublicRoomOptions(properties.getProperty(PREFIX + "name", ""),
                    properties.getProperty(PREFIX + "publicHost", ""),
                    publicPort.isEmpty() ? 0 : parsePort(publicPort, "publicPort"),
                    !announceOnly && enabled(properties, "p2p", false), enabled(properties, "btAnnounce", true),
                    DiscoveryOptions.parse(properties.getProperty(PREFIX + "nostrRelays", ""),
                            properties.getProperty(PREFIX + "btTrackers", ""),
                            properties.getProperty(PREFIX + "stunServers", ""),
                            properties.getProperty(PREFIX + "udpRelay", "")));
        } else {
            publication = null;
        }
    }

    private static boolean enabled(Properties properties, String name, boolean defaultValue) {
        return Boolean.parseBoolean(properties.getProperty(PREFIX + name, Boolean.toString(defaultValue)));
    }

    private static int parsePort(String value, String name) {
        try {
            int port = Integer.parseInt(value);
            if (port >= 0 && port <= 65535) return port;
        } catch (NumberFormatException ignored) {
            // Report the invalid setting, not an unlabelled integer parse failure.
        }
        throw new IllegalArgumentException("Invalid " + PREFIX + name + ": expected an integer from 0 to 65535");
    }

    int effectivePublicPort(int defaultPort) {
        return publication.publicPort == 0 ? defaultPort : publication.publicPort;
    }
}
