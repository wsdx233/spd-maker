package dev.spdmaker.mp.discovery;

import dev.spdmaker.mp.transport.nat.AddressGuard;
import io.netty.bootstrap.Bootstrap;
import io.netty.buffer.ByteBufUtil;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.http.HttpClientCodec;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.websocketx.PingWebSocketFrame;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketClientProtocolConfig;
import io.netty.handler.codec.http.websocketx.WebSocketClientProtocolHandler;
import io.netty.handler.codec.http.websocketx.WebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketFrameAggregator;
import io.netty.handler.codec.http.websocketx.WebSocketVersion;
import io.netty.handler.ssl.SslHandler;
import io.netty.handler.ssl.SslHandshakeCompletionEvent;
import io.netty.handler.timeout.IdleState;
import io.netty.handler.timeout.IdleStateEvent;
import io.netty.handler.timeout.IdleStateHandler;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLParameters;

/** Bounded multi-relay NIP-01 transport. Socket state is confined to one Netty event loop. */
final class NostrClient implements AutoCloseable {
    private static final int ACTIVE_RELAYS = 4;
    private static final int MAX_RELAYS = 12;
    private static final int MAX_EPHEMERAL = 16;
    private static final int MAX_POW = 12;
    private static final long EPHEMERAL_NANOS = TimeUnit.SECONDS.toNanos(8);
    private static final Pattern POW = Pattern.compile("[0-9]+");

    interface Listener {
        void event(String subscription, Map<?, ?> event);
        void pow(Event event, int difficulty, java.util.function.Consumer<Event> send);
    }

    private final List<URI> pool;
    private final AddressGuard guard;
    private final Listener listener;
    private final NioEventLoopGroup io;
    private final ExecutorService dns;
    private final List<Relay> relays = new ArrayList<>();
    private final Map<String, Map<String, Object>> subscriptions = new LinkedHashMap<>();
    private Publication listing;
    private boolean sweepScheduled, finished;
    private volatile boolean closed;

    NostrClient(List<URI> relays, AddressGuard guard, Listener listener) {
        this.pool = normalize(relays);
        this.guard = guard;
        this.listener = listener;
        io = new NioEventLoopGroup(1, daemon("spd-nostr-io"));
        int active = Math.min(ACTIVE_RELAYS, pool.size()), resolvers = Math.max(1, active);
        ThreadPoolExecutor resolver = new ThreadPoolExecutor(resolvers, resolvers, 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(ACTIVE_RELAYS), daemon("spd-nostr-dns"));
        resolver.allowCoreThreadTimeOut(true);
        dns = resolver;
        for (int i = 0; i < active; i++) this.relays.add(new Relay(i));
    }

    private static List<URI> normalize(List<URI> uris) {
        Set<URI> result = new LinkedHashSet<>();
        for (URI uri : uris) {
            if (uri == null || uri.getScheme() == null || uri.getHost() == null || uri.getRawUserInfo() != null
                    || uri.getRawFragment() != null || uri.getPort() == 0 || uri.getPort() > 65535) {
                throw new IllegalArgumentException("Invalid Nostr relay URI");
            }
            String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
            if (!"ws".equals(scheme) && !"wss".equals(scheme)) throw new IllegalArgumentException("Expected ws/wss relay");
            if (!scheme.equals(uri.getScheme())) throw new IllegalArgumentException("Use a lowercase relay scheme");
            result.add(uri);
            if (result.size() == MAX_RELAYS) break;
        }
        return new ArrayList<>(result);
    }

    static ThreadFactory daemon(String name) {
        return runnable -> {
            Thread thread = new Thread(runnable, name);
            thread.setDaemon(true);
            return thread;
        };
    }

    private void execute(Runnable action) {
        if (closed) return;
        try { io.next().execute(() -> { if (!finished) action.run(); }); }
        catch (RejectedExecutionException stopping) { /* a concurrent close already owns teardown */ }
    }

    void subscribe(String id, Map<String, Object> filter) {
        String request = request(id, filter);
        execute(() -> {
            Map<String, Object> old = subscriptions.put(id, filter);
            for (Relay relay : relays) {
                if (relay.ready) {
                    if (old != null) relay.write(MiniJson.stringify(Arrays.asList("CLOSE", id)));
                    relay.write(request);
                } else relay.connect();
            }
        });
    }

    private static String request(String id, Map<String, Object> initial) {
        Map<String, Object> filter = new LinkedHashMap<>(initial);
        Object since = filter.get("since");
        if (since instanceof Long) {
            long lookback = "punch".equals(id) ? 60 : 300;
            filter.put("since", Math.max((Long) since, System.currentTimeMillis() / 1000 - lookback));
        }
        return MiniJson.stringify(Arrays.asList("REQ", id, filter));
    }

    void unsubscribe(String id) {
        execute(() -> {
            if (subscriptions.remove(id) == null) return;
            String close = MiniJson.stringify(Arrays.asList("CLOSE", id));
            for (Relay relay : relays) {
                if (relay.ready) relay.write(close);
                relay.idle();
            }
        });
    }

    void listing(Event event) {
        execute(() -> {
            listing = event == null ? null : new Publication(event, 0);
            for (Relay relay : relays) {
                relay.listing = null;
                if (listing != null) {
                    if (relay.ready) relay.sendListing();
                    else relay.connect();
                } else relay.idle();
            }
        });
    }

    void signal(Event event) {
        execute(() -> {
            Publication publication = new Publication(event, System.nanoTime() + EPHEMERAL_NANOS);
            for (Relay relay : relays) {
                relay.expireSignals();
                while (relay.signals.size() >= MAX_EPHEMERAL) {
                    Iterator<String> oldest = relay.signals.keySet().iterator();
                    oldest.next();
                    oldest.remove();
                }
                Sent sent = new Sent(publication);
                relay.signals.put(event.id, sent);
                if (relay.ready) relay.send(sent);
                else relay.connect();
            }
            scheduleSweep();
        });
    }

    private void scheduleSweep() {
        if (sweepScheduled) return;
        sweepScheduled = true;
        io.next().schedule(() -> {
            sweepScheduled = false;
            boolean remaining = false;
            for (Relay relay : relays) {
                relay.idle();
                remaining |= !relay.signals.isEmpty();
            }
            if (remaining && !closed) scheduleSweep();
        }, 1, TimeUnit.SECONDS);
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        dns.shutdownNow();
        io.next().execute(() -> {
            finished = true;
            for (Relay relay : relays) relay.disconnect();
        });
        io.shutdownGracefully(0, 1, TimeUnit.SECONDS);
    }

    private static final class Publication {
        final Event original;
        final long deadline;

        Publication(Event original, long deadline) { this.original = original; this.deadline = deadline; }

        boolean expired() { return deadline != 0 && System.nanoTime() - deadline >= 0; }
    }

    private static final class Sent {
        final Publication publication;
        boolean sent, retried;

        String retryId;
        Sent(Publication publication) { this.publication = publication; }
    }

    private final class Relay {
        final int slot;
        final Map<String, Sent> signals = new LinkedHashMap<>();
        int index, failures, generation;
        boolean busy, ready;
        Channel channel;
        Sent listing;

        Relay(int slot) { this.slot = this.index = slot; }

        boolean needed() {
            expireSignals();
            return NostrClient.this.listing != null || !subscriptions.isEmpty() || !signals.isEmpty();
        }

        void expireSignals() { signals.values().removeIf(sent -> sent.publication.expired()); }

        void idle() {
            if (!needed()) disconnect();
        }

        void disconnect() {
            generation++;
            busy = ready = false;
            failures = 0;
            index = slot;
            listing = null;
            Channel old = channel;
            channel = null;
            if (old != null) old.close();
        }

        void connect() {
            if (closed || busy || !needed()) return;
            busy = true;
            int attempt = ++generation;
            URI uri = pool.get(index);
            String host = uri.getHost();
            if (host.startsWith("[")) host = host.substring(1, host.length() - 1);
            String serverName = host;
            boolean tls = uri.getScheme().equals("wss");
            int port = uri.getPort() < 0 ? (tls ? 443 : 80) : uri.getPort();
            try {
                dns.execute(() -> {
                    List<InetSocketAddress> addresses;
                    try { addresses = guard.resolveInfrastructure(serverName, port); }
                    catch (Exception unavailable) { addresses = Collections.emptyList(); }
                    List<InetSocketAddress> resolved = addresses;
                    execute(() -> {
                        if (attempt != generation) return;
                        List<InetSocketAddress> allowed = new ArrayList<>();
                        for (InetSocketAddress address : resolved) {
                            if (address == null || address.isUnresolved() || address.getPort() != port
                                    || !guard.allowsResolvedInfrastructure(serverName, address)
                                    || !tls && !address.getAddress().isLoopbackAddress()) continue;
                            // Always pass a numeric, already vetted destination to Netty; the URI retains the TLS/HTTP host.
                            allowed.add(new InetSocketAddress(address.getAddress(), port));
                        }
                        if (allowed.isEmpty()) fail(attempt);
                        else open(uri, serverName, tls, allowed.get(failures % allowed.size()), attempt);
                    });
                });
            } catch (RejectedExecutionException stopping) {
                if (!closed) fail(attempt);
            }
        }

        void open(URI uri, String host, boolean tls, InetSocketAddress address, int attempt) {
            Bootstrap bootstrap = new Bootstrap().group(io).channel(NioSocketChannel.class)
                    .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 3500).option(ChannelOption.TCP_NODELAY, true)
                    .handler(new ChannelInitializer<SocketChannel>() {
                        @Override protected void initChannel(SocketChannel socket) throws Exception {
                            if (tls) {
                                SSLEngine engine = SSLContext.getDefault().createSSLEngine(host, address.getPort());
                                engine.setUseClientMode(true);
                                boolean verifyAfterHandshake = false;
                                try {
                                    SSLParameters params = engine.getSSLParameters();
                                    params.setEndpointIdentificationAlgorithm("HTTPS");
                                    engine.setSSLParameters(params);
                                } catch (NoSuchMethodError olderAndroid) {
                                    verifyAfterHandshake = true;
                                }
                                SslHandler ssl = new SslHandler(engine);
                                ssl.setHandshakeTimeoutMillis(4500);
                                socket.pipeline().addLast(ssl);
                                if (verifyAfterHandshake) socket.pipeline().addLast(new TlsHostnameGate(host, engine));
                            }
                            socket.pipeline().addLast(new HttpClientCodec(), new HttpObjectAggregator(8192),
                                    new IdleStateHandler(55, 20, 0),
                                    new WebSocketClientProtocolHandler(WebSocketClientProtocolConfig.newBuilder()
                                            .webSocketUri(uri).version(WebSocketVersion.V13).allowExtensions(false)
                                            .maxFramePayloadLength(MiniJson.MAX_BYTES).handshakeTimeoutMillis(5000).build()),
                                    new WebSocketFrameAggregator(MiniJson.MAX_BYTES), new Inbound(Relay.this, attempt));
                        }
                    });
            ChannelFuture connection = bootstrap.connect(address);
            channel = connection.channel();
            connection.addListener(future -> { if (!future.isSuccess()) fail(attempt); });
        }

        void connected(int attempt) {
            if (attempt != generation || closed) return;
            ready = true;
            // A peer that completes a handshake and immediately drops still backs off.
            io.next().schedule(() -> { if (attempt == generation && ready) failures = 0; }, 30, TimeUnit.SECONDS);
            for (Map.Entry<String, Map<String, Object>> sub : subscriptions.entrySet()) write(request(sub.getKey(), sub.getValue()));
            sendListing();
            expireSignals();
            for (Sent sent : signals.values()) send(sent);
        }

        void fail(int attempt) {
            if (attempt != generation || closed) return;
            int retry = ++generation;
            ready = false;
            Channel old = channel;
            channel = null;
            if (old != null) old.close();
            listing = null;
            for (Sent sent : signals.values()) {
                sent.sent = sent.retried = false;
                sent.retryId = null;
            }
            if (!needed()) {
                disconnect();
                return;
            }
            failures = Math.min(10, failures + 1);
            if (failures % 2 == 0) {
                index += ACTIVE_RELAYS;
                if (index >= pool.size()) index = slot;
            }
            long millis = Math.min(30_000, 400L << failures) + ThreadLocalRandom.current().nextInt(250);
            io.next().schedule(() -> {
                if (retry != generation) return;
                busy = false;
                connect();
            }, millis, TimeUnit.MILLISECONDS);
        }

        void sendListing() {
            if (NostrClient.this.listing == null) return;
            listing = new Sent(NostrClient.this.listing);
            send(listing);
        }

        void send(Sent sent) {
            if (!sent.sent && !sent.publication.expired()) {
                sent.sent = true;
                write(sent.publication.original.frame());
            }
        }

        void write(String frame) {
            if (ready && channel != null && channel.isWritable()) channel.writeAndFlush(new TextWebSocketFrame(frame));
        }

        void ok(String id, boolean accepted, String detail) {
            if (accepted) {
                if (signals.values().removeIf(sent -> id.equals(sent.publication.original.id) || id.equals(sent.retryId))) idle();
                return;
            }
            if (detail.length() > 256) return;
            Sent sent = listing != null && listing.publication.original.id.equals(id) ? listing : signals.get(id);
            if (sent == null || !sent.sent || sent.retried || sent.publication.expired()) return;
            if (!detail.toLowerCase(Locale.ROOT).startsWith("pow:")) return;
            int difficulty = 8;
            Matcher match = POW.matcher(detail.substring(4));
            if (match.find()) {
                String bits = match.group();
                if (bits.length() > 2) return;
                difficulty = Integer.parseInt(bits);
            }
            if (difficulty < 1 || difficulty > MAX_POW) return;
            sent.retried = true;
            int attempt = generation;
            listener.pow(sent.publication.original, difficulty, event -> execute(() -> {
                if (attempt == generation && ready && !sent.publication.expired()
                        && (listing == sent || signals.get(id) == sent)) {
                    sent.retryId = event.id;
                    write(event.frame());
                }
            }));
        }
    }

    /** Android before API 24 lacks SSLParameters endpoint identification. Do not upgrade before checking the name. */
    private static final class TlsHostnameGate extends ChannelInboundHandlerAdapter {
        private final String host;
        private final SSLEngine engine;

        TlsHostnameGate(String host, SSLEngine engine) { this.host = host; this.engine = engine; }

        @Override public void channelActive(ChannelHandlerContext ctx) { /* Await authenticated TLS. */ }

        @Override public void userEventTriggered(ChannelHandlerContext ctx, Object event) throws Exception {
            if (event instanceof SslHandshakeCompletionEvent) {
                if (!((SslHandshakeCompletionEvent) event).isSuccess()
                        || !HttpsURLConnection.getDefaultHostnameVerifier().verify(host, engine.getSession())) {
                    ctx.close();
                    return;
                }
                ctx.fireChannelActive();
            }
            super.userEventTriggered(ctx, event);
        }
    }

    private final class Inbound extends SimpleChannelInboundHandler<WebSocketFrame> {
        final Relay relay;
        final int attempt;
        long window = System.nanoTime();
        int frames;

        Inbound(Relay relay, int attempt) { this.relay = relay; this.attempt = attempt; }

        @Override public void userEventTriggered(ChannelHandlerContext ctx, Object event) throws Exception {
            if (event == WebSocketClientProtocolHandler.ClientHandshakeStateEvent.HANDSHAKE_COMPLETE) relay.connected(attempt);
            else if (event instanceof IdleStateEvent) {
                if (((IdleStateEvent) event).state() == IdleState.READER_IDLE) ctx.close();
                else if (relay.ready) ctx.writeAndFlush(new PingWebSocketFrame());
            }
            super.userEventTriggered(ctx, event);
        }

        @Override protected void channelRead0(ChannelHandlerContext ctx, WebSocketFrame frame) {
            if (attempt != relay.generation || !relay.ready || !(frame instanceof TextWebSocketFrame)) return;
            long now = System.nanoTime();
            if (now - window >= TimeUnit.SECONDS.toNanos(1)) { window = now; frames = 0; }
            if (++frames > 96 || !ByteBufUtil.isText(frame.content(), StandardCharsets.UTF_8)) return;
            try {
                Object message = MiniJson.parse(((TextWebSocketFrame) frame).text());
                if (!(message instanceof List)) return;
                List<?> parts = (List<?>) message;
                if (parts.size() == 3 && "EVENT".equals(parts.get(0)) && parts.get(1) instanceof String
                        && parts.get(2) instanceof Map && subscriptions.containsKey(parts.get(1))) {
                    listener.event((String) parts.get(1), (Map<?, ?>) parts.get(2));
                } else if (parts.size() == 4 && "OK".equals(parts.get(0)) && parts.get(1) instanceof String
                        && parts.get(2) instanceof Boolean && parts.get(3) instanceof String) {
                    relay.ok((String) parts.get(1), (Boolean) parts.get(2), (String) parts.get(3));
                }
                // EOSE ends the stored-event batch, not the live NIP-01 subscription.
            } catch (java.io.IOException malformed) { /* ignore malformed relay messages */ }
        }

        @Override public void channelInactive(ChannelHandlerContext ctx) throws Exception {
            relay.fail(attempt);
            super.channelInactive(ctx);
        }

        @Override public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) { ctx.close(); }
    }

    static final class Event {
        final String id, pubkey, content, signature;
        final long createdAt;
        final int kind;
        final List<List<String>> tags;

        Event(String id, String pubkey, long createdAt, int kind, List<List<String>> tags, String content, String signature) {
            this.id = id;
            this.pubkey = pubkey;
            this.createdAt = createdAt;
            this.kind = kind;
            this.tags = tags;
            this.content = content;
            this.signature = signature;
        }

        byte[] hash() {
            return Secp256k1Schnorr.sha256(MiniJson.stringify(Arrays.asList(0, pubkey, createdAt, kind, tags, content))
                    .getBytes(StandardCharsets.UTF_8));
        }

        static Event sign(String pubkey, long at, int kind, List<List<String>> tags, String content, byte[] secret) {
            Event unsigned = new Event(null, pubkey, at, kind, tags, content, null);
            return unsigned.sign(unsigned.hash(), secret);
        }

        private Event sign(byte[] hash, byte[] secret) {
            return new Event(Secp256k1Schnorr.hex(hash), pubkey, createdAt, kind, tags, content,
                    Secp256k1Schnorr.hex(Secp256k1Schnorr.sign(hash, secret)));
        }

        Event work(int difficulty, byte[] secret) {
            if (difficulty < 1 || difficulty > MAX_POW) return null;
            List<List<String>> workTags = new ArrayList<>(tags);
            workTags.add(null);
            long stop = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(250);
            int start = ThreadLocalRandom.current().nextInt(Integer.MAX_VALUE - 32768);
            for (int i = 0; i < 32768 && System.nanoTime() - stop < 0; i++) {
                workTags.set(workTags.size() - 1, Arrays.asList("nonce", Integer.toString(start + i), Integer.toString(difficulty)));
                Event work = new Event(null, pubkey, createdAt, kind, workTags, content, null);
                byte[] hash = work.hash();
                int bits = 0;
                for (byte b : hash) {
                    if (b == 0) bits += 8;
                    else { bits += Integer.numberOfLeadingZeros(b & 255) - 24; break; }
                    if (bits >= difficulty) break;
                }
                if (bits >= difficulty) return work.sign(hash, secret);
            }
            return null;
        }

        String frame() {
            return MiniJson.stringify(Arrays.asList("EVENT", object()));
        }

        Map<String, Object> object() {
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("id", id);
            fields.put("pubkey", pubkey);
            fields.put("created_at", createdAt);
            fields.put("kind", kind);
            fields.put("tags", tags);
            fields.put("content", content);
            fields.put("sig", signature);
            return fields;
        }
    }
}
