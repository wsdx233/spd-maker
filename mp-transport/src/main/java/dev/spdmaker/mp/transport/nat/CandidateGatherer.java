package dev.spdmaker.mp.transport.nat;

import dev.spdmaker.mp.transport.kcp.UdpKcpTransport;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Collects local and public candidates without taking ownership of the game endpoint. */
public final class CandidateGatherer implements AutoCloseable {
    public static final class Snapshot {
        public final List<Candidate> candidates;
        public final StunClient.Nat nat;
        /** STUN-verified IPv4 egress estimate, or null if unavailable or ambiguous. Not a TCP reachability check. */
        public final InetSocketAddress mappedAddress;
        public final boolean ipv6;

        private Snapshot(List<Candidate> candidates, StunClient.Nat nat, InetSocketAddress mappedAddress, boolean ipv6) {
            this.candidates = Collections.unmodifiableList(candidates);
            this.nat = nat;
            this.mappedAddress = mappedAddress;
            this.ipv6 = ipv6;
        }
    }

    private static final int MAX_PER_LOCAL_FAMILY = 2;
    private final InetSocketAddress bind;
    private final AddressGuard guard;
    private final StunClient stun;
    private final UpnpMapper upnp;
    private final ScheduledThreadPoolExecutor clock = new ScheduledThreadPoolExecutor(1, job -> {
        Thread thread = new Thread(job, "spd-nat-gather");
        thread.setDaemon(true);
        return thread;
    });
    private final CompletableFuture<Snapshot> initial = new CompletableFuture<>();
    private List<InetAddress> local = Collections.emptyList();
    private List<InetSocketAddress> reflected = Collections.emptyList();
    private InetSocketAddress mappedByUpnp;
    private boolean localDone, stunDone, upnpDone, started, closed;
    private volatile Snapshot snapshot = new Snapshot(Collections.emptyList(), StunClient.Nat.UNKNOWN, null, false);

    public CandidateGatherer(UdpKcpTransport endpoint, AddressGuard guard, List<String> stunServers) {
        this(endpoint, guard, stunServers, true);
    }

    public CandidateGatherer(UdpKcpTransport endpoint, AddressGuard guard, List<String> stunServers,
                             boolean mapUpnp) {
        this.bind = endpoint.address();
        this.guard = Objects.requireNonNull(guard, "guard");
        this.stun = new StunClient(endpoint, guard, stunServers == null ? StunClient.defaultServers() : stunServers,
                clock, this::reflected);
        this.upnp = mapUpnp ? new UpnpMapper(bind, guard, this::mappedByUpnp) : null;
        this.upnpDone = !mapUpnp;
        clock.setRemoveOnCancelPolicy(true);
        clock.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
    }

    public synchronized void start() {
        if (started || closed) return;
        started = true;
        clock.execute(this::findLocal);
        clock.schedule(() -> initial.complete(snapshot), 3500, TimeUnit.MILLISECONDS);
        stun.start();
        if (upnp != null) upnp.start();
    }

    public CompletableFuture<Snapshot> initial() {
        return initial;
    }

    public Snapshot snapshot() {
        return snapshot;
    }

    private void findLocal() {
        List<InetAddress> addresses = new ArrayList<>();
        InetAddress bound = bind.getAddress();
        if (!bound.isAnyLocalAddress()) {
            addresses.add(bound);
        } else {
            try {
                Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
                while (interfaces != null && interfaces.hasMoreElements()) {
                    NetworkInterface iface = interfaces.nextElement();
                    if (!iface.isUp() || iface.isLoopback()) continue;
                    Enumeration<InetAddress> ips = iface.getInetAddresses();
                    while (ips.hasMoreElements()) addresses.add(ips.nextElement());
                }
            } catch (SocketException | SecurityException ignored) {
                // Other candidates are available even if interface enumeration is unavailable.
            }
        }
        Snapshot ready;
        synchronized (this) {
            if (closed) return;
            local = addresses;
            localDone = true;
            ready = publish();
        }
        if (ready != null) initial.complete(ready);
    }

    private void reflected(List<InetSocketAddress> addresses) {
        Snapshot ready;
        synchronized (this) {
            if (closed) return;
            reflected = addresses;
            stunDone = true;
            ready = publish();
        }
        if (ready != null) initial.complete(ready);
    }

    private void mappedByUpnp(InetSocketAddress address) {
        synchronized (this) {
            if (!closed) clock.execute(() -> acceptUpnp(address));
        }
    }

    private void acceptUpnp(InetSocketAddress address) {
        Snapshot ready;
        synchronized (this) {
            if (closed) return;
            mappedByUpnp = address;
            upnpDone = true;
            ready = publish();
        }
        if (ready != null) initial.complete(ready);
    }

    private Snapshot publish() {
        Map<InetSocketAddress, Candidate> candidates = new LinkedHashMap<>();
        int lan = 0;
        int ipv6 = 0;
        for (InetAddress ip : local) {
            if (lan == MAX_PER_LOCAL_FAMILY) break;
            if (!(ip instanceof Inet4Address) || (!ip.isSiteLocalAddress() && !ip.isLoopbackAddress())) continue;
            InetSocketAddress address = new InetSocketAddress(ip, bind.getPort());
            if ((AddressGuard.isPrivate(ip) || guard.allows(address, true))
                    && add(candidates, Candidate.Type.LAN, address)) lan++;
        }
        for (InetAddress ip : local) {
            if (ipv6 == MAX_PER_LOCAL_FAMILY) break;
            if (!(ip instanceof Inet6Address)) continue;
            InetSocketAddress address = new InetSocketAddress(ip, bind.getPort());
            if (guard.allows(address, false) && add(candidates, Candidate.Type.IPV6, address)) ipv6++;
        }
        if (mappedByUpnp != null) add(candidates, Candidate.Type.UPNP, mappedByUpnp);
        for (InetSocketAddress address : reflected) add(candidates, Candidate.Type.STUN, address);
        InetSocketAddress egress = reflected.isEmpty() ? null : reflected.get(0);
        if (reflected.size() == 2 && !egress.getAddress().equals(reflected.get(1).getAddress())) egress = null;
        snapshot = new Snapshot(new ArrayList<>(candidates.values()), classify(bind, local, reflected), egress, ipv6 != 0);
        return localDone && stunDone && upnpDone ? snapshot : null;
    }

    private static boolean add(Map<InetSocketAddress, Candidate> candidates, Candidate.Type type, InetSocketAddress address) {
        if (candidates.containsKey(address)) return false;
        candidates.put(address, new Candidate(type, address));
        return true;
    }

    static StunClient.Nat classify(InetSocketAddress bind, List<InetAddress> local, List<InetSocketAddress> reflected) {
        if (reflected.isEmpty()) return StunClient.Nat.UNKNOWN;
        InetSocketAddress first = reflected.get(0);
        if (reflected.size() >= 2 && !first.equals(reflected.get(1))) return StunClient.Nat.SYMMETRIC;
        if (first.getPort() == bind.getPort() && local.contains(first.getAddress())) return StunClient.Nat.OPEN;
        return reflected.size() >= 2 ? StunClient.Nat.CONE : StunClient.Nat.UNKNOWN;
    }

    @Override public void close() {
        synchronized (this) {
            if (closed) return;
            closed = true;
        }
        stun.close();
        if (upnp != null) upnp.close();
        clock.shutdown();
        initial.complete(snapshot);
    }
}
