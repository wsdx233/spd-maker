package dev.spdmaker.mp.discovery;

import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.transport.NettyTransport;
import dev.spdmaker.mp.transport.nat.AddressGuard;
import dev.spdmaker.mp.transport.nat.Candidate;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.websocketx.ContinuationWebSocketFrame;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import static org.junit.Assert.*;

/** A loopback relay exercising the real WebSocket and NIP-01 stack, without public network access. */
public final class NostrDiscoveryProviderTest {
    private static final String PUB_TOPIC = "spd-maker-mp-v1", SIGNAL_TOPIC = "spd-maker-punch-v1";
    private static final byte[] HOST = secret(7), BROWSER = secret(8), PEER = secret(9);
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test(timeout = 15000) public void listsMinedRoomsResubscribesAndFlushesOfflineWithoutDroppingSignaling() throws Exception {
        try (MockRelay relay = new MockRelay(true);
             NostrDiscoveryProvider host = relay.provider(HOST);
             NostrDiscoveryProvider browser = relay.provider(BROWSER)) {
            Updates updates = new Updates();
            BlockingQueue<NostrDiscoveryProvider.Signal> acks = new LinkedBlockingQueue<>(), requests = new LinkedBlockingQueue<>();
            browser.startDiscovery(updates);
            browser.startSignaling(acks::add);
            Message rooms = relay.await(m -> m.is("REQ", "rooms"));
            Message punch = relay.await(m -> m.channel == rooms.channel && m.is("REQ", "punch"));
            assertEquals(Collections.singletonList(browser.publicKey()), ((Map<?, ?>) punch.parts.get(2)).get("#p"));
            assertEquals(Collections.singletonList(30078L), ((Map<?, ?>) rooms.parts.get(2)).get("kinds"));
            assertEquals(Collections.singletonList(PUB_TOPIC), ((Map<?, ?>) rooms.parts.get(2)).get("#t"));
            host.startSignaling(requests::add);
            relay.await(m -> m.channel != rooms.channel && m.is("REQ", "punch"));

            PublishSpec spec = spec("Dungeon / 迷宫");
            host.startPublish(spec);
            ServerListing room = take(updates.found);
            assertEquals(spec.listing.name, room.name);
            assertEquals(spec.listing.transport, room.transport);
            assertEquals(spec.listing.p2pHint, room.p2pHint);
            assertEquals(spec.listing.natHint, room.natHint);
            assertEquals(spec.listing.host, room.host);
            assertEquals(ServerListing.NOSTR, room.sources);
            assertEquals(host.publicKey(), room.hostPubkey);
            Map<?, ?> online = take(relay.accepted);
            assertTrue(hasWork(online));

            rooms.channel.close().sync();
            Message rejoined = relay.await(m -> m.channel != rooms.channel && m.is("REQ", "rooms"));
            relay.await(m -> m.channel == rejoined.channel && m.is("REQ", "punch"));
            relay.inject("rooms", online); // The same advertisement over the new connection is not a new result.
            browser.stopDiscovery();
            relay.await(m -> m.channel == rejoined.channel && m.is("CLOSE", "rooms"));
            assertTrue(rejoined.channel.isActive());

            byte[] nonce = new byte[16];
            nonce[15] = 3;
            Candidate candidate = new Candidate(Candidate.Type.STUN, new InetSocketAddress("8.8.4.4", 33122));
            browser.sendSignal(host.publicKey(), "req", nonce, -42, Collections.singletonList(candidate));
            NostrDiscoveryProvider.Signal req = take(requests);
            assertEquals(browser.publicKey(), req.sender);
            assertEquals("req", req.action);
            assertArrayEquals(nonce, req.nonce);
            assertEquals(-42, req.conv);
            assertEquals(candidate.address, req.candidates.get(0).address);
            host.sendSignal(browser.publicKey(), "ack", req.nonce, req.conv, Collections.singletonList(candidate));
            NostrDiscoveryProvider.Signal ack = take(acks);
            assertEquals("ack", ack.action);
            assertArrayEquals(nonce, ack.nonce);
            assertEquals(host.publicKey(), ack.sender);
            assertTrue(updates.found.isEmpty());

            browser.startDiscovery(updates);
            relay.await(m -> m.channel == rejoined.channel && m.is("REQ", "rooms"));
            host.updatePublish(spec("Updated"));
            assertEquals("Updated", take(updates.found).name);
            host.close(); // Relay requires PoW, also for the best-effort offline replacement.
            assertEquals(host.publicKey(), take(updates.offline));
            relay.inject("rooms", online);
            relay.inject("rooms", advertisement(PEER, now(), p2pContent()).object());
            assertEquals(key(PEER), take(updates.found).hostPubkey);
            assertTrue(updates.found.isEmpty());
        }
    }

    @Test(timeout = 12000) public void rejectsForgedStaleAndMisaddressedEventsAndReplayedNonces() throws Exception {
        try (MockRelay relay = new MockRelay(false); NostrDiscoveryProvider browser = relay.provider(BROWSER)) {
            Updates updates = new Updates();
            BlockingQueue<NostrDiscoveryProvider.Signal> signals = new LinkedBlockingQueue<>();
            browser.startDiscovery(updates);
            browser.startSignaling(signals::add);
            relay.await(m -> m.is("REQ", "rooms"));
            relay.await(m -> m.is("REQ", "punch"));
            long now = now();
            Map<String, Object> room = p2pContent();
            Map<String, Object> forged = advertisement(PEER, now, room).object();
            String sig = (String) forged.get("sig");
            forged.put("sig", (sig.startsWith("a") ? "b" : "a") + sig.substring(1));
            relay.inject("rooms", forged);
            relay.inject("rooms", advertisement(PEER, now - 301, room).object());
            room.put("players", 5);
            relay.inject("rooms", advertisement(PEER, now, room).object());
            relay.inject("rooms", advertisement(PEER, now, p2pContent()).object());
            assertEquals("Pure P2P", take(updates.found).name);
            assertTrue(updates.found.isEmpty());

            // Retaining a known event ID is not proof that its payload is authenticated on a later browse.
            browser.stopDiscovery();
            relay.await(m -> m.is("CLOSE", "rooms"));
            browser.startDiscovery(updates);
            relay.await(m -> m.is("REQ", "rooms"));
            room.put("players", 1);
            room.put("name", "Injected");
            Map<String, Object> modified = advertisement(PEER, now, p2pContent()).object();
            modified.put("content", MiniJson.stringify(room));
            relay.inject("rooms", modified);
            relay.inject("rooms", advertisement(PEER, now, p2pContent()).object());
            assertEquals("Pure P2P", take(updates.found).name);
            assertTrue(updates.found.isEmpty());

            String zero = "00000000000000000000000000000000", one = "10000000000000000000000000000000";
            relay.inject("punch", signal(now - 61, browser.publicKey(), zero, 1).object());
            relay.inject("punch", signal(now + 120, browser.publicKey(), zero, 2).object());
            relay.inject("punch", signal(now, key(HOST), zero, 3).object());
            relay.inject("punch", signal(now, browser.publicKey(), zero, 4).object());
            relay.inject("punch", signal(now, browser.publicKey(), zero, 5).object()); // Different event hash, same nonce.
            relay.inject("punch", signal(now, browser.publicKey(), one, 6).object());
            NostrDiscoveryProvider.Signal first = take(signals);
            assertEquals(4, first.conv);
            assertEquals(1, first.candidates.size());
            assertEquals("8.8.4.4", first.candidates.get(0).address.getAddress().getHostAddress());
            assertEquals(6, take(signals).conv);
            assertTrue(signals.isEmpty());
        }
    }

    @Test(timeout = 8000) public void reportsPunchFailureAfterSignedAckWithoutUsablePaths() throws Exception {
        try (MockRelay relay = new MockRelay(false); NostrDiscoveryProvider host = relay.provider(HOST)) {
            host.startSignaling(request -> host.sendSignal(request.sender, "ack", request.nonce, request.conv,
                    Collections.emptyList()));
            relay.await(m -> m.is("REQ", "punch"));
            URI relayUri = relay.endpoint();
            DiscoveryOptions options = DiscoveryOptions.parse(relayUri.toString(), "-", "-", "-");
            AddressGuard loopbackOnly = new AddressGuard() {
                @Override public boolean allowsInfrastructure(InetSocketAddress address) {
                    return relay.loopback.equals(address.getAddress()) && address.getPort() == relayUri.getPort();
                }

                @Override public boolean allows(InetSocketAddress address, boolean lan) {
                    return lan && relay.loopback.equals(address.getAddress()) && address.getPort() >= 1024;
                }
            };
            AtomicReference<String> stage = new AtomicReference<>();
            NettyTransport.Listener listener = new NettyTransport.Listener() {
                @Override public void opened(NettyTransport.Peer peer) { peer.close(); }
                @Override public void received(NettyTransport.Peer peer, byte[] payload) { }
                @Override public void closed(NettyTransport.Peer peer) { }
            };
            DiscoveryCache cache = new DiscoveryCache(temporary.newFolder());
            assertThrows(IOException.class, () -> {
                try (NettyTransport.Endpoint ignored = P2pRooms.connect(URI.create("p2p://" + host.publicKey()),
                        cache, options, listener, stage::set, loopbackOnly, new InetSocketAddress(relay.loopback, 0))) {
                    fail("A room without any permitted paths cannot connect");
                }
            });
            assertEquals("NAT traversal failed (strict NAT)", stage.get());
        }
    }

    private static Map<String, Object> p2pContent() {
        Map<String, Object> content = new LinkedHashMap<>(), p2p = new LinkedHashMap<>();
        content.put("name", "Pure P2P");
        content.put("mode", "GROUP");
        content.put("combat", 0);
        content.put("phase", "LOBBY");
        content.put("players", 1);
        content.put("maxPlayers", 4);
        content.put("mods", 0);
        content.put("gameVer", "test");
        content.put("protoVer", Wire.VERSION);
        p2p.put("nat", "P2P_STRICT");
        p2p.put("ipv6", false);
        p2p.put("relay", false);
        content.put("p2p", p2p);
        return content;
    }

    private static NostrClient.Event advertisement(byte[] author, long at, Map<String, Object> content) {
        return NostrClient.Event.sign(key(author), at, 30078, Arrays.asList(Arrays.asList("d", "local-fixture"),
                Arrays.asList("t", PUB_TOPIC), Arrays.asList("expiration", Long.toString(at + 300))), MiniJson.stringify(content), author);
    }

    private static NostrClient.Event signal(long at, String target, String nonce, int conv) {
        String content = "{\"action\":\"req\",\"nonce\":\"" + nonce + "\",\"conv\":" + conv + ",\"candidates\":["
                + "{\"ip\":\"127.0.0.1\",\"port\":33122,\"type\":\"LAN\"},"
                + "{\"ip\":\"8.8.4.4\",\"port\":22,\"type\":\"UPNP\"},"
                + "{\"ip\":\"8.8.4.4\",\"port\":33122,\"type\":\"STUN\"}]}";
        return NostrClient.Event.sign(key(PEER), at, 25078, Arrays.asList(Arrays.asList("p", target), Arrays.asList("t", SIGNAL_TOPIC)), content, PEER);
    }

    private static PublishSpec spec(String name) {
        return new PublishSpec("test-room", new ServerListing(name, "8.8.4.4", 33122, ServerListing.Transport.TCP,
                null, ServerListing.NatHint.FRP, "4.0.3", Wire.VERSION, Wire.Mode.SPLIT, 1, Wire.Phase.PLAYING,
                2, 4, 1, 0, 0).withP2p(ServerListing.NatHint.P2P_CONE), false, false, true, false);
    }

    private static long now() { return System.currentTimeMillis() / 1000; }

    private static String key(byte[] secret) { return Secp256k1Schnorr.hex(Secp256k1Schnorr.publicKey(secret)); }

    private static byte[] secret(int last) {
        byte[] secret = new byte[32];
        secret[31] = (byte) last;
        return secret;
    }

    private static <T> T take(BlockingQueue<T> queue) throws InterruptedException {
        T value = queue.poll(5, TimeUnit.SECONDS);
        assertNotNull("Timed out waiting for relay event", value);
        return value;
    }

    private static boolean hasWork(Map<?, ?> event) {
        if (!((String) event.get("id")).startsWith("00")) return false;
        for (Object tag : (List<?>) event.get("tags")) {
            if (tag instanceof List && ((List<?>) tag).size() == 3 && "nonce".equals(((List<?>) tag).get(0))) return true;
        }
        return false;
    }

    private static final class Updates implements DiscoveryProvider.DiscoveryListener {
        final BlockingQueue<ServerListing> found = new LinkedBlockingQueue<>();
        final BlockingQueue<String> offline = new LinkedBlockingQueue<>();

        @Override public void found(ServerListing listing) { found.add(listing); }
        @Override public void offline(String sender, long time) { offline.add(sender); }
    }

    static final class Message {
        final Channel channel;
        final List<?> parts;

        Message(Channel channel, List<?> parts) { this.channel = channel; this.parts = parts; }

        boolean is(String command, String subscription) {
            return parts.size() >= 2 && command.equals(parts.get(0)) && subscription.equals(parts.get(1));
        }
    }

    static final class MockRelay implements AutoCloseable {
        final NioEventLoopGroup loop = new NioEventLoopGroup(1, NostrClient.daemon("mock-nostr-relay"));
        final Map<Channel, Map<String, Map<?, ?>>> filters = new LinkedHashMap<>();
        final BlockingQueue<Message> messages = new LinkedBlockingQueue<>();
        final BlockingQueue<Map<?, ?>> accepted = new LinkedBlockingQueue<>();
        final Channel listener;
        final boolean requireWork;
        final InetAddress loopback = InetAddress.getByAddress(new byte[] {127, 0, 0, 1});

        MockRelay(boolean requireWork) throws InterruptedException, UnknownHostException {
            this.requireWork = requireWork;
            listener = new ServerBootstrap().group(loop).channel(NioServerSocketChannel.class)
                    .childHandler(new ChannelInitializer<SocketChannel>() {
                        @Override protected void initChannel(SocketChannel channel) {
                            channel.pipeline().addLast(new HttpServerCodec(), new HttpObjectAggregator(8192),
                                    new WebSocketServerProtocolHandler("/relay", null, false, MiniJson.MAX_BYTES),
                                    new Reader());
                        }
                    }).bind(new InetSocketAddress(loopback, 0)).sync().channel();
        }

        URI endpoint() {
            int port = ((InetSocketAddress) listener.localAddress()).getPort();
            return URI.create("ws://127.0.0.1:" + port + "/relay");
        }
        NostrDiscoveryProvider provider(byte[] secret) {
            int port = ((InetSocketAddress) listener.localAddress()).getPort();
            // This hostname cannot resolve publicly. The only permitted connection is the guard's vetted socket.
            URI uri = URI.create("ws://mock-relay.invalid:" + port + "/relay");
            return new NostrDiscoveryProvider(Collections.singletonList(uri), secret, new AddressGuard() {
                @Override public List<InetSocketAddress> resolveInfrastructure(String host, int requested) {
                    assertEquals("mock-relay.invalid", host);
                    assertEquals(port, requested);
                    return Collections.singletonList(new InetSocketAddress(loopback, port));
                }

                @Override public boolean allowsInfrastructure(InetSocketAddress address) {
                    return address.getPort() == port && loopback.equals(address.getAddress());
                }
            });
        }

        Message await(Predicate<Message> match) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            for (long remaining; (remaining = deadline - System.nanoTime()) > 0;) {
                Message m = messages.poll(remaining, TimeUnit.NANOSECONDS);
                if (m == null) break;
                if (match.test(m)) return m;
            }
            throw new AssertionError("Timed out waiting for client command");
        }

        void inject(String id, Map<?, ?> event) {
            loop.next().execute(() -> filters.forEach((channel, subscriptions) -> {
                if (subscriptions.containsKey(id)) fragmented(channel, Arrays.asList("EVENT", id, event));
            }));
        }

        private static void fragmented(Channel channel, List<?> frame) {
            String data = MiniJson.stringify(frame);
            channel.write(new TextWebSocketFrame(false, 0, data.substring(0, 10)));
            channel.writeAndFlush(new ContinuationWebSocketFrame(true, 0, data.substring(10)));
        }

        private static void write(Channel channel, List<?> frame) {
            channel.writeAndFlush(new TextWebSocketFrame(MiniJson.stringify(frame)));
        }

        @Override public void close() {
            listener.close().syncUninterruptibly();
            loop.shutdownGracefully(0, 1, TimeUnit.SECONDS).syncUninterruptibly();
        }

        private final class Reader extends SimpleChannelInboundHandler<TextWebSocketFrame> {
            @Override protected void channelRead0(ChannelHandlerContext ctx, TextWebSocketFrame frame) throws Exception {
                List<?> parts = (List<?>) MiniJson.parse(frame.text());
                Channel channel = ctx.channel();
                Map<String, Map<?, ?>> subscriptions = filters.computeIfAbsent(channel, ignored -> new LinkedHashMap<>());
                if ("REQ".equals(parts.get(0))) {
                    subscriptions.put((String) parts.get(1), (Map<?, ?>) parts.get(2));
                    write(channel, Arrays.asList("EOSE", parts.get(1)));
                } else if ("CLOSE".equals(parts.get(0))) subscriptions.remove(parts.get(1));
                else if ("EVENT".equals(parts.get(0))) {
                    Map<?, ?> event = (Map<?, ?>) parts.get(1);
                    boolean room = Long.valueOf(30078).equals(event.get("kind"));
                    boolean ok = !room || !requireWork || hasWork(event);
                    write(channel, Arrays.asList("OK", event.get("id"), ok, ok ? "" : "pow: difficulty 8 is required"));
                    if (ok) {
                        accepted.add(event);
                        filters.forEach((recipient, subs) -> subs.forEach((id, filter) -> {
                            if (!((List<?>) filter.get("kinds")).contains(event.get("kind"))) return;
                            if (filter.containsKey("#p") && !((List<?>) event.get("tags")).contains(
                                    Arrays.asList("p", ((List<?>) filter.get("#p")).get(0)))) return;
                            fragmented(recipient, Arrays.asList("EVENT", id, event));
                        }));
                    }
                }
                messages.add(new Message(channel, parts));
            }

            @Override public void channelInactive(ChannelHandlerContext ctx) { filters.remove(ctx.channel()); }
        }
    }
}
