package dev.spdmaker.mp.discovery;

import dev.spdmaker.mp.discovery.ServerListing.Transport;
import dev.spdmaker.mp.transport.nat.AddressGuard;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Bounded, query-only Mainline DHT node (BEP 5, 32, 43). Never handles inbound requests. */
public final class MainlineDhtClient {
    static final int ALPHA = 3;
    static final int K = 8;
    static final int MAX_PACKETS = 64;
    static final int MAX_NODES = 120;
    private static final int MAX_CANDIDATES = 240;
    private static final int MAX_PEERS = 128;
    private static final int MAX_PACKET_BYTES = 4096;
    private static final long NODE_TTL_SECONDS = TimeUnit.DAYS.toSeconds(7);
    private static final int LOOKUP_MS = 5000;
    private static final int RESPONSE_MS = 650;
    private static final byte[] INFO_HASH_TCP = hash("spd-maker-mp-v1:tcp");
    private static final byte[] INFO_HASH_WS = hash("spd-maker-mp-v1:ws");

    public static final class Node {
        public final byte[] id;
        public final InetSocketAddress address;
        /** Epoch seconds at which the node last returned a matching response. */
        public final long lastSeen;

        public Node(byte[] id, InetSocketAddress address, long lastSeen) {
            if (id.length != 20) throw new IllegalArgumentException("DHT node ID must be 20 bytes");
            this.id = id.clone();
            this.address = address;
            this.lastSeen = lastSeen;
        }
    }

    private final AddressGuard guard;
    private final List<InetSocketAddress> bootstrap;
    private final SecureRandom random = new SecureRandom();
    private final byte[] id = randomBytes(20);

    public MainlineDhtClient(AddressGuard guard, List<InetSocketAddress> bootstrap) {
        this.guard = guard;
        this.bootstrap = new ArrayList<>(bootstrap);
    }

    public static List<InetSocketAddress> defaultBootstrap() {
        List<InetSocketAddress> result = new ArrayList<>();
        for (String host : Arrays.asList("router.bittorrent.com", "router.utorrent.com",
                "dht.transmissionbt.com", "dht.aelitis.com")) {
            result.add(InetSocketAddress.createUnresolved(host, 6881));
        }
        return Collections.unmodifiableList(result);
    }

    public static byte[] infoHash(Transport transport) {
        return hashFor(transport).clone();
    }

    private static byte[] hashFor(Transport transport) {
        if (transport == Transport.TCP) return INFO_HASH_TCP;
        if (transport == Transport.WS) return INFO_HASH_WS;
        throw new IllegalArgumentException("BT discovery supports TCP and WS only");
    }

    /** Returns observed good nodes; the caller owns the socket and can close it to cancel. */
    public List<Node> discover(DatagramSocket socket, Transport transport, List<Node> cached,
                               Consumer<InetSocketAddress> found) {
        return lookup(socket, hashFor(transport), cached, found, 0, null);
    }

    /** Announces the configured public game port, not the source port of the DHT socket. */
    public List<Node> publish(DatagramSocket socket, Transport transport, List<Node> cached,
                              int publicPort, boolean ipv6) {
        if (publicPort < 1024 || publicPort > 65535) throw new IllegalArgumentException("Invalid public port");
        return lookup(socket, hashFor(transport), cached, null, publicPort, ipv6);
    }

    List<Node> goodNodes(List<Node> nodes) {
        Map<InetSocketAddress, Node> latest = new HashMap<>();
        long now = nowSeconds();
        for (Node node : nodes) {
            if (node == null || node.address == null || node.lastSeen < now - NODE_TTL_SECONDS
                    || node.lastSeen > now || !guard.allows(node.address, false)) continue;
            Node old = latest.get(node.address);
            if (old == null || old.lastSeen <= node.lastSeen) latest.put(node.address, node);
        }
        List<Node> sorted = new ArrayList<>(latest.values());
        sorted.sort(Comparator.comparingLong((Node node) -> node.lastSeen).reversed());
        if (sorted.size() > MAX_NODES) return new ArrayList<>(sorted.subList(0, MAX_NODES));
        return sorted;
    }

    private List<Node> lookup(DatagramSocket socket, byte[] hash, List<Node> cached,
                              Consumer<InetSocketAddress> found, int port, Boolean ipv6) {
        Lookup lookup = new Lookup(socket, hash, found, port, ipv6);
        for (Node node : goodNodes(cached)) lookup.learn(node.id, node.address);
        try {
            lookup.run();
        } catch (IOException unavailable) {
            // Loss of this socket does not discard earlier validated replies.
        }
        return lookup.good;
    }

    private final class Lookup {
        final DatagramSocket socket;
        final byte[] hash;
        final Consumer<InetSocketAddress> found;
        final int port;
        final Boolean ipv6;
        final long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(LOOKUP_MS);
        final Map<InetSocketAddress, Contact> known = new LinkedHashMap<>();
        final Map<InetAddress, Integer> ports = new HashMap<>();
        final List<Node> good = new ArrayList<>();
        final Set<InetSocketAddress> emitted = new HashSet<>();
        final List<Contact> pending = new ArrayList<>(ALPHA);
        final DatagramPacket reply = new DatagramPacket(new byte[MAX_PACKET_BYTES + 1], MAX_PACKET_BYTES + 1);
        int sent;
        boolean bootstrapped;

        Lookup(DatagramSocket socket, byte[] hash, Consumer<InetSocketAddress> found, int port, Boolean ipv6) {
            this.socket = socket;
            this.hash = hash;
            this.found = found;
            this.port = port;
            this.ipv6 = ipv6;
        }

        void learn(byte[] nodeId, InetSocketAddress address) {
            if (address == null || address.isUnresolved() || !familyMatches(address, ipv6)
                    || (nodeId != null && Arrays.equals(nodeId, id))) return;
            if (known.containsKey(address)) return;
            InetAddress ip = address.getAddress();
            int count = ports.getOrDefault(ip, 0);
            if (count >= 2) return;
            if (known.size() == MAX_CANDIDATES) {
                // Reserve capacity for closer contacts discovered later in the walk.
                List<Contact> ordered = nearest();
                Contact last = ordered.isEmpty() ? null : ordered.get(ordered.size() - 1);
                if (last == null || last.queried || nodeId == null
                        || compareDistance(nodeId, last.id, hash) >= 0) return;
                known.remove(last.address);
                InetAddress removed = last.address.getAddress();
                ports.put(removed, ports.get(removed) - 1);
            }
            ports.put(ip, ports.getOrDefault(ip, 0) + 1);
            known.put(address, new Contact(nodeId, address));
        }

        void bootstrap() {
            bootstrapped = true;
            for (InetSocketAddress entry : bootstrap) {
                if (!active()) return;
                try {
                    List<InetSocketAddress> endpoints = entry.isUnresolved()
                            ? guard.resolveInfrastructure(entry.getHostString(), entry.getPort())
                            : Collections.singletonList(entry);
                    for (InetSocketAddress endpoint : endpoints) {
                        if (guard.allowsResolvedInfrastructure(entry.getHostString(), endpoint)) learn(null, endpoint);
                    }
                } catch (IOException unavailable) {
                    // Try the other configured seeds.
                }
            }
        }

        List<Contact> nearest() {
            List<Contact> ordered = new ArrayList<>(known.size());
            for (Contact contact : known.values()) if (!contact.failed) ordered.add(contact);
            ordered.sort((a, b) -> compareDistance(a.id, b.id, hash));
            return ordered;
        }

        boolean active() {
            return !socket.isClosed() && !Thread.currentThread().isInterrupted() && deadline - System.nanoTime() > 0;
        }

        void run() throws IOException {
            int queryBudget = port == 0 ? MAX_PACKETS : MAX_PACKETS - K;
            while (active()) {
                long now = System.nanoTime();
                pending.removeIf(contact -> {
                    if (contact.expiry - now > 0) return false;
                    contact.failed = true;
                    return true;
                });
                if (sent < queryBudget && pending.size() < ALPHA) {
                    List<Contact> ordered = nearest();
                    int knownRank = 0;
                    for (Contact contact : ordered) {
                        if (contact.id != null && ++knownRank > K) continue;
                        if (contact.queried) continue;
                        contact.queried = true;
                        contact.tx = randomBytes(8);
                        sent++;
                        try {
                            send(socket, contact.address, getPeersRequest(contact.tx, id, hash, ipv6));
                        } catch (IOException unreachable) {
                            contact.failed = true;
                            if (!active() || sent >= queryBudget) break;
                            continue;
                        }
                        contact.expiry = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(RESPONSE_MS);
                        pending.add(contact);
                        if (pending.size() == ALPHA || sent == queryBudget || !active()) break;
                    }
                }
                if (pending.isEmpty()) {
                    if (!bootstrapped && good.size() < K && sent < queryBudget) {
                        bootstrap();
                        continue;
                    }
                    break;
                }
                receive();
            }
            if (port == 0 || socket.isClosed() || Thread.currentThread().isInterrupted()) return;
            int announced = 0;
            for (Contact contact : nearest()) {
                if (contact.token == null) continue;
                try {
                    send(socket, contact.address, announceRequest(randomBytes(8), id, hash, contact.token, port));
                } catch (IOException unreachable) {
                    // The remaining token holders may still be reachable.
                }
                if (++announced == K || socket.isClosed() || Thread.currentThread().isInterrupted()) break;
            }
        }

        void receive() throws IOException {
            long until = deadline;
            for (Contact contact : pending) until = Math.min(until, contact.expiry);
            socket.setSoTimeout(timeoutUntil(until));
            reply.setLength(reply.getData().length);
            try {
                socket.receive(reply);
            } catch (SocketTimeoutException timeout) {
                return;
            }
            if (reply.getLength() > MAX_PACKET_BYTES || !active()) return;
            Contact contact = null;
            for (Contact query : pending) {
                if (query.address.equals(reply.getSocketAddress()) && query.expiry - System.nanoTime() > 0) {
                    contact = query;
                    break;
                }
            }
            if (contact == null) return;
            Response response = decodeResponse(reply.getData(), reply.getLength(), contact.tx, guard);
            if (response == null || Arrays.equals(id, response.id)
                    || (contact.id != null && !Arrays.equals(contact.id, response.id))) return;
            pending.remove(contact);
            contact.id = response.id;
            contact.token = response.readOnly ? null : response.token;
            if (!response.readOnly) good.add(new Node(response.id, contact.address, nowSeconds()));
            for (Node node : response.nodes) learn(node.id, node.address);
            if (found == null) return;
            for (InetSocketAddress peer : response.peers) {
                if (!active() || emitted.size() == MAX_PEERS) break;
                if (emitted.add(peer)) found.accept(peer);
            }
        }
    }

    private static final class Contact {
        byte[] id;
        final InetSocketAddress address;
        boolean queried;
        boolean failed;
        byte[] tx;
        byte[] token;
        long expiry;

        Contact(byte[] id, InetSocketAddress address) {
            this.id = id;
            this.address = address;
        }
    }

    static final class Response {
        final byte[] id;
        final byte[] token;
        final boolean readOnly;
        final List<Node> nodes = new ArrayList<>();
        final List<InetSocketAddress> peers = new ArrayList<>();

        Response(byte[] id, byte[] token, boolean readOnly) {
            this.id = id;
            this.token = token;
            this.readOnly = readOnly;
        }
    }

    static Response decodeResponse(byte[] bytes, int length, byte[] tx, AddressGuard guard) {
        try {
            Object decoded = Bencode.decode(bytes, 0, length);
            if (!(decoded instanceof Map<?, ?>)) return null;
            Map<?, ?> root = (Map<?, ?>) decoded;
            if (!Arrays.equals(tx, bytes(root.get("t"))) || !Arrays.equals(new byte[]{'r'}, bytes(root.get("y")))
                    || !(root.get("r") instanceof Map<?, ?>)) return null;
            Map<?, ?> r = (Map<?, ?>) root.get("r");
            byte[] nodeId = bytes(r.get("id"));
            if (nodeId == null || nodeId.length != 20) return null;
            byte[] token = bytes(r.get("token"));
            if (token != null && (token.length == 0 || token.length > 64)) token = null;
            Response response = new Response(nodeId, token, Long.valueOf(1).equals(root.get("ro")));
            compactNodes(bytes(r.get("nodes")), 4, response.nodes, guard);
            compactNodes(bytes(r.get("nodes6")), 16, response.nodes, guard);
            Object values = r.get("values");
            if (values instanceof List<?>) {
                int inspected = 0;
                for (Object v : (List<?>) values) {
                    if (++inspected > MAX_PEERS) break;
                    byte[] compact = bytes(v);
                    if (compact == null || (compact.length != 6 && compact.length != 18)) continue;
                    InetSocketAddress peer = compactAddress(compact, 0, compact.length - 2);
                    if (peer != null && guard.allows(peer, false)) response.peers.add(peer);
                }
            }
            return response;
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    private static byte[] bytes(Object value) {
        return value instanceof byte[] ? (byte[]) value : null;
    }

    private static void compactNodes(byte[] compact, int addressBytes, List<Node> nodes, AddressGuard guard) {
        int width = 20 + addressBytes + 2;
        if (compact == null || compact.length % width != 0) return;
        for (int offset = 0; offset < Math.min(compact.length, K * width); offset += width) {
            InetSocketAddress endpoint = compactAddress(compact, offset + 20, addressBytes);
            if (endpoint != null && guard.allows(endpoint, false)) {
                nodes.add(new Node(Arrays.copyOfRange(compact, offset, offset + 20), endpoint, 0));
            }
        }
    }

    static InetSocketAddress compactAddress(byte[] bytes, int offset, int addressBytes) {
        int port = ((bytes[offset + addressBytes] & 255) << 8) | (bytes[offset + addressBytes + 1] & 255);
        if (port == 0) return null;
        try {
            InetAddress ip = InetAddress.getByAddress(Arrays.copyOfRange(bytes, offset, offset + addressBytes));
            // Java normalizes IPv4-mapped IPv6. Disallow that representation in compact IPv6 entries.
            return ip.getAddress().length == addressBytes ? new InetSocketAddress(ip, port) : null;
        } catch (IOException invalid) {
            return null;
        }
    }

    static byte[] getPeersRequest(byte[] tx, byte[] id, byte[] hash, Boolean ipv6) {
        Map<String, Object> args = new HashMap<>();
        args.put("id", id);
        args.put("info_hash", hash);
        args.put("want", ipv6 == null ? Arrays.asList("n4", "n6")
                : Collections.singletonList(ipv6 ? "n6" : "n4"));
        return request(tx, "get_peers", args);
    }

    static byte[] announceRequest(byte[] tx, byte[] id, byte[] hash, byte[] token, int port) {
        Map<String, Object> args = new HashMap<>();
        args.put("id", id);
        args.put("info_hash", hash);
        args.put("implied_port", 0);
        args.put("port", port);
        args.put("token", token);
        return request(tx, "announce_peer", args);
    }

    private static byte[] request(byte[] tx, String query, Map<String, Object> args) {
        Map<String, Object> packet = new HashMap<>();
        packet.put("a", args);
        packet.put("q", query);
        packet.put("ro", 1);
        packet.put("t", tx);
        packet.put("y", "q");
        return Bencode.encode(packet);
    }

    static boolean familyMatches(InetSocketAddress address, Boolean ipv6) {
        return ipv6 == null || ipv6 == (address.getAddress().getAddress().length == 16);
    }

    private static int compareDistance(byte[] left, byte[] right, byte[] hash) {
        if (left == null) return right == null ? 0 : 1;
        if (right == null) return -1;
        for (int i = 0; i < hash.length; i++) {
            int diff = ((left[i] ^ hash[i]) & 255) - ((right[i] ^ hash[i]) & 255);
            if (diff != 0) return diff;
        }
        return 0;
    }

    static int timeoutUntil(long deadline) {
        return (int) Math.max(1L, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime()));
    }

    static void send(DatagramSocket socket, InetSocketAddress address, byte[] bytes) throws IOException {
        socket.send(new DatagramPacket(bytes, bytes.length, address));
    }

    private byte[] randomBytes(int size) {
        byte[] data = new byte[size];
        random.nextBytes(data);
        return data;
    }

    private static long nowSeconds() {
        return TimeUnit.MILLISECONDS.toSeconds(System.currentTimeMillis());
    }

    private static byte[] hash(String value) {
        try {
            return MessageDigest.getInstance("SHA-1").digest(value.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
