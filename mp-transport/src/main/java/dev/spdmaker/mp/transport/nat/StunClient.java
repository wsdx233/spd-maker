package dev.spdmaker.mp.transport.nat;

import dev.spdmaker.mp.transport.kcp.UdpKcpTransport;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** IPv4 binding discovery on the same UDP socket used for game traffic. */
public final class StunClient implements AutoCloseable {
    public enum Nat { OPEN, CONE, SYMMETRIC, UNKNOWN }

    private static final int MAGIC = 0x2112A442;
    private static final int HEADER = 20;
    private static final int TRANSACTION_BYTES = 12;
    private static final int MAX_PACKET = 1200;
    private static final int MAX_SERVERS = 16;
    private static final int MAX_PROBES = 6;
    private static final long ROUND_MS = 2500;
    private static final long REQUEST_MS = 800;
    private static final List<String> DEFAULT_SERVERS = Collections.unmodifiableList(Arrays.asList(
            "stun.miwifi.com:3478", "stun.chat.bilibili.com:3478", "stun.cloudflare.com:3478",
            "stun.l.google.com:19302", "stun.qq.com:3478"));

    private final UdpKcpTransport endpoint;
    private final AddressGuard guard;
    private final List<Host> servers;
    private final ScheduledExecutorService clock;
    private final Consumer<List<InetSocketAddress>> listener;
    private final ThreadPoolExecutor dns = new ThreadPoolExecutor(3, 3, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(MAX_SERVERS), job -> {
        Thread thread = new Thread(job, "spd-stun-dns");
        thread.setDaemon(true);
        return thread;
    });
    private final SecureRandom random = new SecureRandom();
    // The UDP listener only authenticates replies and claims each transaction once. The clock drives rounds.
    private final ConcurrentHashMap<InetSocketAddress, Pending> pending = new ConcurrentHashMap<>();
    private volatile boolean closed;
    private ScheduledFuture<?> refresh;
    private Round round;

    StunClient(UdpKcpTransport endpoint, AddressGuard guard, List<String> servers,
               ScheduledExecutorService clock, Consumer<List<InetSocketAddress>> listener) {
        this.endpoint = endpoint;
        this.guard = guard;
        this.servers = new ArrayList<>();
        for (String entry : servers) {
            Host host = Host.parse(entry);
            if (host != null) this.servers.add(host);
            if (this.servers.size() == MAX_SERVERS) break;
        }
        this.clock = clock;
        this.listener = listener;
    }

    public static List<String> defaultServers() {
        return DEFAULT_SERVERS;
    }

    synchronized void start() {
        if (closed || refresh != null) return;
        endpoint.stunListener(this::received);
        refresh = clock.scheduleWithFixedDelay(this::probe, 0, 20, TimeUnit.SECONDS);
    }

    private void probe() {
        if (closed) return;
        InetAddress bind = endpoint.address().getAddress();
        if (servers.isEmpty() || (bind instanceof Inet6Address && !bind.isAnyLocalAddress())) {
            listener.accept(Collections.emptyList());
            return;
        }
        Round current = new Round(servers.size());
        round = current;
        current.timeout = clock.schedule(() -> finish(current), ROUND_MS, TimeUnit.MILLISECONDS);
        synchronized (this) {
            if (closed) return;
            dns.purge();
            for (Host server : servers) {
                try {
                    current.resolutions.add(dns.submit(() -> {
                        // The guard returns resolved targets. Re-check before use, including test/custom resolvers.
                        List<InetSocketAddress> resolved;
                        try {
                            resolved = guard.resolveInfrastructure(server.name, server.port);
                        } catch (IOException | SecurityException ignored) {
                            resolved = Collections.emptyList();
                        }
                        List<InetSocketAddress> addresses = resolved;
                        run(() -> resolved(current, server.name, addresses));
                    }));
                } catch (RejectedExecutionException saturated) {
                    run(() -> resolved(current, server.name, Collections.emptyList()));
                }
            }
        }
    }

    private void resolved(Round current, String host, List<InetSocketAddress> addresses) {
        if (closed || current != round) return;
        current.resolving--;
        for (InetSocketAddress target : addresses) {
            if (current.serverIps.size() >= MAX_PROBES) break;
            if (target.getAddress() instanceof Inet4Address && guard.allowsResolvedInfrastructure(host, target)
                    && current.serverIps.add(target.getAddress())) {
                current.targets.addLast(target);
            }
        }
        pump(current);
    }

    private void pump(Round current) {
        while (!current.targets.isEmpty() && pending.size() + current.replies.size() < 2) {
            InetSocketAddress target = current.targets.removeFirst();
            byte[] transaction = new byte[TRANSACTION_BYTES];
            random.nextBytes(transaction);
            Pending probe = new Pending(transaction);
            synchronized (this) {
                if (closed) return;
                pending.put(target, probe);
                endpoint.sendStun(target, bindingRequest(transaction));
                probe.timeout = clock.schedule(() -> {
                    if (pending.remove(target, probe)) pump(current);
                }, REQUEST_MS, TimeUnit.MILLISECONDS);
            }
        }
        if (current.replies.size() == 2 || (pending.isEmpty() && current.resolving == 0)) finish(current);
    }

    private void received(InetSocketAddress source, byte[] packet) {
        Pending probe = pending.get(source);
        if (closed || probe == null || probe.accepted.get()) return;
        InetSocketAddress mapped = bindingResponse(packet, probe.transaction);
        if (mapped != null && mapped.getAddress() instanceof Inet4Address
                && guard.allows(mapped, false) && probe.accepted.compareAndSet(false, true)) {
            run(() -> {
                if (closed || !pending.remove(source, probe)) return;
                probe.timeout.cancel(false);
                Round current = round;
                current.replies.add(mapped);
                pump(current);
            });
        }
    }

    private void finish(Round current) {
        if (round != current) return;
        round = null;
        current.timeout.cancel(false);
        for (Future<?> resolution : current.resolutions) resolution.cancel(true);
        for (Pending probe : pending.values()) probe.timeout.cancel(false);
        pending.clear();
        if (!closed) listener.accept(current.replies);
    }

    private void run(Runnable task) {
        if (closed) return;
        try {
            clock.execute(task);
        } catch (RejectedExecutionException ignored) {
            // The gatherer was closed between the check and dispatch.
        }
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        if (refresh != null) {
            refresh.cancel(false);
            endpoint.stunListener(null);
        }
        dns.shutdownNow();
    }

    static byte[] bindingRequest(byte[] transaction) {
        if (transaction.length != TRANSACTION_BYTES) throw new IllegalArgumentException("STUN transaction length");
        return ByteBuffer.allocate(HEADER).putShort((short) 0x0001).putShort((short) 0)
                .putInt(MAGIC).put(transaction).array();
    }

    static InetSocketAddress bindingResponse(byte[] packet, byte[] transaction) {
        if (transaction.length != TRANSACTION_BYTES || packet.length < HEADER || packet.length > MAX_PACKET) return null;
        ByteBuffer data = ByteBuffer.wrap(packet);
        if (data.getShort(0) != 0x0101 || data.getInt(4) != MAGIC) return null;
        int length = data.getShort(2) & 0xffff;
        if ((length & 3) != 0 || length != packet.length - HEADER) return null;
        for (int i = 0; i < TRANSACTION_BYTES; i++) {
            if (packet[8 + i] != transaction[i]) return null;
        }
        InetSocketAddress xor = null;
        InetSocketAddress mapped = null;
        for (int pos = HEADER; pos < packet.length; ) {
            int kind = data.getShort(pos) & 0xffff;
            int size = data.getShort(pos + 2) & 0xffff;
            pos += 4;
            int padded = (size + 3) & ~3;
            if (padded > packet.length - pos) return null;
            if (kind == 0x0020 || kind == 0x0001) {
                InetSocketAddress decoded = decodeAddress(data, pos, size, kind == 0x0020);
                if (decoded == null) return null;
                if (kind == 0x0020 && xor == null) xor = decoded;
                else if (kind == 0x0001 && mapped == null) mapped = decoded;
            }
            pos += padded;
        }
        return xor == null ? mapped : xor;
    }

    private static InetSocketAddress decodeAddress(ByteBuffer data, int offset, int size, boolean xor) {
        if (size != 8 && size != 20) return null;
        int family = data.get(offset + 1) & 0xff;
        if (family != (size == 8 ? 1 : 2)) return null;
        int port = data.getShort(offset + 2) & 0xffff;
        if (xor) port ^= MAGIC >>> 16;
        if (port == 0) return null;
        byte[] address = new byte[size - 4];
        for (int i = 0; i < address.length; i++) {
            address[i] = (byte) (data.get(offset + 4 + i) ^ (xor ? data.get(4 + i) : 0));
        }
        try {
            InetAddress ip = family == 1 ? InetAddress.getByAddress(address) : Inet6Address.getByAddress(null, address, -1);
            return new InetSocketAddress(ip, port);
        } catch (UnknownHostException ignored) {
            return null;
        }
    }

    private static final class Pending {
        final byte[] transaction;
        final AtomicBoolean accepted = new AtomicBoolean();
        ScheduledFuture<?> timeout;

        Pending(byte[] transaction) {
            this.transaction = transaction;
        }
    }

    private static final class Round {
        final List<InetSocketAddress> replies = new ArrayList<>(2);
        final Set<InetAddress> serverIps = new HashSet<>();
        final ArrayDeque<InetSocketAddress> targets = new ArrayDeque<>();
        final List<Future<?>> resolutions = new ArrayList<>();
        int resolving;
        ScheduledFuture<?> timeout;

        Round(int resolving) {
            this.resolving = resolving;
        }
    }

    private static final class Host {
        final String name;
        final int port;

        Host(String name, int port) {
            this.name = name;
            this.port = port;
        }

        static Host parse(String entry) {
            if (entry == null || entry.length() > 300) return null;
            try {
                URI uri = URI.create("stun://" + entry.trim());
                int port = uri.getPort();
                if (uri.getHost() == null || port < 1 || port > 65535 || uri.getRawUserInfo() != null
                        || !uri.getRawPath().isEmpty() || uri.getRawQuery() != null || uri.getRawFragment() != null) return null;
                return new Host(uri.getHost(), port);
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
    }
}
