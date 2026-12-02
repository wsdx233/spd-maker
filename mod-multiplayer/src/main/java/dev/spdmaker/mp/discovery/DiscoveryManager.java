package dev.spdmaker.mp.discovery;

import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.transport.NettyTransport;
import dev.spdmaker.mp.transport.nat.AddressGuard;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Browse-only coordinator. No signaling subscription, UDP candidate gathering or room joins occur here. */
public final class DiscoveryManager implements AutoCloseable {
    private static final int MAX_ROWS = 192;
    private static final int MAX_ROUTES = MAX_ROWS * 2;
    private static final int INGRESS_LIMIT = 256;
    private static final int FRESH_SECONDS = 300;
    private static final long REFRESH_NS = TimeUnit.SECONDS.toNanos(15);
    private final DiscoveryCache cache;
    private final AddressGuard guard;
    private final Supplier<DiscoveryProvider> nostr, bt;
    private final ScheduledThreadPoolExecutor control = new ScheduledThreadPoolExecutor(1,
            task -> thread("spd-discovery", task));
    private volatile Round active;
    private boolean closed;
    private long lastRefresh;

    public DiscoveryManager(DiscoveryCache cache, DiscoveryOptions settings) {
        this(cache, settings, new AddressGuard());
    }

    private DiscoveryManager(DiscoveryCache cache, DiscoveryOptions settings, AddressGuard guard) {
        this(cache, guard, () -> new NostrDiscoveryProvider(settings.relays, Secp256k1Schnorr.generateSecret(), guard),
                () -> new BtDiscoveryProvider(cache, guard, settings.trackers));
    }

    DiscoveryManager(DiscoveryCache cache, AddressGuard guard, Supplier<DiscoveryProvider> nostr,
                     Supplier<DiscoveryProvider> bt) {
        this.cache = cache;
        this.guard = guard;
        this.nostr = nostr;
        this.bt = bt;
        control.setRemoveOnCancelPolicy(true);
    }

    /** Snapshots are immutable, produced on one worker, and can be handed off to the render thread. */
    public synchronized void startDiscovery(Consumer<List<ServerListing>> updates) {
        if (closed || active != null) return;
        Round round = new Round(updates);
        active = round;
        lastRefresh = System.nanoTime();
        control.execute(round::start);
    }

    public synchronized boolean refresh() {
        Round previous = active;
        if (closed || previous == null || System.nanoTime() - lastRefresh < REFRESH_NS) return false;
        stopDiscovery();
        startDiscovery(previous.updates);
        return true;
    }

    public synchronized void block(ServerListing listing) {
        Round round = active;
        if (round != null) control.execute(() -> round.block(listing));
    }

    public synchronized void clearBlocked() {
        if (closed) return;
        control.execute(() -> {
            cache.clearBlocked();
            Round round = active;
            if (round != null) round.changed();
        });
    }

    public synchronized void stopDiscovery() {
        if (active == null) return;
        Round round = active;
        active = null;
        round.io.shutdownNow();
        round.prober.close();
        control.execute(round::finish);
    }

    @Override public synchronized void close() {
        if (closed) return;
        stopDiscovery();
        closed = true;
        control.shutdown();
    }

    private final class Round implements DiscoveryProvider.DiscoveryListener {
        final Consumer<List<ServerListing>> updates;
        final ExecutorService io = Executors.newFixedThreadPool(AddressGuard.MAX_PROBES,
                task -> thread("spd-status-probe", task));
        final NettyTransport.Prober prober = new NettyTransport.Prober();
        final AddressGuard.ProbeBudget budget = new AddressGuard.ProbeBudget();
        final SecureRandom random = new SecureRandom();
        final AtomicInteger ingress = new AtomicInteger();
        final Map<String, ServerListing> rows = new LinkedHashMap<>(), known = new LinkedHashMap<>();
        final Map<String, Route> routes = new HashMap<>(), pinnedRoutes = new HashMap<>();
        final Map<String, Long> offline = new LinkedHashMap<>();
        final List<DiscoveryProvider> providers = new ArrayList<>(2);
        ScheduledFuture<?> beginNetwork, tidy, notify, flush;
        boolean cacheDirty;

        Round(Consumer<List<ServerListing>> updates) { this.updates = updates; }
        boolean current() { return active == this; }

        void start() {
            if (!current()) return;
            for (ServerListing cached : cache.loadServers()) {
                known.put(cached.directKey(), cached);
                onFound(cached);
            }
            emit();
            beginNetwork = control.schedule(() -> {
                if (!current()) return;
                startProvider(nostr);
                startProvider(bt);
            }, 200, TimeUnit.MILLISECONDS);
            tidy = control.scheduleAtFixedRate(this::expire, 1, 1, TimeUnit.SECONDS);
        }

        void startProvider(Supplier<DiscoveryProvider> factory) {
            try {
                DiscoveryProvider provider = factory.get();
                providers.add(provider);
                provider.startDiscovery(this);
            } catch (RuntimeException failure) {
                System.err.println("[SPD Multiplayer] Could not start a discovery provider: " + failure.getMessage());
            }
        }

        @Override public void found(ServerListing listing) { post(() -> onFound(listing)); }
        @Override public void offline(String hostPubkey, long createdAtEpochSec) {
            post(() -> onOffline(hostPubkey, createdAtEpochSec));
        }

        private void post(Runnable action) {
            int pending = ingress.incrementAndGet();
            synchronized (DiscoveryManager.this) {
                if (!current() || pending > INGRESS_LIMIT) {
                    ingress.decrementAndGet();
                    return;
                }
                control.execute(() -> {
                    ingress.decrementAndGet();
                    if (current()) action.run();
                });
            }
        }

        void onFound(ServerListing listing) {
            long now = epoch();
            boolean signed = (listing.sources & ServerListing.NOSTR) != 0;
            if (signed && (listing.hostPubkey == null || listing.updatedAtEpochSec < now - FRESH_SECONDS
                    || listing.updatedAtEpochSec > now + 60 || offline.getOrDefault(listing.id, 0L) >= listing.updatedAtEpochSec)) {
                return;
            }
            if (!signed && listing.directKey() == null) return;
            ServerListing previous = rows.get(listing.id);
            if (previous == null && rows.size() >= MAX_ROWS) return;
            if (previous != null) {
                int mask = previous.sources | listing.sources;
                // Keep the richer cache metadata while an unsigned rediscovery is being verified.
                if (signed && (!signed(previous) || listing.updatedAtEpochSec >= previous.updatedAtEpochSec)) {
                    listing = listing.withSources(mask);
                } else listing = previous.withSources(mask);
            }
            if (blocked(listing)) return;
            rows.put(listing.id, listing);
            if (listing.directKey() != null) queueRoute(listing);
            changed();
        }

        void onOffline(String key, long time) {
            if (!ServerListing.isKey(key) || time < epoch() - FRESH_SECONDS || time > epoch() + 60) return;
            ServerListing listing = rows.get(key);
            if (listing != null && signed(listing) && listing.updatedAtEpochSec > time) return;
            remember(offline, key, time);
            rows.remove(key);
            // A signed offline event speaks for its author, never all aliases of an IP/port.
            cacheDirty |= known.values().removeIf(row -> key.equals(row.hostPubkey));
            changed();
        }

        void queueRoute(ServerListing listing) {
            String key = listing.directKey();
            if (routes.containsKey(key) || routes.size() >= MAX_ROUTES || io.isShutdown()) return;
            Route route = new Route();
            routes.put(key, route);
            executeIo(() -> {
                InetSocketAddress selected = null;
                try {
                    for (InetSocketAddress address : guard.resolve(listing.host, listing.port)) {
                        // A blocked address cannot be bypassed by a DNS alias or alternate address family.
                        if (cache.blocked(address.getAddress().getHostAddress())) { selected = null; break; }
                        if (selected == null) selected = address;
                    }
                } catch (IOException | RuntimeException ignored) { }
                InetSocketAddress pin = selected;
                postResult(() -> resolved(listing, route, pin));
            });
        }

        // Bounded by MAX_ROUTES, not the provider ingress quota; a flood must not swallow probe completions.
        void postResult(Runnable action) {
            synchronized (DiscoveryManager.this) {
                if (current()) control.execute(() -> { if (current()) action.run(); });
            }
        }

        void resolved(ServerListing listing, Route route, InetSocketAddress pin) {
            if (pin == null) {
                route.finished = true;
                changed();
                return;
            }
            route.pin = pin;
            route.resolvedKey = ServerListing.routeKey(pin.getAddress().getHostAddress(), pin.getPort(), listing.transport);
            Route shared = pinnedRoutes.get(route.resolvedKey);
            if (shared != null) {
                routes.put(listing.directKey(), shared);
                changed();
                return;
            }
            pinnedRoutes.put(route.resolvedKey, route);
            // The signed identity can be blocked while its DNS request is outstanding.
            if (blocked(listing) || offline.containsKey(listing.id) && !rows.containsKey(listing.id)) {
                route.finished = true;
                changed();
                return;
            }
            executeIo(() -> {
                Wire.StatusReply status = null;
                long ping = -1;
                if (current() && !blocked(listing) && !cache.blocked(pin.getAddress().getHostAddress())) {
                    try (AddressGuard.Permit permit = budget.tryAcquire(pin)) {
                        if (permit != null && current()) {
                            long nonce = random.nextLong();
                            NettyTransport.ProbeResult result = prober.probe(listing.endpoint(), pin,
                                    Wire.encode(new Wire.StatusQuery(nonce, Wire.VERSION)),
                                    AddressGuard.PROBE_TIMEOUT_MS, Wire.MAX_STATUS_FRAME);
                            Wire.Packet packet = Wire.decode(result.reply);
                            if (packet instanceof Wire.StatusReply && ((Wire.StatusReply) packet).nonce == nonce) {
                                status = (Wire.StatusReply) packet;
                                ping = result.rttMs;
                            }
                        }
                    } catch (IOException | RuntimeException ignored) { /* no automatic retry */ }
                }
                Wire.StatusReply accepted = status;
                long rtt = ping;
                postResult(() -> {
                    route.status = accepted;
                    route.ping = rtt;
                    route.finished = true;
                    changed();
                });
            });
            changed();
        }

        void executeIo(Runnable task) {
            synchronized (DiscoveryManager.this) { if (current()) io.execute(task); }
        }

        boolean blocked(ServerListing listing) { return cache.blocked(listing.hostPubkey) || cache.blocked(listing.host); }

        void block(ServerListing listing) {
            Set<String> keys = new LinkedHashSet<>();
            keys.add(listing.hostPubkey);
            keys.add(listing.host);
            // A P2P fallback may still have a direct alias; block that alias too.
            ServerListing full = rows.get(listing.id);
            if (full != null && full.directKey() != null) keys.add(full.host);
            Route route = full == null ? null : routes.get(full.directKey());
            if (route != null && route.pin != null) keys.add(route.pin.getAddress().getHostAddress());
            cache.block(keys);
            cacheDirty |= known.values().removeIf(this::blocked);
            changed();
        }

        void expire() {
            if (!current()) return;
            long old = epoch() - FRESH_SECONDS;
            boolean removed = rows.values().removeIf(row -> signed(row) && row.updatedAtEpochSec < old);
            offline.values().removeIf(time -> time < old);
            long transientCutoff = epoch() - 600;
            removed |= rows.values().removeIf(row -> !signed(row) && (row.sources & ServerListing.CACHE) == 0
                    && row.updatedAtEpochSec < transientCutoff);
            if (removed) changed();
        }

        void changed() {
            if (current() && (notify == null || notify.isDone())) notify = control.schedule(this::emit, 35, TimeUnit.MILLISECONDS);
        }

        void emit() {
            if (!current()) return;
            List<ServerListing> found = new ArrayList<>(rows.values());
            found.sort(Comparator.comparingInt(row -> signed(row) ? 0 : (row.sources & ServerListing.CACHE) != 0 ? 1 : 2));
            Map<String, ServerListing> foundRoutes = new LinkedHashMap<>();
            long now = epoch();
            for (ServerListing listing : found) {
                if (blocked(listing) || signed(listing) && listing.updatedAtEpochSec < now - FRESH_SECONDS) continue;
                String rawKey = listing.directKey();
                Route route = routes.get(rawKey);
                String pinKey = route == null ? null : route.resolvedKey;
                if (route != null && route.pin != null && cache.blocked(route.pin.getAddress().getHostAddress())) {
                    cacheDirty |= known.remove(rawKey) != null;
                    continue;
                }
                ServerListing shown = listing;
                if (rawKey != null) {
                    if (route != null && route.status != null) {
                        shown = shown.verified(route.status, route.ping);
                    } else if (route != null && route.finished) {
                        cacheDirty |= known.remove(rawKey) != null;
                        if (!signed(listing) || listing.p2pHint == null) continue;
                        shown = listing.p2pFallback();
                    } else if ((listing.sources & ServerListing.CACHE) == 0
                            && (!signed(listing) || route == null || route.pin == null)) {
                        continue; // Unsigned BT/Tracker peers must pass StatusReply verification before appearing.
                    }
                }
                String key = shown.directKey() == null ? shown.id : pinKey == null ? rawKey : pinKey;
                ServerListing earlier = foundRoutes.get(key);
                foundRoutes.put(key, earlier == null ? shown : earlier.withSources(earlier.sources | shown.sources));
            }
            for (ServerListing server : foundRoutes.values()) {
                if (server.verifyState != ServerListing.VerifyState.VERIFIED) continue;
                ServerListing previous = known.get(server.directKey());
                if (previous == null || previous.verifyState != server.verifyState || previous.pingMs != server.pingMs
                        || previous.playerCount != server.playerCount || previous.phase != server.phase
                        || previous.sources != server.sources || !previous.id.equals(server.id)) {
                    known.put(server.directKey(), server);
                    cacheDirty = true;
                }
            }
            if (cacheDirty && (flush == null || flush.isDone())) flush = control.schedule(this::flush, 250, TimeUnit.MILLISECONDS);
            List<ServerListing> sorted = new ArrayList<>(foundRoutes.values());
            sorted.sort(Comparator.comparingInt(DiscoveryManager::rank).thenComparingLong(server -> server.pingMs)
                    .thenComparing(server -> server.name, String.CASE_INSENSITIVE_ORDER).thenComparing(server -> server.id));
            updates.accept(Collections.unmodifiableList(sorted));
        }

        void flush() {
            if (!cacheDirty) return;
            cacheDirty = false;
            cache.saveServers(known.values());
        }

        void finish() {
            for (ScheduledFuture<?> event : new ScheduledFuture<?>[] {beginNetwork, tidy, notify, flush}) {
                if (event != null) event.cancel(false);
            }
            for (DiscoveryProvider provider : providers) provider.close();
            flush();
        }
    }

    private static final class Route {
        InetSocketAddress pin;
        String resolvedKey;
        Wire.StatusReply status;
        long ping;
        boolean finished;
    }

    private static boolean signed(ServerListing row) { return (row.sources & ServerListing.NOSTR) != 0; }

    private static int rank(ServerListing row) {
        if (row.verifyState == ServerListing.VerifyState.VERIFIED) return 0;
        if (row.transport == ServerListing.Transport.P2P_KCP) return 1;
        return row.verifyState == ServerListing.VerifyState.CACHED ? 2 : 3;
    }

    private static void remember(Map<String, Long> map, String key, long time) {
        map.put(key, Math.max(time, map.getOrDefault(key, 0L)));
        if (map.size() > MAX_ROUTES) {
            Iterator<String> it = map.keySet().iterator();
            it.next();
            it.remove();
        }
    }

    private static long epoch() { return System.currentTimeMillis() / 1000; }

    static Thread thread(String name, Runnable task) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        return thread;
    }
}
