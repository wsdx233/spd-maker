package dev.spdmaker.mp.discovery;

import dev.spdmaker.mp.protocol.Wire;

import java.net.URI;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/** Immutable view of a public room. Transport verification does not attest to the identity of a TCP room. */
public final class ServerListing {
    public enum Transport { TCP, WS, P2P_KCP }
    public enum NatHint { DIRECT, FRP, IPV6, P2P_CONE, P2P_STRICT }
    public enum VerifyState { CACHED, UNVERIFIED, VERIFIED, OFFLINE }

    public static final int CACHE = 1, NOSTR = 2, TRACKER = 4, DHT = 8;
    private static final Pattern KEY = Pattern.compile("[0-9a-f]{64}");

    public final String id, name, host, hostPubkey, gameVersion;
    public final int port, protocolVersion, combatMode, playerCount, maxPlayers, requiredModCount, sources;
    public final Transport transport;
    public final NatHint natHint, p2pHint;
    public final Wire.Mode mode;
    public final Wire.Phase phase;
    public final long pingMs, updatedAtEpochSec;
    public final VerifyState verifyState;

    public ServerListing(String name, String host, int port, Transport transport, String hostPubkey, NatHint natHint,
                         String gameVersion, int protocolVersion, Wire.Mode mode, int combatMode, Wire.Phase phase,
                         int playerCount, int maxPlayers, int requiredModCount, long updatedAtEpochSec, int sources) {
        this(name, host, port, transport, hostPubkey, natHint, gameVersion, protocolVersion, mode, combatMode, phase,
                playerCount, maxPlayers, requiredModCount, updatedAtEpochSec, sources, null, -1, VerifyState.UNVERIFIED);
    }

    private ServerListing(String name, String host, int port, Transport transport, String hostPubkey, NatHint natHint,
                          String gameVersion, int protocolVersion, Wire.Mode mode, int combatMode, Wire.Phase phase,
                          int playerCount, int maxPlayers, int requiredModCount, long updatedAtEpochSec, int sources,
                          NatHint p2pHint, long pingMs, VerifyState verifyState) {
        this.name = text(name, 64);
        this.transport = Objects.requireNonNull(transport);
        this.hostPubkey = hostPubkey == null || hostPubkey.isEmpty() ? null : hostPubkey;
        if (this.hostPubkey != null && !isKey(this.hostPubkey)) throw new IllegalArgumentException("Invalid room public key");
        this.host = transport == Transport.P2P_KCP ? "" : normalizeHost(host);
        this.port = transport == Transport.P2P_KCP ? 0 : port;
        this.natHint = Objects.requireNonNull(natHint);
        this.p2pHint = p2pHint;
        this.gameVersion = text(gameVersion, 32);
        if (protocolVersion < 0 || combatMode < 0 || combatMode > 1 || playerCount < 0 || playerCount > maxPlayers
                || maxPlayers < 1 || maxPlayers > Wire.MAX_PLAYERS || requiredModCount < 0
                || requiredModCount > Wire.MAX_REQUIRED_MODS || updatedAtEpochSec < 0) {
            throw new IllegalArgumentException("Invalid room metadata");
        }
        this.protocolVersion = protocolVersion;
        this.mode = Objects.requireNonNull(mode);
        this.combatMode = combatMode;
        this.phase = Objects.requireNonNull(phase);
        this.playerCount = playerCount;
        this.maxPlayers = maxPlayers;
        this.requiredModCount = requiredModCount;
        this.updatedAtEpochSec = updatedAtEpochSec;
        this.sources = sources;
        this.pingMs = pingMs;
        this.verifyState = verifyState;
        if (transport == Transport.P2P_KCP && this.hostPubkey == null && sources != 0) {
            throw new IllegalArgumentException("Missing P2P room identity");
        }
        if (transport != Transport.P2P_KCP) directUri(this.host, port, transport);
        id = this.hostPubkey != null ? this.hostPubkey : routeKey(this.host, port, transport);
    }

    public URI endpoint() {
        return transport == Transport.P2P_KCP ? p2pEndpoint() : directUri(host, port, transport);
    }

    public URI p2pEndpoint() {
        if (hostPubkey == null || transport != Transport.P2P_KCP && p2pHint == null) return null;
        return URI.create("p2p://" + hostPubkey);
    }

    public ServerListing withP2p(NatHint hint) {
        if (hint != null && hint != NatHint.P2P_CONE && hint != NatHint.P2P_STRICT && hint != NatHint.IPV6) {
            throw new IllegalArgumentException("Invalid P2P hint");
        }
        return copy(hint, pingMs, verifyState, sources);
    }

    ServerListing withState(VerifyState state, int newSources) { return copy(p2pHint, -1, state, newSources); }
    ServerListing withSources(int newSources) { return copy(p2pHint, pingMs, verifyState, newSources); }

    private ServerListing copy(NatHint hint, long ping, VerifyState state, int newSources) {
        return new ServerListing(name, host, port, transport, hostPubkey, natHint, gameVersion, protocolVersion,
                mode, combatMode, phase, playerCount, maxPlayers, requiredModCount, updatedAtEpochSec, newSources,
                hint, ping, state);
    }

    ServerListing verified(Wire.StatusReply reply, long rttMs) {
        return new ServerListing(reply.roomName, host, port, transport, hostPubkey, natHint, reply.gameVersion,
                reply.protocolVersion, reply.mode, reply.combatMode, reply.phase, reply.playerCount, reply.maxPlayers,
                reply.requiredModCount, updatedAtEpochSec, sources, p2pHint, rttMs, VerifyState.VERIFIED);
    }

    ServerListing p2pFallback() {
        if (p2pEndpoint() == null || transport == Transport.P2P_KCP) return this;
        return new ServerListing(name, "", 0, Transport.P2P_KCP, hostPubkey, p2pHint, gameVersion, protocolVersion,
                mode, combatMode, phase, playerCount, maxPlayers, requiredModCount, updatedAtEpochSec, sources,
                null, -1, VerifyState.UNVERIFIED);
    }

    public static boolean isKey(String value) { return value != null && KEY.matcher(value).matches(); }

    static String normalizeHost(String value) {
        if (value == null) return "";
        String host = value.trim().toLowerCase(Locale.ROOT);
        if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
        if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        return host;
    }

    static String routeKey(String host, int port, Transport transport) { return host + "/" + port + "/" + transport; }
    String directKey() { return transport == Transport.P2P_KCP ? null : routeKey(host, port, transport); }

    static URI directUri(String host, int port, Transport transport) {
        if (host.isEmpty() || host.length() > 253 || port < 1024 || port > 65535 || host.indexOf('%') >= 0) {
            throw new IllegalArgumentException("Invalid public room endpoint");
        }
        String authority = (host.indexOf(':') >= 0 ? "[" + host + "]" : host) + ":" + port;
        URI uri = URI.create(transport == Transport.WS ? "ws://" + authority + "/spd" : "tcp://" + authority);
        if (uri.getHost() == null || uri.getPort() != port || !normalizeHost(uri.getHost()).equals(host)
                || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                || !(transport == Transport.WS ? "/spd" : "").equals(uri.getRawPath())) {
            throw new IllegalArgumentException("Invalid public room endpoint");
        }
        return uri;
    }

    static String text(String value, int max) {
        if (value == null) return "";
        StringBuilder safe = new StringBuilder(Math.min(value.length(), max));
        for (int i = 0; i < value.length() && safe.length() < max;) {
            int cp = value.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isISOControl(cp) || Character.getType(cp) == Character.FORMAT
                    || Character.getType(cp) == Character.SURROGATE) continue;
            if (safe.length() + Character.charCount(cp) > max) break;
            safe.appendCodePoint(cp);
        }
        return safe.toString().trim();
    }
}
