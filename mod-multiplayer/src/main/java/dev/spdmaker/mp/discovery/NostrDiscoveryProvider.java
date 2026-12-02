package dev.spdmaker.mp.discovery;

import dev.spdmaker.mp.discovery.ServerListing.NatHint;
import dev.spdmaker.mp.discovery.ServerListing.Transport;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.transport.nat.AddressGuard;
import dev.spdmaker.mp.transport.nat.Candidate;
import io.netty.util.NetUtil;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Signed public room advertisements and addressed ephemeral punch signaling. Never dials a discovered room. */
public final class NostrDiscoveryProvider implements DiscoveryProvider {
    private static final int ROOM = 30078, PUNCH = 25078;
    private static final String ROOM_TOPIC = "spd-maker-mp-v1", PUNCH_TOPIC = "spd-maker-punch-v1";
    private static final String ROOMS = "rooms", SIGNALS = "punch";
    private static final long ROOM_TTL = 300, SIGNAL_TTL = 60, CLOCK_SKEW = 15;
    private static final long OFFLINE_FLUSH_MS = 1250;
    private static final int MAX_ROOMS = 1024, MAX_NONCES = 2048, MAX_CANDIDATES = 8, MAX_PENDING = 128;
    private static final Pattern ROOM_ID = Pattern.compile("[A-Za-z0-9_-]{1,80}");
    private static final List<URI> DEFAULT_RELAYS = Collections.unmodifiableList(Arrays.asList(
            URI.create("wss://nos.lol"), URI.create("wss://relay.nostr.wirednet.jp"),
            URI.create("wss://nostr.mom"), URI.create("wss://offchain.pub"),
            URI.create("wss://relay.snort.social"), URI.create("wss://nostr.bitcoiner.social"),
            URI.create("wss://relay.damus.io"), URI.create("wss://relay.primal.net")));

    public static List<URI> defaultRelays() { return DEFAULT_RELAYS; }

    public static final class Signal {
        public final String sender, action;
        public final byte[] nonce;
        public final int conv;
        public final List<Candidate> candidates;

        private Signal(String sender, String action, byte[] nonce, int conv, List<Candidate> candidates) {
            this.sender = sender;
            this.action = action;
            this.nonce = nonce;
            this.conv = conv;
            this.candidates = Collections.unmodifiableList(candidates);
        }
    }

    private final String publicKey;
    private final byte[] secret;
    private final AddressGuard guard;
    private final NostrClient client;
    private final ScheduledThreadPoolExecutor worker = new ScheduledThreadPoolExecutor(1, NostrClient.daemon("spd-nostr-events"));
    private final AtomicInteger pending = new AtomicInteger();
    private volatile boolean closing;

    // All mutable protocol state below is confined to worker.
    private final Map<String, RoomVersion> versions = new LinkedHashMap<>();
    private final Map<String, Long> nonces = new LinkedHashMap<>();
    private DiscoveryListener discovery;
    private Consumer<Signal> signaling;
    private int discoverySession, verifies, powJobs;
    private long verifyWindow, powWindow;
    private PublishSpec publishing;
    private ScheduledFuture<?> refresh, clearOffline;
    private long lastPublishedAt;
    private boolean onlineSent;

    public NostrDiscoveryProvider(List<URI> relays, byte[] secret, AddressGuard guard) {
        this.secret = Objects.requireNonNull(secret).clone();
        publicKey = Secp256k1Schnorr.hex(Secp256k1Schnorr.publicKey(this.secret));
        this.guard = Objects.requireNonNull(guard);
        worker.setRemoveOnCancelPolicy(true);
        worker.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        client = new NostrClient(Objects.requireNonNull(relays), guard, new NostrClient.Listener() {
            @Override public void event(String subscription, Map<?, ?> event) {
                bounded(() -> receive(subscription, event));
            }

            @Override public void pow(NostrClient.Event event, int difficulty, Consumer<NostrClient.Event> send) {
                bounded(() -> {
                    long now = System.nanoTime();
                    if (now - powWindow >= TimeUnit.SECONDS.toNanos(10)) { powWindow = now; powJobs = 0; }
                    if (powJobs++ >= 8 || event.createdAt < nowSec() - SIGNAL_TTL) return;
                    NostrClient.Event mined = event.work(difficulty, NostrDiscoveryProvider.this.secret);
                    if (mined != null) send.accept(mined);
                }, event.kind == ROOM && "{\"offline\":true}".equals(event.content));
            }
        });
    }

    public String publicKey() { return publicKey; }

    @Override public void startDiscovery(DiscoveryListener listener) {
        Objects.requireNonNull(listener);
        dispatch(() -> {
            discovery = listener;
            discoverySession++;
            client.subscribe(ROOMS, filter(ROOM, ROOM_TOPIC, ROOM_TTL, 64));
        });
    }

    @Override public void stopDiscovery() {
        dispatch(() -> {
            discovery = null;
            client.unsubscribe(ROOMS);
        });
    }

    public void startSignaling(Consumer<Signal> listener) {
        Objects.requireNonNull(listener);
        dispatch(() -> {
            signaling = listener;
            Map<String, Object> filter = filter(PUNCH, PUNCH_TOPIC, SIGNAL_TTL, 32);
            filter.put("#p", Collections.singletonList(publicKey));
            client.subscribe(SIGNALS, filter);
        });
    }

    public void stopSignaling() {
        dispatch(() -> {
            signaling = null;
            client.unsubscribe(SIGNALS);
        });
    }

    private static Map<String, Object> filter(int kind, String topic, long ttl, int limit) {
        Map<String, Object> filter = object();
        filter.put("kinds", Collections.singletonList(kind));
        filter.put("#t", Collections.singletonList(topic));
        filter.put("since", nowSec() - ttl);
        filter.put("limit", limit);
        return filter;
    }

    public void sendSignal(String target, String action, byte[] nonce, int conv, List<Candidate> candidates) {
        if (!ServerListing.isKey(target) || !action(action) || nonce == null || nonce.length != 16
                || candidates == null || candidates.size() > MAX_CANDIDATES) throw new IllegalArgumentException("Invalid Nostr signal");
        List<Map<String, Object>> addresses = new ArrayList<>(candidates.size());
        for (Candidate candidate : candidates) {
            if (candidate == null || !validCandidate(candidate.type, candidate.address, true)) continue;
            Map<String, Object> address = object();
            address.put("type", candidate.type.name());
            address.put("ip", candidate.address.getAddress().getHostAddress());
            address.put("port", candidate.address.getPort());
            addresses.add(address);
        }
        Map<String, Object> content = object();
        content.put("action", action);
        content.put("nonce", Secp256k1Schnorr.hex(nonce));
        content.put("conv", conv);
        content.put("candidates", addresses);
        String json = MiniJson.stringify(content);
        bounded(() -> client.signal(NostrClient.Event.sign(publicKey, nowSec(), PUNCH,
                Arrays.asList(tag("p", target), tag("t", PUNCH_TOPIC)), json, secret)));
    }

    @Override public void startPublish(PublishSpec spec) {
        checkSpec(spec);
        dispatch(() -> {
            if (publishing != null && !publishing.roomUuid.equals(spec.roomUuid)) stopPublishing();
            publishing = spec;
            schedulePublication();
        });
    }

    @Override public void updatePublish(PublishSpec spec) {
        checkSpec(spec);
        dispatch(() -> {
            if (publishing == null || !publishing.roomUuid.equals(spec.roomUuid)) return;
            publishing = spec;
            schedulePublication();
        });
    }

    @Override public void stopPublish() { dispatch(this::stopPublishing); }

    private static void checkSpec(PublishSpec spec) {
        if (spec == null || !ROOM_ID.matcher(spec.roomUuid).matches()) throw new IllegalArgumentException("Invalid Nostr room UUID");
    }

    private void schedulePublication() {
        if (refresh != null) refresh.cancel(false);
        long delay = Math.max(0, lastPublishedAt + 1 - nowSec());
        if (delay == 0) publishSnapshot();
        else refresh = worker.schedule(this::publishSnapshot, delay, TimeUnit.SECONDS);
    }

    private void publishSnapshot() {
        if (publishing == null) return;
        long now = nowSec();
        if (now <= lastPublishedAt) { schedulePublication(); return; }
        if (clearOffline != null) {
            clearOffline.cancel(false);
            clearOffline = null;
        }
        client.listing(signRoom(publishing.roomUuid, now, roomContent(publishing)));
        lastPublishedAt = now;
        onlineSent = true;
        refresh = worker.schedule(this::publishSnapshot, 120, TimeUnit.SECONDS);
    }

    private void stopPublishing() {
        if (refresh != null) { refresh.cancel(false); refresh = null; }
        PublishSpec old = publishing;
        publishing = null;
        if (old == null || !onlineSent) return;
        onlineSent = false;
        // A replaceable offline event must beat a publication from the same second.
        lastPublishedAt = Math.max(nowSec(), lastPublishedAt + 1);
        client.listing(signRoom(old.roomUuid, lastPublishedAt, "{\"offline\":true}"));
        clearOffline = worker.schedule(() -> {
            client.listing(null);
            clearOffline = null;
        }, OFFLINE_FLUSH_MS, TimeUnit.MILLISECONDS);
    }

    private NostrClient.Event signRoom(String room, long now, String content) {
        List<List<String>> tags = Arrays.asList(tag("d", room), tag("t", ROOM_TOPIC), tag("expiration", Long.toString(now + ROOM_TTL)));
        return NostrClient.Event.sign(publicKey, now, ROOM, tags, content, secret);
    }

    private static String roomContent(PublishSpec spec) {
        ServerListing room = spec.listing;
        Map<String, Object> content = object();
        content.put("name", room.name);
        content.put("mode", room.mode.name());
        content.put("combat", room.combatMode);
        content.put("phase", room.phase.name());
        content.put("players", room.playerCount);
        content.put("maxPlayers", room.maxPlayers);
        content.put("mods", room.requiredModCount);
        content.put("gameVer", room.gameVersion);
        content.put("protoVer", room.protocolVersion);
        if (room.transport != Transport.P2P_KCP) {
            Map<String, Object> direct = object();
            direct.put("host", room.host);
            direct.put("port", room.port);
            direct.put("transport", room.transport.name());
            direct.put("hint", room.natHint.name());
            content.put("direct", direct);
        }
        NatHint nat = room.transport == Transport.P2P_KCP ? room.natHint : room.p2pHint;
        if (nat != null) {
            Map<String, Object> p2p = object();
            p2p.put("nat", nat.name());
            p2p.put("ipv6", spec.ipv6);
            p2p.put("relay", spec.relay);
            content.put("p2p", p2p);
        }
        return MiniJson.stringify(content);
    }

    private void receive(String subscription, Map<?, ?> raw) {
        boolean room = ROOMS.equals(subscription);
        if (room ? discovery == null : !SIGNALS.equals(subscription) || signaling == null) return;
        long now = nowSec();
        try {
            NostrClient.Event event = envelope(raw, room ? ROOM : PUNCH, now);
            Object parsed = MiniJson.parse(event.content);
            if (!(parsed instanceof Map)) return;
            if (room) receiveRoom(event, (Map<?, ?>) parsed, now);
            else receiveSignal(event, (Map<?, ?>) parsed, now);
        } catch (IOException | IllegalArgumentException malformed) { /* Invalid relay event, not a protocol failure. */ }
    }

    private NostrClient.Event envelope(Map<?, ?> raw, int kind, long now) throws IOException {
        String id = string(raw.get("id"), 64), sender = string(raw.get("pubkey"), 64), sig = string(raw.get("sig"), 128);
        if (!ServerListing.isKey(id) || !ServerListing.isKey(sender) || Secp256k1Schnorr.unhex(sig, 64) == null
                || integer(raw.get("kind"), kind, kind) != kind) throw invalid();
        long at = integer(raw.get("created_at"), now - (kind == ROOM ? ROOM_TTL : SIGNAL_TTL), now + (kind == ROOM ? CLOCK_SKEW : SIGNAL_TTL));
        String content = string(raw.get("content"), 4096);
        if (!(raw.get("tags") instanceof List)) throw invalid();
        List<?> rawTags = (List<?>) raw.get("tags");
        if (rawTags.size() > 12) throw invalid();
        List<List<String>> tags = new ArrayList<>(rawTags.size());
        for (Object tag : rawTags) {
            if (!(tag instanceof List) || ((List<?>) tag).isEmpty() || ((List<?>) tag).size() > 8) throw invalid();
            List<String> fields = new ArrayList<>();
            for (Object item : (List<?>) tag) fields.add(string(item, 256));
            tags.add(fields);
        }
        return new NostrClient.Event(id, sender, at, kind, tags, content, sig);
    }

    private void receiveRoom(NostrClient.Event event, Map<?, ?> data, long now) throws IOException {
        if (!ROOM_TOPIC.equals(uniqueTag(event, "t")) || !ROOM_ID.matcher(uniqueTag(event, "d")).matches()) return;
        String expiry = uniqueTag(event, "expiration");
        if (!expiry.matches("[0-9]{1,12}")) return;
        long expires = Long.parseLong(expiry);
        if (expires <= now || expires > event.createdAt + ROOM_TTL) return;
        versions.values().removeIf(version -> version.until < now);
        RoomVersion seen = versions.get(event.pubkey);
        if (seen != null && (event.createdAt < seen.time || event.createdAt == seen.time
                && (event.id.compareTo(seen.id) > 0 || event.id.equals(seen.id) && seen.session == discoverySession))) return;
        if (seen == null && versions.size() >= MAX_ROOMS) return;

        boolean offline = Boolean.TRUE.equals(data.get("offline"));
        if (offline && data.size() != 1 || !offline && data.containsKey("offline")) return;
        ServerListing room = offline ? null : readRoom(event, data);
        if (!verified(event)) return;
        // Preserve the version until the event falls out of the freshness window, even if its own expiration is earlier.
        versions.put(event.pubkey, new RoomVersion(event, discoverySession));
        if (seen != null && seen.session == discoverySession && event.createdAt == seen.time && event.content.equals(seen.content)) return;
        try {
            if (offline) discovery.offline(event.pubkey, event.createdAt);
            else discovery.found(room);
        } catch (RuntimeException listenerFailed) { /* Isolate subscriber code from relay state. */ }
    }

    private ServerListing readRoom(NostrClient.Event event, Map<?, ?> data) throws IOException {
        String name = string(data.get("name"), 64), game = string(data.get("gameVer"), 32);
        Wire.Mode mode = Wire.Mode.valueOf(string(data.get("mode"), 16));
        Wire.Phase phase = Wire.Phase.valueOf(string(data.get("phase"), 16));
        int protocol = (int) integer(data.get("protoVer"), 0, Integer.MAX_VALUE);
        int combat = (int) integer(data.get("combat"), 0, 1);
        int max = (int) integer(data.get("maxPlayers"), 1, Wire.MAX_PLAYERS);
        int players = (int) integer(data.get("players"), 0, max);
        int mods = (int) integer(data.get("mods"), 0, Wire.MAX_REQUIRED_MODS);
        String host = "";
        int port = 0;
        Transport transport = Transport.P2P_KCP;
        NatHint hint = null, p2p = null;
        if (data.containsKey("direct")) {
            if (!(data.get("direct") instanceof Map)) throw invalid();
            Map<?, ?> direct = (Map<?, ?>) data.get("direct");
            host = ServerListing.normalizeHost(string(direct.get("host"), 253));
            port = (int) integer(direct.get("port"), 1024, 65535);
            transport = Transport.valueOf(string(direct.get("transport"), 8));
            hint = NatHint.valueOf(string(direct.get("hint"), 16));
            if (transport == Transport.P2P_KCP || !directHint(hint)) throw invalid();
            InetAddress literal = literalIp(host);
            if (literal != null && !guard.allows(new InetSocketAddress(literal, port), false)) throw invalid();
            if (literal == null && (host.equals("localhost") || host.endsWith(".localhost") || host.endsWith(".local"))) throw invalid();
            // Hostnames are not resolved here. The manager resolves, rechecks and pins the address before probing.
        }
        if (data.containsKey("p2p")) {
            if (!(data.get("p2p") instanceof Map)) throw invalid();
            Map<?, ?> p2pData = (Map<?, ?>) data.get("p2p");
            p2p = NatHint.valueOf(string(p2pData.get("nat"), 16));
            if (!p2pHint(p2p) || !(p2pData.get("ipv6") instanceof Boolean) || !(p2pData.get("relay") instanceof Boolean)) throw invalid();
        }
        if (hint == null) hint = p2p;
        if (hint == null) throw invalid();
        ServerListing room = new ServerListing(name, host, port, transport, event.pubkey, hint, game, protocol,
                mode, combat, phase, players, max, mods, event.createdAt, ServerListing.NOSTR);
        return p2p == null ? room : room.withP2p(p2p);
    }

    private void receiveSignal(NostrClient.Event event, Map<?, ?> data, long now) throws IOException {
        if (!PUNCH_TOPIC.equals(uniqueTag(event, "t")) || !publicKey.equals(uniqueTag(event, "p"))) return;
        String action = string(data.get("action"), 3), nonceHex = string(data.get("nonce"), 32);
        byte[] nonce = Secp256k1Schnorr.unhex(nonceHex, 16);
        if (!action(action) || nonce == null || !(data.get("candidates") instanceof List)) return;
        int conv = (int) integer(data.get("conv"), Integer.MIN_VALUE, Integer.MAX_VALUE);
        List<?> addresses = (List<?>) data.get("candidates");
        if (addresses.size() > MAX_CANDIDATES) return;
        nonces.values().removeIf(until -> until < now);
        String replay = event.pubkey + action + nonceHex;
        if (nonces.containsKey(replay) || nonces.size() >= MAX_NONCES) return;
        List<Candidate> candidates = new ArrayList<>(addresses.size());
        for (Object address : addresses) {
            if (!(address instanceof Map)) throw invalid();
            Map<?, ?> fields = (Map<?, ?>) address;
            Candidate.Type type = Candidate.Type.valueOf(string(fields.get("type"), 8));
            InetAddress ip = literalIp(string(fields.get("ip"), 45));
            int port = (int) integer(fields.get("port"), 1, 65535);
            if (ip == null) throw invalid(); // Never perform DNS lookups on signal data.
            InetSocketAddress socket = new InetSocketAddress(ip, port);
            candidates.add(new Candidate(type, socket));
        }
        if (!verified(event)) return;
        Set<InetSocketAddress> seen = new HashSet<>();
        candidates.removeIf(candidate -> !validCandidate(candidate.type, candidate.address, false) || !seen.add(candidate.address));
        // Retain for the full acceptance window (including any tolerated future timestamp).
        nonces.put(replay, Math.max(now, event.createdAt) + SIGNAL_TTL);
        try { signaling.accept(new Signal(event.pubkey, action, nonce, conv, candidates)); }
        catch (RuntimeException listenerFailed) { /* Isolate subscriber code from relay state. */ }
    }

    private boolean validCandidate(Candidate.Type type, InetSocketAddress address, boolean local) {
        if (type == null || address == null || address.isUnresolved() || address.getPort() < 1024) return false;
        InetAddress ip = address.getAddress();
        if (ip.getHostAddress().indexOf('%') >= 0) return false;
        if ((type == Candidate.Type.IPV6) != (ip.getAddress().length == 16) && type != Candidate.Type.LAN) return false;
        if (local && type == Candidate.Type.LAN && AddressGuard.isPrivate(ip)) return true;
        return guard.allows(address, type == Candidate.Type.LAN);
    }

    private boolean verified(NostrClient.Event event) {
        byte[] hash = event.hash();
        if (!event.id.equals(Secp256k1Schnorr.hex(hash))) return false;
        long now = System.nanoTime();
        if (now - verifyWindow >= TimeUnit.SECONDS.toNanos(1)) { verifyWindow = now; verifies = 0; }
        if (verifies >= 96) return false;
        verifies++;
        return Secp256k1Schnorr.verify(hash, Secp256k1Schnorr.unhex(event.pubkey, 32), Secp256k1Schnorr.unhex(event.signature, 64));
    }

    private static InetAddress literalIp(String ip) {
        if (ip.indexOf('%') >= 0 || ip.startsWith("[")) return null;
        byte[] bytes = NetUtil.createByteArrayFromIpAddressString(ip);
        if (bytes == null) return null;
        try { return InetAddress.getByAddress(bytes); }
        catch (UnknownHostException impossible) { throw new AssertionError(impossible); }
    }

    private static String uniqueTag(NostrClient.Event event, String key) throws IOException {
        String value = null;
        for (List<String> tag : event.tags) {
            if (!key.equals(tag.get(0))) continue;
            if (value != null || tag.size() != 2) throw invalid();
            value = tag.get(1);
        }
        if (value == null) throw invalid();
        return value;
    }

    private static boolean action(String value) { return "req".equals(value) || "ack".equals(value); }
    private static boolean directHint(NatHint hint) { return hint == NatHint.DIRECT || hint == NatHint.FRP || hint == NatHint.IPV6; }
    private static boolean p2pHint(NatHint hint) { return hint == NatHint.P2P_CONE || hint == NatHint.P2P_STRICT || hint == NatHint.IPV6; }
    private static List<String> tag(String name, String value) { return Arrays.asList(name, value); }
    private static Map<String, Object> object() { return new LinkedHashMap<>(); }
    private static long nowSec() { return System.currentTimeMillis() / 1000; }
    private static IOException invalid() { return new IOException("Invalid Nostr event"); }

    private static long integer(Object value, long min, long max) throws IOException {
        if (!(value instanceof Long) || (Long) value < min || (Long) value > max) throw invalid();
        return (Long) value;
    }

    private static String string(Object value, int max) throws IOException {
        if (!(value instanceof String) || ((String) value).length() > max) throw invalid();
        return (String) value;
    }

    private synchronized boolean dispatch(Runnable task) {
        if (closing) return false;
        try { worker.execute(task); return true; }
        catch (RejectedExecutionException stopped) { return false; }
    }

    private void bounded(Runnable task) {
        bounded(task, false);
    }

    private void bounded(Runnable task, boolean allowClosing) {
        if (closing && !allowClosing) return;
        if (pending.incrementAndGet() > MAX_PENDING) { pending.decrementAndGet(); return; }
        try {
            worker.execute(() -> {
                try { if ((!closing || allowClosing) && !worker.isShutdown()) task.run(); }
                finally { pending.decrementAndGet(); }
            });
        } catch (RejectedExecutionException stopped) { pending.decrementAndGet(); }
    }

    @Override public synchronized void close() {
        if (closing) return;
        closing = true;
        worker.execute(() -> {
            discovery = null;
            signaling = null;
            client.unsubscribe(ROOMS);
            client.unsubscribe(SIGNALS);
            stopPublishing();
            if (clearOffline == null) finish();
            else worker.schedule(this::finish, OFFLINE_FLUSH_MS, TimeUnit.MILLISECONDS);
        });
    }

    private void finish() {
        client.close();
        Arrays.fill(secret, (byte) 0);
        worker.shutdown();
    }

    private static final class RoomVersion {
        final long time, until;
        final String id, content;
        final int session;

        RoomVersion(NostrClient.Event event, int session) {
            time = event.createdAt;
            until = time + ROOM_TTL;
            id = event.id;
            content = event.content;
            this.session = session;
        }
    }
}
