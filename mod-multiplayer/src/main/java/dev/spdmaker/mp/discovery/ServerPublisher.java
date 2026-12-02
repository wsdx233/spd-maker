package dev.spdmaker.mp.discovery;

import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.transport.NettyTransport;
import dev.spdmaker.mp.transport.nat.AddressGuard;
import dev.spdmaker.mp.transport.nat.Candidate;
import dev.spdmaker.mp.transport.nat.CandidateGatherer;
import dev.spdmaker.mp.transport.nat.StunClient;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Owns opt-in publication and the optional shared-port KCP listener. Never accesses live game state. */
public final class ServerPublisher implements AutoCloseable {
    public enum State { PRIVATE, STARTING, DIRECT, FRP, IPV6, P2P, STRICT_NAT, UNAVAILABLE }

    private static final NettyTransport.Listener NO_LISTENER = new NettyTransport.Listener() {
        @Override public void opened(NettyTransport.Peer peer) { peer.close(); }
        @Override public void received(NettyTransport.Peer peer, byte[] payload) { peer.close(); }
        @Override public void closed(NettyTransport.Peer peer) { }
    };

    private final DiscoveryCache cache;
    private final PublicRoomOptions options;
    private final InetSocketAddress bind;
    private final NettyTransport.Listener listener;
    private final ServerListing.Transport transport;
    private final Supplier<Wire.StatusReply> status;
    private final Consumer<Boolean> setP2pAvailable;
    private final AddressGuard guard = new AddressGuard();
    private final ScheduledThreadPoolExecutor worker = new ScheduledThreadPoolExecutor(1,
            task -> DiscoveryManager.thread("spd-room-publisher", task));
    private final boolean only;
    private final int publicPort;
    private final String roomId = UUID.randomUUID().toString();

    private volatile boolean closed, btSkipped;
    private volatile State state = State.STARTING;
    private volatile String identity;
    private P2pRooms.Network network;
    private NostrDiscoveryProvider nostr;
    private BtDiscoveryProvider bt;
    // Only the publication worker mutates the route and the last publication.
    private PublishSpec last;
    private Direct direct;
    private boolean gathering;
    private long lastResolve;

    public ServerPublisher(DiscoveryCache cache, PublicRoomOptions options, boolean websocket, InetSocketAddress bind,
                           NettyTransport.Listener listener, Supplier<Wire.StatusReply> status,
                           Consumer<Boolean> setP2pAvailable) {
        this.cache = Objects.requireNonNull(cache);
        this.options = Objects.requireNonNull(options);
        this.bind = Objects.requireNonNull(bind);
        this.listener = listener;
        this.transport = websocket ? ServerListing.Transport.WS : ServerListing.Transport.TCP;
        this.status = Objects.requireNonNull(status);
        this.setP2pAvailable = Objects.requireNonNull(setP2pAvailable);
        only = listener == null;
        publicPort = options.publicPort == 0 ? bind.getPort() : options.publicPort;
        worker.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        worker.scheduleWithFixedDelay(this::update, 0, 3, TimeUnit.SECONDS);
    }

    public static AutoCloseable announceOnly(DiscoveryCache cache, PublicRoomOptions options,
                                              boolean websocket, int defaultPort) throws IOException {
        int port = options.publicPort == 0 ? defaultPort : options.publicPort;
        if (port < 1024 || port > 65535) throw new IOException("Announce-only mode needs a public port in 1024..65535");
        if (!options.btAnnounce) throw new IOException("Announce-only mode needs spd.server.btAnnounce=true");
        return new ServerPublisher(cache, options, websocket, new InetSocketAddress(port), null,
                () -> new Wire.StatusReply(0, Wire.VERSION, "", "", Wire.Mode.GROUP, 0,
                        Wire.Phase.LOBBY, 0, Wire.MAX_PLAYERS, 0, false), ignored -> { });
    }

    public State state() { return state; }
    public boolean btSkipped() { return btSkipped; }
    public String identity() { return identity; }

    private void initialize() {
        boolean allowPunch = !only && options.p2p && !options.network.relays.isEmpty();
        if (allowPunch || !options.network.stunServers.isEmpty() && !bind.getAddress().isLoopbackAddress()) {
            try {
                P2pRooms.Network opened = new P2pRooms.Network(new InetSocketAddress(bind.getAddress(), 0),
                        allowPunch ? listener : NO_LISTENER, guard, options.network, allowPunch);
                synchronized (this) {
                    if (closed) opened.close();
                    else { network = opened; gathering = true; }
                }
            } catch (IOException | RuntimeException unavailable) { log("Could not open the UDP endpoint: " + unavailable.getMessage()); }
        }
        if (closed) return;
        if (!only && !options.network.relays.isEmpty()) {
            try {
                NostrDiscoveryProvider provider = new NostrDiscoveryProvider(options.network.relays, cache.identity(), guard);
                synchronized (this) {
                    if (closed) provider.close();
                    else {
                        nostr = provider;
                        if (network != null && allowPunch) new P2pRooms.Host(cache, provider, network).start();
                    }
                }
            } catch (IOException | RuntimeException unavailable) { log("Could not start Nostr publication: " + unavailable.getMessage()); }
        }
        synchronized (this) {
            if (!closed && options.btAnnounce) bt = new BtDiscoveryProvider(cache, guard, options.network.trackers);
        }
    }

    private boolean initialized;
    private void update() {
        try {
            if (closed) return;
            if (!initialized) { initialized = true; initialize(); }
            if (closed) return;
            CandidateGatherer.Snapshot paths = network == null ? null : network.gather.snapshot();
            boolean ready = network == null || network.gather.initial().isDone();
            long now = System.nanoTime();
            if (lastResolve == 0 || gathering && ready || now - lastResolve >= TimeUnit.SECONDS.toNanos(30)) {
                direct = findDirect(paths == null || paths.mappedAddress == null ? null : paths.mappedAddress.getAddress());
                lastResolve = now;
                if (ready) gathering = false;
            }
            if (closed) return;
            boolean offerP2p = !only && options.p2p && nostr != null && network != null
                    && (!paths.candidates.isEmpty() || network.relay);
            ServerListing.NatHint p2p = !offerP2p ? null : paths.ipv6 ? ServerListing.NatHint.IPV6
                    : wideUdp(paths) ? ServerListing.NatHint.P2P_CONE : ServerListing.NatHint.P2P_STRICT;
            Wire.StatusReply room = status.get();
            if (room.p2pAvailable != offerP2p) setP2pAvailable.accept(offerP2p);
            boolean eligible = direct != null && direct.hint != ServerListing.NatHint.FRP;
            boolean masked = options.btAnnounce && !options.publicHost.isEmpty() && !eligible;
            if (masked && !btSkipped && ready) log("Skipping BT announce: the configured publicHost is not this machine's confirmed egress (FRP/remote host). Nostr only.");
            if (ready) btSkipped = masked;
            if (direct == null && !offerP2p) {
                if (ready) state = State.UNAVAILABLE;
                if (last != null) {
                    if (nostr != null) nostr.stopPublish();
                    if (bt != null) bt.stopPublish();
                    identity = null;
                    last = null;
                }
                return;
            }
            String key = nostr == null ? null : nostr.publicKey();
            ServerListing listing = new ServerListing(room.roomName, direct == null ? "" : direct.host,
                    direct == null ? 0 : publicPort, direct == null ? ServerListing.Transport.P2P_KCP : transport,
                    key, direct == null ? p2p : direct.hint, room.gameVersion, room.protocolVersion,
                    room.mode, room.combatMode, room.phase, room.playerCount, room.maxPlayers, room.requiredModCount,
                    System.currentTimeMillis() / 1000, 0).withP2p(p2p);
            PublishSpec next = new PublishSpec(roomId, listing, options.btAnnounce, eligible,
                    offerP2p && paths.ipv6, offerP2p && network.relay);
            if (!same(last, next)) {
                if (nostr != null) {
                    if (last == null) nostr.startPublish(next);
                    else nostr.updatePublish(next);
                }
                if (bt != null) bt.updatePublish(next);
                if (only && eligible && (last == null || !last.btEligible)) log("BT announcing " + listing.endpoint());
                last = next;
            }
            identity = offerP2p ? key : null;
            state = direct != null && direct.hint == ServerListing.NatHint.FRP ? State.FRP
                    : p2p == ServerListing.NatHint.IPV6 || direct != null && direct.hint == ServerListing.NatHint.IPV6
                    ? State.IPV6 : p2p == ServerListing.NatHint.P2P_CONE ? State.P2P
                    : direct != null ? State.DIRECT : State.STRICT_NAT;
        } catch (RuntimeException failure) {
            if (!closed) { state = State.UNAVAILABLE; log("Could not update publication: " + failure.getMessage()); }
        }
    }

    private Direct findDirect(InetAddress reflected) {
        if (publicPort < 1024 || publicPort > 65535) return null;
        List<InetAddress> actual = localPublicAddresses(bind.getAddress());
        if (!options.publicHost.isEmpty()) {
            try {
                List<InetSocketAddress> resolved = guard.resolve(options.publicHost, publicPort);
                if (resolved.isEmpty()) return null;
                boolean matches = matchesEgress(resolved, reflected, actual);
                boolean v6 = resolved.get(0).getAddress() instanceof Inet6Address;
                return new Direct(options.publicHost, !matches ? ServerListing.NatHint.FRP
                        : v6 ? ServerListing.NatHint.IPV6 : ServerListing.NatHint.DIRECT);
            } catch (IOException | RuntimeException unavailable) { return null; }
        }
        for (InetAddress own : actual) {
            if (own instanceof Inet4Address && (reflected == null || own.equals(reflected))) {
                return new Direct(own.getHostAddress(), ServerListing.NatHint.DIRECT);
            }
        }
        // A STUN UDP mapping is not a TCP mapping. Advertise it only with an explicit port or in direct-only mode.
        if (reflected != null && (only || !options.p2p || options.publicPort != 0)
                && !bind.getAddress().isLoopbackAddress()) {
            return new Direct(reflected.getHostAddress(), ServerListing.NatHint.DIRECT);
        }
        for (InetAddress own : actual) if (own instanceof Inet6Address && own.getHostAddress().indexOf('%') < 0) {
            return new Direct(own.getHostAddress(), ServerListing.NatHint.IPV6);
        }
        return null;
    }

    static boolean matchesEgress(List<InetSocketAddress> addresses, InetAddress reflected, List<InetAddress> local) {
        if (addresses.isEmpty()) return false;
        for (InetSocketAddress address : addresses) {
            InetAddress ip = address.getAddress();
            if (ip instanceof Inet4Address && reflected != null ? !ip.equals(reflected) : !local.contains(ip)) return false;
        }
        return true;
    }

    private static List<InetAddress> localPublicAddresses(InetAddress bind) {
        if (!bind.isAnyLocalAddress()) return AddressGuard.isPublic(bind)
                ? Collections.singletonList(bind) : Collections.emptyList();
        List<InetAddress> result = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface iface = interfaces.nextElement();
                if (!iface.isUp() || iface.isLoopback()) continue;
                for (Enumeration<InetAddress> ips = iface.getInetAddresses(); ips.hasMoreElements();) {
                    InetAddress ip = ips.nextElement();
                    if (AddressGuard.isPublic(ip)) result.add(ip);
                }
            }
        } catch (SocketException | SecurityException ignored) { }
        return result;
    }

    private static boolean wideUdp(CandidateGatherer.Snapshot paths) {
        if (paths.nat == StunClient.Nat.CONE || paths.nat == StunClient.Nat.OPEN) return true;
        for (Candidate candidate : paths.candidates) if (candidate.type == Candidate.Type.UPNP) return true;
        return false;
    }

    private static boolean same(PublishSpec old, PublishSpec next) {
        if (old == null || old.btEligible != next.btEligible || old.ipv6 != next.ipv6 || old.relay != next.relay) return false;
        ServerListing a = old.listing, b = next.listing;
        return a.playerCount == b.playerCount && a.phase == b.phase && a.p2pHint == b.p2pHint && a.natHint == b.natHint
                && a.host.equals(b.host) && a.name.equals(b.name);
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        worker.shutdownNow();
        if (nostr != null) nostr.close();
        if (bt != null) bt.close();
        if (network != null) network.close();
        identity = null;
    }

    private static void log(String message) { System.out.println("[SPD Multiplayer] " + message); }

    private static final class Direct {
        final String host;
        final ServerListing.NatHint hint;
        Direct(String host, ServerListing.NatHint hint) { this.host = host; this.hint = hint; }
    }
}
