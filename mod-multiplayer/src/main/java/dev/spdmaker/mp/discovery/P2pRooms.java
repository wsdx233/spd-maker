package dev.spdmaker.mp.discovery;

import dev.spdmaker.mp.protocol.RoomAddress;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.transport.NettyTransport;
import dev.spdmaker.mp.transport.kcp.UdpKcpTransport;
import dev.spdmaker.mp.transport.nat.AddressGuard;
import dev.spdmaker.mp.transport.nat.Candidate;
import dev.spdmaker.mp.transport.nat.CandidateGatherer;
import dev.spdmaker.mp.transport.nat.UdpHolePuncher;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** Joins only after explicit selection. After the punch, only the ordinary room protocol runs over the bound UDP port. */
public final class P2pRooms {
    private static final int GATHER_MS = 3_600;
    private static final int SIGNAL_MS = 5_500;
    private static final SecureRandom RANDOM = new SecureRandom();

    private P2pRooms() { }

    public static NettyTransport.Endpoint connect(URI target, DiscoveryCache cache, DiscoveryOptions options,
                                                  NettyTransport.Listener listener, Consumer<String> stage)
            throws IOException {
        return connect(target, cache, options, listener, stage, new AddressGuard(), new InetSocketAddress(0));
    }

    static NettyTransport.Endpoint connect(URI target, DiscoveryCache cache, DiscoveryOptions options,
                                           NettyTransport.Listener listener, Consumer<String> stage,
                                           AddressGuard guard, InetSocketAddress bind) throws IOException {
        URI uri = RoomAddress.parse(target.toString());
        if (!"p2p".equals(uri.getScheme())) throw new IOException("Expected a P2P room");
        String hostKey = uri.getRawAuthority();
        if (cache.blocked(hostKey)) throw new IOException("Public room address is not allowed");
        if (options.relays.isEmpty()) throw new IOException("No signaling relays configured");
        stage.accept("Gathering network…");
        try (NostrDiscoveryProvider signal = new NostrDiscoveryProvider(options.relays, Secp256k1Schnorr.generateSecret(), guard)) {
            Network network = new Network(bind, listener, guard, options, true);
            boolean connected = false;
            try {
                byte[] nonce = new byte[16];
                RANDOM.nextBytes(nonce);
                int conv = RANDOM.nextInt();
                CompletableFuture<NostrDiscoveryProvider.Signal> reply = new CompletableFuture<>();
                signal.startSignaling(response -> {
                    if ("ack".equals(response.action) && hostKey.equals(response.sender) && response.conv == conv
                            && MessageDigest.isEqual(nonce, response.nonce)) reply.complete(response);
                });
                CandidateGatherer.Snapshot local;
                try { local = network.gather.initial().get(GATHER_MS, TimeUnit.MILLISECONDS); }
                catch (TimeoutException timeout) { local = network.gather.snapshot(); }
                if (local.candidates.isEmpty() && !network.relay) throw new IOException("No reachable UDP candidates");
                stage.accept("Signaling host…");
                signal.sendSignal(hostKey, "req", nonce, conv, local.candidates);
                NostrDiscoveryProvider.Signal acknowledged = reply.get(SIGNAL_MS, TimeUnit.MILLISECONDS);
                for (Candidate candidate : acknowledged.candidates) {
                    if (cache.blocked(candidate.address.getAddress().getHostAddress())) {
                        throw new IOException("Public room address is not allowed");
                    }
                }
                stage.accept("Punching NAT…");
                NettyTransport.Peer peer;
                try {
                    peer = network.endpoint.punch(nonce, conv, acknowledged.candidates, true)
                            .get(UdpHolePuncher.TIMEOUT_MS + 300, TimeUnit.MILLISECONDS);
                } catch (ExecutionException | TimeoutException failed) {
                    stage.accept("NAT traversal failed (strict NAT)");
                    throw new IOException("UDP punch failed", failed);
                }
                stage.accept(network.endpoint.viaIpv6(peer) ? "Connected via IPv6" : "Connected via P2P");
                connected = true;
                return network;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("P2P connection cancelled");
            } catch (ExecutionException | TimeoutException failed) {
                throw new IOException("Could not exchange network candidates", failed);
            } finally {
                if (!connected) network.close();
            }
        }
    }

    static final class Network implements NettyTransport.Endpoint {
        final UdpKcpTransport endpoint;
        final CandidateGatherer gather;
        final boolean relay;

        Network(InetSocketAddress bind, NettyTransport.Listener listener, AddressGuard guard,
                DiscoveryOptions options, boolean allowPunch) throws IOException {
            endpoint = UdpKcpTransport.bind(bind, Wire.MAX_FRAME, listener, guard);
            boolean opened = false;
            try {
                boolean relaying = false;
                if (allowPunch && options.udpRelay != null) {
                    try {
                        InetSocketAddress pinned = options.resolveRelay(guard);
                        endpoint.relay(pinned);
                        relaying = pinned != null;
                    } catch (IOException | RuntimeException ignored) {
                        // Relay configuration must not disable IPv6 or direct NAT traversal.
                    }
                }
                relay = relaying;
                gather = new CandidateGatherer(endpoint, guard, options.stunServers, allowPunch);
                gather.start();
                opened = true;
            } finally {
                if (!opened) endpoint.close();
            }
        }

        @Override public InetSocketAddress address() { return endpoint.address(); }
        @Override public void close() { gather.close(); endpoint.close(); }
    }

    /** Handles requests already authenticated and replay-checked by Nostr. A new peer never consumes a game seat here. */
    static final class Host {
        private final DiscoveryCache cache;
        private final NostrDiscoveryProvider signal;
        private final Network network;
        private final AtomicInteger pending = new AtomicInteger();
        private long admissionSince = System.nanoTime();
        private int admissions;

        Host(DiscoveryCache cache, NostrDiscoveryProvider signal, Network network) {
            this.cache = cache;
            this.signal = signal;
            this.network = network;
        }

        void start() { signal.startSignaling(this::request); }

        // Serialized by the Nostr event worker. UDP completion only touches the atomic in-flight counter.
        private void request(NostrDiscoveryProvider.Signal request) {
            if (!"req".equals(request.action) || signal.publicKey().equals(request.sender) || cache.blocked(request.sender)
                    || request.candidates.isEmpty() && !network.relay) return;
            for (Candidate candidate : request.candidates) {
                if (cache.blocked(candidate.address.getAddress().getHostAddress())) return;
            }
            CandidateGatherer.Snapshot local = network.gather.snapshot();
            if (local.candidates.isEmpty() && !network.relay) return;
            long now = System.nanoTime();
            if (now - admissionSince >= TimeUnit.MINUTES.toNanos(1)) { admissionSince = now; admissions = 0; }
            if (admissions >= 32 || pending.get() >= 4) return;
            admissions++;
            pending.incrementAndGet();
            CompletableFuture<NettyTransport.Peer> opened = network.endpoint.punch(request.nonce, request.conv,
                    request.candidates, false);
            opened.whenComplete((peer, failure) -> pending.decrementAndGet());
            if (!opened.isCompletedExceptionally()) signal.sendSignal(request.sender, "ack", request.nonce, request.conv,
                    local.candidates);
        }
    }
}
