package dev.spdmaker.mp.transport.kcp;

import dev.spdmaker.mp.transport.NettyTransport;
import dev.spdmaker.mp.transport.nat.AddressGuard;
import dev.spdmaker.mp.transport.nat.Candidate;
import dev.spdmaker.mp.transport.nat.UdpHolePuncher;
import dev.spdmaker.mp.transport.nat.UdpHolePuncher.Path;
import dev.spdmaker.mp.transport.nat.UdpRelayClient;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.StandardProtocolFamily;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.DatagramChannel;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.UnsupportedAddressTypeException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeoutException;

/** Shared UDP endpoint. STUN, SPDP, SPDK and optional SPDR all use the bound port. */
public final class UdpKcpTransport implements NettyTransport.Endpoint {
    private static final int KCP_MAGIC = 0x5350444b;
    private static final int STUN_COOKIE = 0x2112a442;
    private static final int KCP_HEADER = 8; // magic and big-endian conv; KCP itself is little-endian
    private static final int MTU = 1200;
    private static final int KCP_MTU = MTU - KCP_HEADER - UdpRelayClient.HEADER;
    private static final int MAX_ATTEMPTS = 4, MAX_CANDIDATES = 16, MAX_PEERS = 48;
    private static final int MAX_APPLICATION_WRITES = 16, MAX_STUN_WRITES = 32;
    private static final int TICK_MS = 15, KEEPALIVE_MS = 3_000, IDLE_MS = 15_000, CLOSE_DRAIN_MS = 750;
    private static final int READ_BUDGET = 64;

    @FunctionalInterface
    public interface DatagramListener {
        /** Called on the UDP worker with an owned datagram. Return promptly. */
        void received(InetSocketAddress source, byte[] datagram);
    }

    private final DatagramChannel channel, ipv4Fallback;
    private final InetSocketAddress address;
    private final Selector selector;
    private final int maxFrame;
    private final NettyTransport.Listener listener;
    private final AddressGuard guard;
    private final ByteBuffer incoming = ByteBuffer.allocateDirect(MTU + 1);
    private final ByteBuffer outgoing = ByteBuffer.allocateDirect(MTU);
    private final ArrayBlockingQueue<Attempt> submissions = new ArrayBlockingQueue<>(MAX_ATTEMPTS);
    private final ArrayBlockingQueue<Datagram> stunWrites = new ArrayBlockingQueue<>(MAX_STUN_WRITES);
    private final Object admission = new Object();
    private final Map<Integer, Attempt> attempts = new HashMap<>();
    private final Map<Integer, UdpPeer> peers = new HashMap<>();
    private volatile DatagramListener stunListener;
    private volatile InetSocketAddress relay;
    private volatile boolean stopping;
    private int admitted;

    private UdpKcpTransport(DatagramChannel channel, DatagramChannel ipv4Fallback, InetSocketAddress address,
                            Selector selector, int maxFrame, NettyTransport.Listener listener, AddressGuard guard) {
        this.channel = channel;
        this.ipv4Fallback = ipv4Fallback;
        this.address = address;
        this.selector = selector;
        this.maxFrame = maxFrame;
        this.listener = listener;
        this.guard = guard;
    }

    /** Bind a wildcard for all available families, or an explicit address to restrict the interface. */
    public static UdpKcpTransport bind(InetSocketAddress bind, int maxFrame, NettyTransport.Listener listener,
                                       AddressGuard guard) throws IOException {
        Objects.requireNonNull(bind, "bind");
        Objects.requireNonNull(listener, "listener");
        Objects.requireNonNull(guard, "guard");
        if (bind.isUnresolved()) throw new IOException("Unresolved UDP bind: " + bind);
        if (maxFrame < 1 || maxFrame > (KCP_MTU - KcpCore.HEADER) * 256) {
            throw new IllegalArgumentException("Invalid maximum frame size");
        }
        DatagramChannel channel = null, fallback = null;
        Selector selector = null;
        boolean running = false;
        try {
            channel = DatagramChannel.open(); // platform default is a dual-stack socket where available
            channel.socket().bind(bind);
            InetSocketAddress local = (InetSocketAddress) channel.socket().getLocalSocketAddress();
            selector = Selector.open();
            channel.configureBlocking(false);
            channel.register(selector, SelectionKey.OP_READ);
            if (local.getAddress().isAnyLocalAddress() && local.getAddress() instanceof Inet6Address) {
                fallback = ipv4IfNotCovered(local.getPort(), selector);
            }
            UdpKcpTransport endpoint = new UdpKcpTransport(channel, fallback, local, selector, maxFrame, listener, guard);
            Thread worker = new Thread(endpoint::run, "spd-udp-" + local.getPort());
            worker.setDaemon(true);
            worker.start();
            running = true;
            return endpoint;
        } finally {
            if (!running) {
                closeQuietly(fallback);
                closeQuietly(channel);
                closeQuietly(selector);
            }
        }
    }

    private static DatagramChannel ipv4IfNotCovered(int port, Selector selector) {
        DatagramChannel extra = null;
        boolean registered = false;
        try {
            // No SO_REUSEADDR: the bind cannot succeed if the first socket already covers IPv4.
            extra = DatagramChannel.open(StandardProtocolFamily.INET);
            extra.socket().bind(new InetSocketAddress(InetAddress.getByAddress(new byte[4]), port));
            extra.configureBlocking(false);
            extra.register(selector, SelectionKey.OP_READ);
            registered = true;
            return extra;
        } catch (IOException | UnsupportedOperationException | LinkageError unavailable) {
            // Port already covered, IPv4 is unavailable, or this platform only exposes the default socket family.
            return null;
        } finally {
            if (!registered) closeQuietly(extra);
        }
    }

    @Override public InetSocketAddress address() { return address; }

    /** Set the opt-in pinned relay for new attempts; null disables relay fallback. */
    public void relay(InetSocketAddress pinned) {
        if (pinned != null && !guard.allowsInfrastructure(pinned)
                && !(pinned.getPort() > 0 && AddressGuard.isFakeIp(pinned.getAddress()))) {
            throw new IllegalArgumentException("UDP relay address is not allowed");
        }
        relay = pinned;
    }

    /**
     * Negotiate a single route with a peer whose nonce and candidates came from authenticated signaling.
     * Only the initiator can nominate a route. The listener opens before the future is completed.
     */
    public CompletableFuture<NettyTransport.Peer> punch(byte[] nonce, int conv, List<Candidate> remote,
                                                       boolean initiator) {
        Objects.requireNonNull(nonce, "nonce");
        Objects.requireNonNull(remote, "remote");
        if (nonce.length != UdpHolePuncher.NONCE_BYTES || remote.size() > MAX_CANDIDATES) {
            throw new IllegalArgumentException("Invalid punch nonce or candidate list");
        }
        List<Candidate> ordered = new ArrayList<>(remote);
        ordered.sort(Comparator.comparingInt(candidate -> candidate.type.ordinal()));
        LinkedHashSet<InetSocketAddress> direct = new LinkedHashSet<>();
        for (Candidate candidate : ordered) {
            if (guard.allows(candidate.address, candidate.type == Candidate.Type.LAN)) direct.add(candidate.address);
        }
        InetSocketAddress pinned = relay;
        CompletableFuture<NettyTransport.Peer> future = new CompletableFuture<>();
        synchronized (admission) {
            if (stopping) future.completeExceptionally(new ClosedChannelException());
            else if (admitted >= MAX_ATTEMPTS) future.completeExceptionally(new IOException("Too many UDP attempts"));
            else if (direct.isEmpty() && pinned == null) {
                future.completeExceptionally(new IOException("No allowed UDP candidates"));
            } else {
                admitted++;
                submissions.add(new Attempt(nonce.clone(), conv, new ArrayList<>(direct), pinned, initiator, future));
                selector.wakeup();
            }
        }
        return future;
    }

    /** True for direct, selected IPv6 paths (not an IPv6 hop to a relay). */
    public boolean viaIpv6(NettyTransport.Peer peer) {
        if (!(peer instanceof UdpPeer)) return false;
        UdpPeer udp = (UdpPeer) peer;
        return udp.owner() == this && !udp.path.relayed && udp.path.address.getAddress() instanceof Inet6Address;
    }

    public void stunListener(DatagramListener listener) {
        synchronized (admission) {
            if (!stopping) stunListener = listener;
        }
    }

    /** Queue an RFC 5389 datagram for an allowed service; invalid or excess datagrams are dropped. */
    public void sendStun(InetSocketAddress target, byte[] datagram) {
        if (stopping || datagram.length > MTU || !isStun(ByteBuffer.wrap(datagram))
                || (!guard.allowsInfrastructure(target)
                && !(target != null && target.getPort() > 0 && AddressGuard.isFakeIp(target.getAddress())))) return;
        synchronized (admission) {
            if (!stopping && stunWrites.offer(new Datagram(target, datagram.clone()))) selector.wakeup();
        }
    }

    @Override public void close() {
        synchronized (admission) {
            if (stopping) return;
            stopping = true;
        }
        selector.wakeup();
    }

    private void run() {
        long nextTick = now();
        IOException failure = null;
        try {
            while (!stopping) {
                long now = now();
                drainSubmissions();
                if (now >= nextTick) {
                    update(now);
                    nextTick = now + TICK_MS;
                }
                Datagram stun;
                for (int i = 0; i < MAX_STUN_WRITES && (stun = stunWrites.poll()) != null; i++) {
                    ((Buffer) outgoing).clear();
                    outgoing.put(stun.bytes);
                    write(stun.address);
                }
                if (stopping) break;
                selector.select(Math.max(1, nextTick - now()));
                Iterator<SelectionKey> selected = selector.selectedKeys().iterator();
                while (selected.hasNext() && !stopping) {
                    SelectionKey key = selected.next();
                    selected.remove();
                    if (key.isReadable()) read((DatagramChannel) key.channel());
                }
            }
        } catch (IOException networkFailure) {
            failure = networkFailure;
        } finally {
            synchronized (admission) { stopping = true; }
            for (UdpPeer peer : peers.values()) peer.disconnect(true);
            peers.clear();
            closeQuietly(ipv4Fallback);
            closeQuietly(channel);
            closeQuietly(selector);
            IOException reason = failure == null ? new ClosedChannelException() : failure;
            for (Attempt attempt : attempts.values()) reject(attempt, reason);
            attempts.clear();
            Attempt pending;
            while ((pending = submissions.poll()) != null) reject(pending, reason);
            stunWrites.clear();
            stunListener = null;
        }
    }

    private void drainSubmissions() {
        Attempt attempt;
        while ((attempt = submissions.poll()) != null) {
            if (attempt.future.isDone()) releaseAttempt();
            else if (peers.containsKey(attempt.conv) || attempts.containsKey(attempt.conv)) {
                reject(attempt, new IOException("UDP conversation already in use"));
            } else if (peers.size() + attempts.size() >= MAX_PEERS) {
                reject(attempt, new IOException("Too many UDP peers"));
            } else {
                attempts.put(attempt.conv, attempt);
            }
        }
    }

    private void update(long now) {
        Iterator<Attempt> pending = attempts.values().iterator();
        while (pending.hasNext()) {
            Attempt attempt = pending.next();
            if (attempt.future.isDone()) {
                pending.remove();
                releaseAttempt();
            } else if (attempt.puncher.expired(now)) {
                pending.remove();
                reject(attempt, new TimeoutException("UDP punch timed out"));
            } else attempt.puncher.update(now, attempt.output);
        }
        Iterator<UdpPeer> connected = peers.values().iterator();
        while (connected.hasNext()) {
            UdpPeer peer = connected.next();
            if (!peer.update(now)) {
                connected.remove();
                peer.disconnect(true);
            }
        }
    }

    private void read(DatagramChannel from) throws IOException {
        for (int i = 0; i < READ_BUDGET && !stopping; i++) {
            ((Buffer) incoming).clear();
            incoming.order(ByteOrder.BIG_ENDIAN);
            InetSocketAddress source = (InetSocketAddress) from.receive(incoming);
            if (source == null) return;
            ((Buffer) incoming).flip();
            if (incoming.remaining() >= 4 && incoming.remaining() <= MTU) receive(source, now());
        }
    }

    private void receive(InetSocketAddress source, long now) {
        boolean relayed = incoming.getInt(0) == UdpRelayClient.MAGIC;
        int offset = relayed ? UdpRelayClient.HEADER : 0;
        int length = incoming.remaining() - offset;
        if (length < 4) return;
        int magic = incoming.getInt(offset);
        if (magic == UdpHolePuncher.MAGIC && length == UdpHolePuncher.PACKET_BYTES) {
            int conv = incoming.getInt(offset + 21);
            UdpPeer peer = peers.get(conv);
            if (peer != null) {
                if (peer.matches(source, relayed)) peer.control(offset, source, relayed, now);
            } else {
                Attempt attempt = attempts.get(conv);
                if (attempt != null && !attempt.future.isDone() && (!relayed ||
                        UdpRelayClient.accepts(attempt.relay, source, incoming, attempt.nonce, attempt.initiator))) {
                    attempt.puncher.input(incoming, offset, source, relayed, now, attempt.output);
                    Path path = attempt.puncher.establishedPath();
                    if (path != null) establish(attempt, path, now);
                }
            }
        } else if (magic == KCP_MAGIC && length >= KCP_HEADER + KcpCore.HEADER) {
            UdpPeer peer = peers.get(incoming.getInt(offset + 4));
            if (peer != null && peer.matches(source, relayed)) {
                ((Buffer) incoming).position(offset + KCP_HEADER);
                if (peer.core.input(incoming, now)) peer.lastReceived = now;
                else if (peer.core.failed()) peer.abort();
            }
        } else if (!relayed && isStun(incoming)) {
            DatagramListener stun = stunListener;
            if (stun != null) {
                byte[] owned = new byte[length];
                incoming.get(owned);
                try { stun.received(source, owned); } catch (RuntimeException ignored) { }
            }
        }
    }

    private static boolean isStun(ByteBuffer packet) {
        return packet.remaining() >= 20 && (packet.get(0) & 0xc0) == 0
                && packet.getInt(4) == STUN_COOKIE
                && (packet.getShort(2) & 0xffff) == packet.remaining() - 20
                && (packet.remaining() & 3) == 0;
    }

    private void establish(Attempt attempt, Path path, long now) {
        attempts.remove(attempt.conv);
        releaseAttempt();
        if (attempt.future.isDone() || stopping) {
            attempt.future.completeExceptionally(new ClosedChannelException());
            return;
        }
        UdpPeer peer = new UdpPeer(attempt, path, now);
        peers.put(attempt.conv, peer);
        try {
            listener.opened(peer);
            if (!attempt.future.complete(peer)) peer.abort();
        } catch (RuntimeException badListener) {
            peer.abort();
            attempt.future.completeExceptionally(badListener);
        }
    }

    private void reject(Attempt attempt, Exception reason) {
        releaseAttempt();
        attempt.future.completeExceptionally(reason);
    }

    private void releaseAttempt() {
        synchronized (admission) { admitted--; }
    }

    private void startPacket(Path path, byte[] nonce, boolean initiator) {
        ((Buffer) outgoing).clear();
        outgoing.order(ByteOrder.BIG_ENDIAN);
        if (path.relayed) UdpRelayClient.encodeHeader(outgoing, nonce, initiator);
    }

    private void writeControl(Path path, byte[] nonce, boolean initiator, int conv, int type) {
        startPacket(path, nonce, initiator);
        UdpHolePuncher.encode(outgoing, type, nonce, conv);
        write(path.address);
    }

    private void write(InetSocketAddress target) {
        ((Buffer) outgoing).flip();
        try {
            DatagramChannel sender = ipv4Fallback != null && target.getAddress() instanceof Inet4Address
                    ? ipv4Fallback : channel;
            sender.send(outgoing, target);
        } catch (IOException | UnsupportedAddressTypeException dropped) {
            // A route may disappear or the OS may reject a family; normal UDP retry/expiry applies.
        }
    }

    private static long now() { return System.nanoTime() / 1_000_000L; }

    private static void closeQuietly(java.io.Closeable resource) {
        if (resource != null) try { resource.close(); } catch (IOException ignored) { }
    }

    private final class Attempt {
        final byte[] nonce;
        final int conv;
        final InetSocketAddress relay;
        final boolean initiator;
        final CompletableFuture<NettyTransport.Peer> future;
        final UdpHolePuncher puncher;
        final UdpHolePuncher.Output output = this::send;

        Attempt(byte[] nonce, int conv, List<InetSocketAddress> direct, InetSocketAddress relay, boolean initiator,
                CompletableFuture<NettyTransport.Peer> future) {
            this.nonce = nonce;
            this.conv = conv;
            this.relay = relay;
            this.initiator = initiator;
            this.future = future;
            puncher = new UdpHolePuncher(nonce, conv, direct, relay, initiator, now());
        }

        private void send(Path path, int type) { writeControl(path, nonce, initiator, conv, type); }
    }

    private final class UdpPeer implements NettyTransport.Peer, KcpCore.Output {
        final Path path;
        final byte[] nonce;
        final int conv;
        final boolean initiator;
        final UdpHolePuncher puncher;
        final UdpHolePuncher.Output controlOutput = this::sendControl;
        final KcpCore core;
        final ArrayDeque<byte[]> writes = new ArrayDeque<>();
        long lastReceived, nextKeepalive, closeBy = Long.MAX_VALUE;
        private boolean closing, aborting;

        UdpPeer(Attempt attempt, Path path, long now) {
            this.path = path;
            this.nonce = attempt.nonce;
            this.conv = attempt.conv;
            this.initiator = attempt.initiator;
            this.puncher = attempt.puncher;
            this.lastReceived = now;
            this.nextKeepalive = now + KEEPALIVE_MS;
            this.core = new KcpCore(conv, KCP_MTU, maxFrame, this, this::deliver);
        }

        UdpKcpTransport owner() { return UdpKcpTransport.this; }

        @Override public void send(byte[] payload) {
            if (payload.length == 0 || payload.length > maxFrame) throw new IllegalArgumentException("Invalid frame size");
            synchronized (writes) {
                if (closing || stopping) return;
                if (writes.size() == MAX_APPLICATION_WRITES) aborting = closing = true;
                else writes.add(payload);
            }
            selector.wakeup();
        }

        @Override public void close() {
            synchronized (writes) { closing = true; }
            selector.wakeup();
        }

        void abort() {
            synchronized (writes) { aborting = closing = true; }
        }

        void disconnect(boolean notifyRemote) {
            synchronized (writes) {
                aborting = closing = true;
                writes.clear();
            }
            core.close();
            if (notifyRemote) sendControl(path, UdpHolePuncher.CLOSE);
            try { listener.closed(this); } catch (RuntimeException ignored) { }
        }

        boolean update(long now) {
            synchronized (writes) {
                if (aborting || now - lastReceived >= IDLE_MS) return false;
                if (closing && closeBy == Long.MAX_VALUE) closeBy = now + CLOSE_DRAIN_MS;
                if (now >= closeBy) return false;
                while (!writes.isEmpty() && core.hasQueueSpace()) core.send(writes.remove());
                if (closing && writes.isEmpty() && !core.hasPendingData()) return false;
            }
            core.update(now);
            if (now >= nextKeepalive) {
                nextKeepalive = now + KEEPALIVE_MS;
                sendControl(path, UdpHolePuncher.KEEPALIVE);
            }
            return true;
        }

        boolean matches(InetSocketAddress source, boolean relayed) {
            return path.matches(source, relayed) && (!relayed ||
                    UdpRelayClient.accepts(path.address, source, incoming, nonce, initiator));
        }

        void control(int offset, InetSocketAddress source, boolean relayed, long now) {
            if (!UdpHolePuncher.authenticated(incoming, offset, nonce, conv)) return;
            int type = incoming.get(offset + 4) & 0xff;
            if (type == UdpHolePuncher.CLOSE) {
                peers.remove(conv);
                disconnect(false);
            } else if (type == UdpHolePuncher.KEEPALIVE) {
                lastReceived = now;
            } else {
                puncher.input(incoming, offset, source, relayed, now, controlOutput);
            }
        }

        private void sendControl(Path path, int type) { writeControl(path, nonce, initiator, conv, type); }

        @Override public ByteBuffer startSegment() {
            startPacket(path, nonce, initiator);
            outgoing.putInt(KCP_MAGIC).putInt(conv);
            return outgoing;
        }

        @Override public void sendSegment() { write(path.address); }

        private void deliver(byte[] payload) {
            synchronized (writes) { if (closing || stopping) return; }
            try { listener.received(this, payload); } catch (RuntimeException ignored) { abort(); }
        }
    }

    private static final class Datagram {
        final InetSocketAddress address;
        final byte[] bytes;

        Datagram(InetSocketAddress address, byte[] bytes) {
            this.address = address;
            this.bytes = bytes;
        }
    }
}
