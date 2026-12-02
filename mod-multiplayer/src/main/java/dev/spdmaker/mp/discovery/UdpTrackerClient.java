package dev.spdmaker.mp.discovery;

import dev.spdmaker.mp.discovery.ServerListing.Transport;
import dev.spdmaker.mp.transport.nat.AddressGuard;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

/** Small BEP 15 client. The caller owns the socket; cooldown state outlives each socket and round. */
public final class UdpTrackerClient {
    static final long CONNECT_MAGIC = 0x41727101980L;
    static final int CONNECT = 0;
    static final int ANNOUNCE = 1;
    static final int ERROR = 3;
    static final long MIN_INTERVAL_SECONDS = 60;
    static final long PUBLISH_INTERVAL_SECONDS = 900;
    private static final int MAX_RESPONSE = 4096;
    private static final int RESPONSE_MS = 1250;
    private static final int NUM_WANT = 32;
    private static final List<URI> DEFAULT_TRACKERS;

    static {
        List<URI> trackers = new ArrayList<>();
        for (String url : Arrays.asList("udp://tracker.opentrackr.org:1337/announce",
                "udp://open.stealth.si:80/announce", "udp://tracker.torrent.eu.org:451/announce",
                "udp://explodie.org:6969/announce", "udp://tracker.dler.org:6969/announce",
                "udp://open.demonii.com:1337/announce", "udp://tracker.theoks.net:6969/announce",
                "udp://tracker-udp.gbitt.info:80/announce", "udp://tracker.ololosh.space:6969/announce",
                "udp://tracker.qu.ax:6969/announce", "udp://tracker.moeking.me:6969/announce",
                "udp://tracker1.bt.moack.co.kr:80/announce", "udp://exodus.desync.com:6969/announce",
                "udp://tracker.openbittorrent.com:80/announce",
                "udp://tracker.bittor.pw:1337/announce", "udp://tracker.gmi.gd:6969/announce",
                "udp://tracker.tamersunion.org:443/announce")) {
            trackers.add(URI.create(url));
        }
        DEFAULT_TRACKERS = Collections.unmodifiableList(trackers);
    }

    private final AddressGuard guard;
    private final SecureRandom random = new SecureRandom();
    private final byte[] peerId = new byte[20];
    private final int key;
    private final Map<String, Long> available = new HashMap<>();

    public UdpTrackerClient(AddressGuard guard) {
        this.guard = guard;
        random.nextBytes(peerId);
        key = random.nextInt();
    }

    public static List<URI> defaultTrackers() {
        return DEFAULT_TRACKERS;
    }

    static String endpointKey(URI uri) {
        if (uri == null || !"udp".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || uri.getPort() < 1 || uri.getPort() > 65535 || uri.getRawUserInfo() != null
                || uri.getRawQuery() != null || uri.getRawFragment() != null) return null;
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        return host + ':' + uri.getPort();
    }

    /** Browses both isolated swarms; announce port zero never advertises the client's socket. */
    public void discover(DatagramSocket socket, URI tracker, BiConsumer<Transport, InetSocketAddress> found) {
        run(socket, tracker, Arrays.asList(Transport.TCP, Transport.WS), 0, null, found);
    }

    /** Publishes one swarm. Returns milliseconds before this tracker should be retried/refreshed. */
    public long publish(DatagramSocket socket, URI tracker, Transport transport, int port, boolean ipv6) {
        if (port < 1024 || port > 65535) throw new IllegalArgumentException("Invalid public port");
        return run(socket, tracker, Collections.singletonList(transport), port, ipv6, null);
    }

    private long run(DatagramSocket socket, URI tracker, List<Transport> transports, int port, Boolean ipv6,
                     BiConsumer<Transport, InetSocketAddress> found) {
        String endpoint = endpointKey(tracker);
        if (endpoint == null || !active(socket)) return TimeUnit.SECONDS.toMillis(MIN_INTERVAL_SECONDS);
        long wait = reserve(endpoint);
        if (wait > 0) return wait;
        long interval = MIN_INTERVAL_SECONDS;
        boolean announced = false;
        try {
            InetSocketAddress target = null;
            for (InetSocketAddress address : guard.resolveInfrastructure(tracker.getHost(), tracker.getPort())) {
                if (address != null && !address.isUnresolved()
                        && guard.allowsResolvedInfrastructure(tracker.getHost(), address)
                        && MainlineDhtClient.familyMatches(address, ipv6)) {
                    target = address;
                    break;
                }
            }
            if (target != null && active(socket)) {
                DatagramPacket reply = new DatagramPacket(new byte[MAX_RESPONSE + 1], MAX_RESPONSE + 1);
                int tx = random.nextInt();
                MainlineDhtClient.send(socket, target, connectRequest(tx));
                ByteBuffer data = receive(socket, reply, target, CONNECT, tx);
                if (data != null && data.remaining() == 16 && data.getInt(0) == CONNECT) {
                    long connectionId = data.getLong(8);
                    for (Transport transport : transports) {
                        if (!active(socket)) break;
                        tx = random.nextInt();
                        MainlineDhtClient.send(socket, target, announceRequest(connectionId, tx,
                                MainlineDhtClient.infoHash(transport), peerId, key, port));
                        data = receive(socket, reply, target, ANNOUNCE, tx);
                        int addressBytes = target.getAddress().getAddress().length;
                        AnnounceResponse response = data == null ? null : decodeAnnounce(data, tx, addressBytes, guard);
                        if (response == null) continue;
                        announced = true;
                        interval = Math.max(interval, response.intervalSeconds);
                        if (found != null) {
                            for (InetSocketAddress peer : response.peers) {
                                if (!active(socket)) break;
                                found.accept(transport, peer);
                            }
                        }
                    }
                }
            }
        } catch (IOException unavailable) {
            // A failed configured endpoint does not affect other trackers.
        } finally {
            release(endpoint, interval);
        }
        if (port != 0 && announced) interval = Math.max(interval, PUBLISH_INTERVAL_SECONDS);
        return TimeUnit.SECONDS.toMillis(interval);
    }

    private synchronized long reserve(String endpoint) {
        long now = System.nanoTime();
        Long next = available.get(endpoint);
        if (next != null) {
            if (next == Long.MAX_VALUE) return TimeUnit.SECONDS.toMillis(MIN_INTERVAL_SECONDS);
            long delay = next - now;
            if (delay > 0) return Math.max(1, TimeUnit.NANOSECONDS.toMillis(delay) + 1);
        }
        available.put(endpoint, Long.MAX_VALUE);
        return 0;
    }

    private synchronized void release(String endpoint, long seconds) {
        available.put(endpoint, System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds));
    }

    private static boolean active(DatagramSocket socket) {
        return !socket.isClosed() && !Thread.currentThread().isInterrupted();
    }

    private static ByteBuffer receive(DatagramSocket socket, DatagramPacket reply, InetSocketAddress target,
                                      int action, int tx) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(RESPONSE_MS);
        while (active(socket) && deadline - System.nanoTime() > 0) {
            socket.setSoTimeout(MainlineDhtClient.timeoutUntil(deadline));
            reply.setLength(reply.getData().length);
            try {
                socket.receive(reply);
            } catch (SocketTimeoutException timeout) {
                return null;
            }
            int length = reply.getLength();
            if (!active(socket) || deadline - System.nanoTime() <= 0 || !target.equals(reply.getSocketAddress())
                    || length < 8 || length > MAX_RESPONSE) continue;
            ByteBuffer packet = ByteBuffer.wrap(reply.getData(), 0, length);
            int receivedAction = packet.getInt(0);
            if (packet.getInt(4) != tx) continue;
            if (receivedAction == ERROR) return null;
            if (receivedAction == action && (action == CONNECT ? length == 16 : length >= 20
                    && (length - 20) % (target.getAddress().getAddress().length + 2) == 0)) return packet;
        }
        return null;
    }

    static byte[] connectRequest(int tx) {
        return ByteBuffer.allocate(16).putLong(CONNECT_MAGIC).putInt(CONNECT).putInt(tx).array();
    }

    static byte[] announceRequest(long connectionId, int tx, byte[] infoHash, byte[] peerId, int key, int port) {
        if (infoHash.length != 20 || peerId.length != 20 || port < 0 || port > 65535) {
            throw new IllegalArgumentException("Invalid tracker announce parameters");
        }
        return ByteBuffer.allocate(98).putLong(connectionId).putInt(ANNOUNCE).putInt(tx)
                .put(infoHash).put(peerId)
                .putLong(0).putLong(1).putLong(0) // downloaded, left, uploaded (not a seeder)
                .putInt(0).putInt(0)             // event=none, infer IP from UDP source
                .putInt(key).putInt(port == 0 ? NUM_WANT : 0).putShort((short) port).array();
    }

    static final class AnnounceResponse {
        final long intervalSeconds;
        final List<InetSocketAddress> peers;

        AnnounceResponse(long intervalSeconds, List<InetSocketAddress> peers) {
            this.intervalSeconds = intervalSeconds;
            this.peers = peers;
        }
    }

    static AnnounceResponse decodeAnnounce(ByteBuffer packet, int tx, int addressBytes, AddressGuard guard) {
        int start = packet.position();
        int length = packet.remaining();
        int width = addressBytes + 2;
        if ((addressBytes != 4 && addressBytes != 16) || length < 20 || length > MAX_RESPONSE
                || (length - 20) % width != 0 || packet.getInt(start) != ANNOUNCE
                || packet.getInt(start + 4) != tx) return null;
        long interval = Integer.toUnsignedLong(packet.getInt(start + 8));
        List<InetSocketAddress> peers = new ArrayList<>();
        byte[] compact = new byte[width];
        ByteBuffer records = packet.duplicate();
        ((Buffer) records).position(start + 20);
        while (records.hasRemaining() && peers.size() < NUM_WANT) {
            records.get(compact);
            InetSocketAddress peer = MainlineDhtClient.compactAddress(compact, 0, addressBytes);
            if (peer != null && guard.allows(peer, false)) peers.add(peer);
        }
        return new AnnounceResponse(interval, peers);
    }
}
