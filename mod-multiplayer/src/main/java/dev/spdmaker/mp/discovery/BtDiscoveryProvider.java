package dev.spdmaker.mp.discovery;

import dev.spdmaker.mp.discovery.MainlineDhtClient.Node;
import dev.spdmaker.mp.discovery.ServerListing.NatHint;
import dev.spdmaker.mp.discovery.ServerListing.Transport;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.transport.nat.AddressGuard;

import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Tracker and DHT discovery for direct TCP/WS rooms. The two lifecycles do not share sockets. */
public final class BtDiscoveryProvider implements DiscoveryProvider {
    private static final int TRACKERS_PER_ROUND = 5;
    private static final long DHT_PUBLISH_INTERVAL_MS = TimeUnit.MINUTES.toMillis(15);

    private final DiscoveryCache cache;
    private final Object cacheLock = new Object();
    private final AddressGuard guard;
    private final List<URI> trackers;
    private final MainlineDhtClient dht;
    private final UdpTrackerClient tracker;
    private Run discovery;
    private Run publishing;
    private ServerListing announced;
    private boolean closed;

    public BtDiscoveryProvider(DiscoveryCache cache, AddressGuard guard, List<URI> trackers) {
        this(cache, guard, trackers, MainlineDhtClient.defaultBootstrap());
    }

    public BtDiscoveryProvider(DiscoveryCache cache, AddressGuard guard, List<URI> trackers,
                               List<InetSocketAddress> bootstrap) {
        this.cache = cache;
        this.guard = guard;
        this.trackers = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (URI uri : trackers) {
            String endpoint = UdpTrackerClient.endpointKey(uri);
            if (endpoint != null && seen.add(endpoint)) this.trackers.add(uri);
        }
        dht = new MainlineDhtClient(guard, bootstrap);
        tracker = new UdpTrackerClient(guard);
    }

    @Override
    public synchronized void startDiscovery(DiscoveryListener listener) {
        if (closed) return;
        stopDiscovery();
        List<URI> selected = selectTrackers();
        Run run = new Run("browse", selected.size() + 2);
        discovery = run;
        for (URI uri : selected) {
            run.schedule(() -> run.withSocket(socket -> tracker.discover(socket, uri,
                    (transport, peer) -> found(run, listener, transport, peer, ServerListing.TRACKER))), 0);
        }
        for (Transport transport : new Transport[]{Transport.TCP, Transport.WS}) {
            run.schedule(() -> run.withSocket(socket -> saveGoodNodes(run, dht.discover(socket, transport,
                    cachedNodes(), peer -> found(run, listener, transport, peer, ServerListing.DHT)))), 0);
        }
        // All browse tasks are one-shot. An idle list holds no sockets or workers.
        run.workers.shutdown();
    }

    private void found(Run run, DiscoveryListener listener, Transport transport, InetSocketAddress peer, int source) {
        if (guard.allows(peer, false) && !run.stopped) {
            NatHint hint = MainlineDhtClient.familyMatches(peer, true) ? NatHint.IPV6 : NatHint.DIRECT;
            listener.found(new ServerListing("", peer.getAddress().getHostAddress(), peer.getPort(), transport,
                    null, hint, "", 0, Wire.Mode.GROUP, 0, Wire.Phase.LOBBY, 0, Wire.MAX_PLAYERS, 0,
                    TimeUnit.MILLISECONDS.toSeconds(System.currentTimeMillis()), source));
        }
    }

    @Override
    public synchronized void stopDiscovery() {
        if (discovery != null) discovery.stop();
        discovery = null;
    }

    @Override
    public synchronized void startPublish(PublishSpec spec) {
        updatePublish(spec);
    }

    @Override
    public synchronized void updatePublish(PublishSpec spec) {
        if (closed) return;
        if (!direct(spec)) {
            stopPublish();
            return;
        }
        ServerListing listing = spec.listing;
        if (announced != null && announced.transport == listing.transport && announced.port == listing.port
                && ipv6(announced) == ipv6(listing) && announced.host.equals(listing.host)) return;
        stopPublish();
        announced = listing;
        List<URI> selected = selectTrackers();
        Run run = new Run("publish", selected.size() + 1);
        publishing = run;
        run.workers.scheduleWithFixedDelay(() -> run.withSocket(socket -> saveGoodNodes(run,
                dht.publish(socket, listing.transport, cachedNodes(), listing.port, ipv6(listing)))),
                0, DHT_PUBLISH_INTERVAL_MS, TimeUnit.MILLISECONDS);
        for (URI uri : selected) publishTracker(run, uri, listing, 0);
    }

    private static boolean direct(PublishSpec spec) {
        if (spec == null || !spec.btAnnounce || !spec.btEligible || spec.listing == null) return false;
        ServerListing listing = spec.listing;
        return (listing.transport == Transport.TCP || listing.transport == Transport.WS)
                && (listing.natHint == NatHint.DIRECT || listing.natHint == NatHint.IPV6)
                && listing.host != null && !listing.host.isEmpty() && listing.port >= 1024 && listing.port <= 65535;
    }

    private static boolean ipv6(ServerListing listing) {
        return listing.natHint == NatHint.IPV6 || listing.host.indexOf(':') >= 0;
    }

    private void publishTracker(Run run, URI uri, ServerListing listing, long delay) {
        run.schedule(() -> {
            DatagramSocket socket = run.openSocket();
            long next = TimeUnit.SECONDS.toMillis(UdpTrackerClient.MIN_INTERVAL_SECONDS);
            if (socket != null) {
                try {
                    next = tracker.publish(socket, uri, listing.transport, listing.port, ipv6(listing));
                } finally {
                    run.release(socket);
                }
            }
            publishTracker(run, uri, listing, next);
        }, delay);
    }

    @Override
    public synchronized void stopPublish() {
        if (publishing != null) publishing.stop();
        publishing = null;
        announced = null;
    }

    @Override
    public synchronized void close() {
        closed = true;
        stopDiscovery();
        stopPublish();
    }

    private List<URI> selectTrackers() {
        List<URI> selected = new ArrayList<>(trackers);
        Collections.shuffle(selected);
        return selected.subList(0, Math.min(selected.size(), TRACKERS_PER_ROUND));
    }

    private List<Node> cachedNodes() {
        synchronized (cacheLock) {
            return cache.loadDhtNodes();
        }
    }

    private void saveGoodNodes(Run run, List<Node> good) {
        if (good.isEmpty()) return;
        synchronized (cacheLock) {
            if (run.stopped) return;
            List<Node> merged = new ArrayList<>(cache.loadDhtNodes());
            merged.addAll(good);
            cache.saveDhtNodes(dht.goodNodes(merged));
        }
    }

    private static final class Run {
        final ScheduledThreadPoolExecutor workers;
        final Set<DatagramSocket> sockets = new HashSet<>();
        volatile boolean stopped;

        Run(String task, int threads) {
            workers = new ScheduledThreadPoolExecutor(threads, job -> {
                Thread thread = new Thread(job, "MP-BT-" + task);
                thread.setDaemon(true);
                return thread;
            });
        }

        void schedule(Runnable task, long delay) {
            if (stopped) return;
            try {
                workers.schedule(task, delay, TimeUnit.MILLISECONDS);
            } catch (RejectedExecutionException shutdown) {
                // stop() won the race with a renewal.
            }
        }

        void withSocket(Consumer<DatagramSocket> work) {
            DatagramSocket socket = openSocket();
            if (socket == null) return;
            try {
                work.accept(socket);
            } finally {
                release(socket);
            }
        }

        synchronized DatagramSocket openSocket() {
            if (stopped) return null;
            try {
                DatagramSocket socket = new DatagramSocket();
                sockets.add(socket);
                return socket;
            } catch (SocketException unavailable) {
                return null;
            }
        }

        synchronized void release(DatagramSocket socket) {
            sockets.remove(socket);
            socket.close();
        }

        synchronized void stop() {
            stopped = true;
            for (DatagramSocket socket : sockets) socket.close();
            sockets.clear();
            workers.shutdownNow();
        }
    }
}
