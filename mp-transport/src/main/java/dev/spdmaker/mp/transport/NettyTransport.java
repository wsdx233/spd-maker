package dev.spdmaker.mp.transport;

import io.netty.bootstrap.Bootstrap;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.group.ChannelGroup;
import io.netty.channel.group.DefaultChannelGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.LengthFieldBasedFrameDecoder;
import io.netty.handler.codec.LengthFieldPrepender;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.HttpClientCodec;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.websocketx.BinaryWebSocketFrame;
import io.netty.handler.codec.http.websocketx.CloseWebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketClientProtocolConfig;
import io.netty.handler.codec.http.websocketx.WebSocketClientProtocolHandler;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolConfig;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import io.netty.util.ReferenceCountUtil;
import io.netty.util.concurrent.Future;
import io.netty.util.concurrent.ImmediateEventExecutor;
import io.netty.util.concurrent.Promise;
import io.netty.util.concurrent.ScheduledFuture;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.channels.ClosedChannelException;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** Opt-in, plaintext NIO transport. TCP uses a four-byte big-endian payload length. */
public final class NettyTransport {
    private static final String WS_PATH = "/spd";
    private static final int LENGTH_BYTES = Integer.BYTES;
    private static final int MAX_WS_HEADER_BYTES = 14; // Extended length and client masking key.
    private static final int SOCKET_TIMEOUT_MS = 5_000;
    private static final int HANDSHAKE_TIMEOUT_MS = 10_000;
    private static final int MAX_HTTP_CONTENT = 8 * 1024;
    private static final int MAX_CONNECTIONS = 48;
    private static final int HELLO_TIMEOUT_MS = 4_000;
    private static final int MAX_PENDING_WRITES = 16;

    private NettyTransport() {}

    public interface Peer {
        /**
         * Transfers ownership of a nonempty payload of at most {@code maxFrame} bytes.
         * Do not modify or reuse the array after calling. Delivery is best effort:
         * a closed peer discards sends, and a full send queue disconnects the peer.
         * This method and {@link #close()} may be called from any thread.
         */
        void send(byte[] payload);

        void close();

        /** A room has decoded the first HELLO. Other transports may not need an admission timer. */
        default void handshakeComplete() { }

        default boolean supportsStatusProbe() { return false; }

        /** Flush the single stateless response and stop accepting frames. */
        default void sendAndClose(byte[] payload) { send(payload); close(); }
    }

    /**
     * Called serially per peer on a Netty worker, potentially before startup returns.
     * Return promptly; dispatch game work elsewhere.
     */
    public interface Listener {
        /** Called once after the transport is ready, before any payloads are delivered. */
        void opened(Peer peer);
        /** Receives an owned array that can be retained or handed off to another thread. */
        void received(Peer peer, byte[] payload);
        /** Called once for each peer passed to {@link #opened(Peer)}. */
        void closed(Peer peer);
    }

    public interface Endpoint extends AutoCloseable {
        /** The bound local address for a listener, or the connected remote address for a client. */
        InetSocketAddress address();
        /** Stops the endpoint and disconnects its peers asynchronously. Safe in callbacks. */
        @Override
        void close();
    }

    /** Binds only the supplied address. Call off the render thread and outside transport callbacks. */
    public static Endpoint listen(InetSocketAddress bind, boolean webSocket, int maxFrame, Listener listener)
            throws IOException {
        Objects.requireNonNull(bind, "bind");
        validate(maxFrame, listener);
        if (bind.isUnresolved()) throw new IOException("Unresolved bind address: " + bind);
        NioEndpoint endpoint = new NioEndpoint();
        boolean started = false;
        try {
            // A single loop owns both accepts and child setup, so admission is serialized.
            ChannelFuture bound = new ServerBootstrap().group(endpoint.group)
                    .channel(NioServerSocketChannel.class)
                    .option(ChannelOption.SO_BACKLOG, MAX_CONNECTIONS)
                    .childOption(ChannelOption.TCP_NODELAY, true)
                    .childHandler(new ChannelInitializer<SocketChannel>() {
                        @Override
                        protected void initChannel(SocketChannel ch) {
                            if (endpoint.children.size() >= MAX_CONNECTIONS || endpoint.stopping.get()) {
                                ch.close();
                                return;
                            }
                            endpoint.children.add(ch);
                            ChannelPipeline pipeline = ch.pipeline();
                            if (webSocket) initWebSocketServer(pipeline, maxFrame);
                            else initTcp(pipeline, maxFrame);
                            pipeline.addLast(new PeerHandler(ch, webSocket, maxFrame, listener, null, true));
                        }
                    }).bind(bind);
            endpoint.channel = bound.channel();
            await(bound, SOCKET_TIMEOUT_MS, "bind");
            endpoint.address = (InetSocketAddress) endpoint.channel.localAddress();
            started = true;
            return endpoint;
        } finally {
            if (!started) endpoint.close();
        }
    }

    /** Connects (including any WebSocket upgrade) with bounded waits. Call off the render thread and outside callbacks. */
    public static Endpoint connect(URI endpoint, int maxFrame, Listener listener) throws IOException {
        return connect(endpoint, null, maxFrame, listener);
    }

    /** A public-list join must use the already validated address, preserving the URI for WebSocket headers. */
    public static Endpoint connect(URI endpoint, InetSocketAddress pinned, int maxFrame, Listener listener)
            throws IOException {
        Objects.requireNonNull(endpoint, "endpoint");
        validate(maxFrame, listener);
        boolean webSocket = webSocket(endpoint);
        if (pinned != null && (pinned.isUnresolved() || pinned.getPort() != endpoint.getPort())) {
            throw new IllegalArgumentException("Invalid pinned destination");
        }
        NioEndpoint client = new NioEndpoint();
        boolean started = false;
        try {
            Promise<Void> upgraded = webSocket ? client.group.next().newPromise() : null;
            // Resolve via Netty so DNS is subject to the caller's startup wait as well.
            InetSocketAddress remote = pinned == null ? unresolved(endpoint) : pinned;
            ChannelFuture connected = new Bootstrap().group(client.group).channel(NioSocketChannel.class)
                    .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, SOCKET_TIMEOUT_MS)
                    .option(ChannelOption.TCP_NODELAY, true)
                    .handler(new ChannelInitializer<SocketChannel>() {
                        @Override
                        protected void initChannel(SocketChannel ch) {
                            ChannelPipeline pipeline = ch.pipeline();
                            if (webSocket) initWebSocketClient(pipeline, endpoint, maxFrame);
                            else initTcp(pipeline, maxFrame);
                            pipeline.addLast(new PeerHandler(ch, webSocket, maxFrame, listener, upgraded, false));
                        }
                    }).connect(remote);
            client.channel = connected.channel();
            await(connected, SOCKET_TIMEOUT_MS, "connect");
            client.address = (InetSocketAddress) client.channel.remoteAddress();
            if (upgraded != null) await(upgraded, HANDSHAKE_TIMEOUT_MS, "WebSocket upgrade");
            client.channel.closeFuture().addListener(ignored -> client.close());
            started = true;
            return client;
        } finally {
            if (!started) client.close();
        }
    }

    public static final class ProbeResult {
        public final byte[] reply;
        public final long rttMs;

        private ProbeResult(byte[] reply, long rttMs) {
            this.reply = reply;
            this.rttMs = rttMs;
        }
    }

    /** For explicit, trusted endpoints. Browsers use a scoped Prober with a vetted, resolved address. */
    public static ProbeResult probe(URI remote, byte[] query, int timeoutMs, int maxReplyBytes) throws IOException {
        webSocket(remote);
        try (Prober prober = new Prober()) {
            return prober.exchange(remote, unresolved(remote), query, timeoutMs, maxReplyBytes);
        }
    }

    /** One worker per active browse operation, shared by its bounded set of short connections. */
    public static final class Prober implements AutoCloseable {
        private final NioEventLoopGroup group = new NioEventLoopGroup(1);
        private final ChannelGroup channels = new DefaultChannelGroup(ImmediateEventExecutor.INSTANCE, true);

        public ProbeResult probe(URI remote, InetSocketAddress pinned, byte[] query, int timeoutMs,
                                 int maxReplyBytes) throws IOException {
            if (pinned.isUnresolved() || pinned.getPort() != remote.getPort()) {
                throw new IllegalArgumentException("Probe requires a pinned destination");
            }
            return exchange(remote, pinned, query, timeoutMs, maxReplyBytes);
        }

        private ProbeResult exchange(URI remote, InetSocketAddress target, byte[] query, int timeoutMs,
                                     int maxReplyBytes) throws IOException {
            boolean ws = webSocket(remote);
            if (timeoutMs < 1 || maxReplyBytes < 1 || maxReplyBytes > 1024 || query.length == 0
                    || query.length > maxReplyBytes) throw new IllegalArgumentException("Invalid probe limits");
            Promise<ProbeResult> reply = group.next().newPromise();
            long started = System.nanoTime();
            ChannelFuture connection = new Bootstrap().group(group).channel(NioSocketChannel.class)
                    .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, timeoutMs)
                    .option(ChannelOption.TCP_NODELAY, true)
                    .handler(new ChannelInitializer<SocketChannel>() {
                        @Override protected void initChannel(SocketChannel ch) {
                            if (ws) initWebSocketClient(ch.pipeline(), remote, maxReplyBytes);
                            else initTcp(ch.pipeline(), maxReplyBytes);
                            ch.pipeline().addLast(new PeerHandler(ch, ws, maxReplyBytes, new Listener() {
                                @Override public void opened(Peer peer) { peer.send(query); }
                                @Override public void received(Peer peer, byte[] payload) {
                                    reply.trySuccess(new ProbeResult(payload,
                                            TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)));
                                    peer.close();
                                }
                                @Override public void closed(Peer peer) { reply.tryFailure(new ClosedChannelException()); }
                            }, ws ? ch.eventLoop().newPromise() : null, false));
                        }
                    }).connect(target);
            Channel channel = connection.channel();
            channels.add(channel);
            connection.addListener(done -> { if (!done.isSuccess()) reply.tryFailure(done.cause()); });
            channel.closeFuture().addListener(ignored -> reply.tryFailure(new ClosedChannelException()));
            try {
                await(reply, timeoutMs, "status probe");
                return reply.getNow();
            } finally {
                channel.close();
            }
        }

        @Override public void close() {
            channels.close();
            group.shutdownGracefully(0, SOCKET_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        }
    }

    private static boolean webSocket(URI endpoint) {
        boolean webSocket = "ws".equalsIgnoreCase(endpoint.getScheme());
        if ((!webSocket && !"tcp".equalsIgnoreCase(endpoint.getScheme())) || endpoint.getHost() == null
                || endpoint.getPort() < 1 || endpoint.getPort() > 65535 || endpoint.getRawUserInfo() != null
                || endpoint.getRawQuery() != null || endpoint.getRawFragment() != null
                || !(webSocket ? WS_PATH : "").equals(endpoint.getRawPath())) {
            throw new IllegalArgumentException("Expected tcp://host:port or ws://host:port/spd");
        }
        return webSocket;
    }

    private static InetSocketAddress unresolved(URI uri) {
        String host = uri.getHost();
        if (host != null && host.startsWith("[")) host = host.substring(1, host.length() - 1);
        return InetSocketAddress.createUnresolved(host, uri.getPort());
    }

    private static void validate(int maxFrame, Listener listener) {
        Objects.requireNonNull(listener, "listener");
        if (maxFrame < 1 || maxFrame > Integer.MAX_VALUE - MAX_WS_HEADER_BYTES) {
            throw new IllegalArgumentException("Invalid maxFrame: " + maxFrame);
        }
    }

    private static void await(Future<?> future, int timeoutMs, String action) throws IOException {
        try {
            if (!future.await(timeoutMs)) throw new IOException(action + " timed out");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            InterruptedIOException interrupted = new InterruptedIOException(action + " interrupted");
            interrupted.initCause(ex);
            throw interrupted;
        }
        if (!future.isSuccess()) {
            Throwable cause = future.cause();
            String detail = cause == null ? null : cause.getMessage();
            throw new IOException(detail == null || detail.isEmpty() ? action + " failed" : action + " failed: " + detail, cause);
        }
    }

    private static void initTcp(ChannelPipeline pipeline, int maxFrame) {
        // Fail on the length header alone, without waiting for the rest of an oversized frame.
        pipeline.addLast(new LengthFieldBasedFrameDecoder(maxFrame + LENGTH_BYTES, 0, LENGTH_BYTES,
                0, LENGTH_BYTES, true));
        pipeline.addLast(new LengthFieldPrepender(LENGTH_BYTES));
    }

    private static void initWebSocketServer(ChannelPipeline pipeline, int maxFrame) {
        pipeline.addLast(new HttpServerCodec());
        pipeline.addLast(new WebSocketFlowControl());
        pipeline.addLast(new HttpObjectAggregator(MAX_HTTP_CONTENT));
        // Only RFC 6455, not Netty's legacy WebSocket drafts or HTTP requests carrying bodies.
        pipeline.addLast(new SimpleChannelInboundHandler<FullHttpRequest>(false) {
            @Override
            protected void channelRead0(ChannelHandlerContext ctx, FullHttpRequest req) {
                if (req.decoderResult().isSuccess() && HttpMethod.GET.equals(req.method())
                        && WS_PATH.equals(req.uri()) && !req.content().isReadable()
                        && "13".equals(req.headers().get(HttpHeaderNames.SEC_WEBSOCKET_VERSION))) {
                    ctx.fireChannelRead(req);
                } else {
                    req.release();
                    ctx.close();
                }
            }
        });
        pipeline.addLast(new WebSocketServerProtocolHandler(WebSocketServerProtocolConfig.newBuilder()
                .websocketPath(WS_PATH).checkStartsWith(false)
                .allowExtensions(false).expectMaskedFrames(true).allowMaskMismatch(false)
                .maxFramePayloadLength(maxFrame).withUTF8Validator(false)
                .handshakeTimeoutMillis(HANDSHAKE_TIMEOUT_MS).forceCloseTimeoutMillis(1_000)
                .sendCloseFrame(null).build()));
    }

    private static void initWebSocketClient(ChannelPipeline pipeline, URI remote, int maxFrame) {
        pipeline.addLast(new HttpClientCodec());
        pipeline.addLast(new WebSocketFlowControl());
        pipeline.addLast(new HttpObjectAggregator(MAX_HTTP_CONTENT));
        pipeline.addLast(new WebSocketClientProtocolHandler(WebSocketClientProtocolConfig.newBuilder()
                .webSocketUri(remote).allowExtensions(false).performMasking(true).allowMaskMismatch(false)
                .maxFramePayloadLength(maxFrame).withUTF8Validator(false)
                .handshakeTimeoutMillis(HANDSHAKE_TIMEOUT_MS).sendCloseFrame(null).build()));
    }

    private static final class WebSocketFlowControl extends ChannelDuplexHandler {
        private boolean closeReceived;

        @Override
        public void channelRead(ChannelHandlerContext ctx, Object message) {
            if (closeReceived) {
                ReferenceCountUtil.release(message);
                return;
            }
            closeReceived = message instanceof CloseWebSocketFrame;
            ctx.fireChannelRead(message);
        }

        @Override
        public void write(ChannelHandlerContext ctx, Object message, ChannelPromise promise) {
            // Application data has its own queue limit. HTTP and control replies bypass that queue.
            if (!(message instanceof BinaryWebSocketFrame) && !ctx.channel().isWritable()) {
                ReferenceCountUtil.release(message);
                ctx.close();
                promise.tryFailure(new ClosedChannelException());
                return;
            }
            ctx.write(message, promise);
        }
    }

    private static final class NioEndpoint implements Endpoint {
        final NioEventLoopGroup group = new NioEventLoopGroup(1);
        final ChannelGroup children = new DefaultChannelGroup(ImmediateEventExecutor.INSTANCE, true);
        final AtomicBoolean stopping = new AtomicBoolean();
        Channel channel;
        InetSocketAddress address;

        @Override
        public InetSocketAddress address() {
            return address;
        }

        @Override
        public void close() {
            if (!stopping.compareAndSet(false, true)) return;
            if (channel != null) channel.close();
            children.close();
            group.shutdownGracefully(0, SOCKET_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        }
    }

    private static final class PeerHandler extends SimpleChannelInboundHandler<Object> implements Peer {
        private final Channel channel;
        private final boolean webSocket;
        private final int maxFrame;
        private final Listener listener;
        private final Promise<Void> upgraded;
        private final boolean server;
        private final AtomicInteger pendingWrites = new AtomicInteger();
        private final AtomicBoolean closing = new AtomicBoolean();
        private volatile boolean opened;
        private ScheduledFuture<?> upgradeDeadline;
        private ScheduledFuture<?> helloDeadline;

        PeerHandler(Channel channel, boolean webSocket, int maxFrame, Listener listener, Promise<Void> upgraded,
                    boolean server) {
            this.channel = channel;
            this.webSocket = webSocket;
            this.maxFrame = maxFrame;
            this.listener = listener;
            this.upgraded = upgraded;
            this.server = server;
        }

        @Override
        public void channelActive(ChannelHandlerContext ctx) {
            if (!webSocket) {
                open();
            } else if (upgraded == null) {
                // Netty's server upgrade timer starts at the HTTP request, too late for silent clients.
                upgradeDeadline = ctx.executor().schedule(this::close, HANDSHAKE_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            }
            ctx.fireChannelActive();
        }

        @Override
        public void userEventTriggered(ChannelHandlerContext ctx, Object event) {
            if (event instanceof WebSocketServerProtocolHandler.HandshakeComplete
                    || event == WebSocketClientProtocolHandler.ClientHandshakeStateEvent.HANDSHAKE_COMPLETE) {
                cancelUpgradeDeadline();
                open();
                if (upgraded != null && opened) upgraded.trySuccess(null);
            }
            ctx.fireUserEventTriggered(event);
        }

        private void open() {
            if (opened || closing.get() || !channel.isActive()) return;
            opened = true;
            if (server) helloDeadline = channel.eventLoop().schedule(this::close, HELLO_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            listener.opened(this);
        }

        @Override
        protected void channelRead0(ChannelHandlerContext ctx, Object message) {
            if (closing.get() || !channel.isActive()) return;
            ByteBuf data;
            if (opened && !webSocket && message instanceof ByteBuf) {
                data = (ByteBuf) message;
            } else if (opened && webSocket && message instanceof BinaryWebSocketFrame
                    && ((BinaryWebSocketFrame) message).isFinalFragment()) {
                data = ((BinaryWebSocketFrame) message).content();
            } else {
                // Netty consumes ping/pong/close. Text and fragmented data are not our wire format.
                close();
                return;
            }
            int size = data.readableBytes();
            if (size == 0 || size > maxFrame) {
                close();
                return;
            }
            byte[] payload = new byte[size];
            data.readBytes(payload);
            listener.received(this, payload);
        }

        @Override
        public void channelInactive(ChannelHandlerContext ctx) {
            closing.set(true);
            cancelUpgradeDeadline();
            handshakeComplete();
            if (upgraded != null && !upgraded.isDone()) upgraded.tryFailure(new ClosedChannelException());
            if (opened) {
                opened = false;
                listener.closed(this);
            }
            ctx.fireChannelInactive();
        }

        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
            if (upgraded != null) upgraded.tryFailure(cause);
            close();
        }

        private void cancelUpgradeDeadline() {
            if (upgradeDeadline != null) {
                upgradeDeadline.cancel(false);
                upgradeDeadline = null;
            }
        }

        @Override public boolean supportsStatusProbe() { return server; }

        @Override public void handshakeComplete() {
            if (server && !channel.eventLoop().inEventLoop()) {
                if (!closing.get()) channel.eventLoop().execute(this::handshakeComplete);
                return;
            }
            if (helloDeadline != null) {
                helloDeadline.cancel(false);
                helloDeadline = null;
            }
        }

        @Override public void sendAndClose(byte[] payload) {
            if (payload.length == 0 || payload.length > maxFrame) throw new IllegalArgumentException("Invalid payload length");
            if (opened && closing.compareAndSet(false, true)) {
                ByteBuf data = Unpooled.wrappedBuffer(payload);
                channel.writeAndFlush(webSocket ? new BinaryWebSocketFrame(data) : data)
                        .addListener(ChannelFutureListener.CLOSE);
            }
        }

        @Override
        public void send(byte[] payload) {
            Objects.requireNonNull(payload, "payload");
            if (payload.length == 0 || payload.length > maxFrame) {
                throw new IllegalArgumentException("Invalid payload length: " + payload.length);
            }
            // Reserve before scheduling even when the caller is not on the Netty worker.
            int pending;
            do {
                if (!opened || closing.get() || !channel.isActive()) return;
                pending = pendingWrites.get();
                if (pending >= MAX_PENDING_WRITES) {
                    close();
                    return;
                }
            } while (!pendingWrites.compareAndSet(pending, pending + 1));

            ByteBuf data = Unpooled.wrappedBuffer(payload);
            channel.writeAndFlush(webSocket ? new BinaryWebSocketFrame(data) : data).addListener(written -> {
                pendingWrites.decrementAndGet();
                if (!written.isSuccess()) close();
            });
        }

        @Override
        public void close() {
            if (closing.compareAndSet(false, true)) channel.close();
        }
    }
}
