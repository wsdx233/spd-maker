package dev.spdmaker.mp.server;

import dev.spdmaker.mp.protocol.MirrorGrid;
import dev.spdmaker.mp.protocol.MirrorSections;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.transport.NettyTransport;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.Test;

import static org.junit.Assert.*;

public final class RemoteOutboxTest {
    private static final int SIDE = 3;

    private static final class Peer implements NettyTransport.Peer {
        final BlockingQueue<byte[]> sent = new LinkedBlockingQueue<>();
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release;
        volatile Thread sender;

        Peer(boolean block) { release = new CountDownLatch(block ? 1 : 0); }

        @Override public void send(byte[] payload) {
            sender = Thread.currentThread();
            entered.countDown();
            try {
                if (!release.await(5, TimeUnit.SECONDS)) return;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            sent.add(payload);
        }

        @Override public void close() { release.countDown(); }

        Wire.Packet take() throws IOException, InterruptedException {
            byte[] payload = sent.poll(5, TimeUnit.SECONDS);
            assertNotNull("packet missing", payload);
            return Wire.decode(payload);
        }
    }

    @Test public void fifoKeepsControlAndResetBehindThePrecedingPublication() throws Exception {
        RemoteOutbox outbox = new RemoteOutbox();
        Peer peer = new Peer(false);
        RemoteOutbox.Link link = new RemoteOutbox.Link(peer);
        CountDownLatch closed = new CountDownLatch(1);
        try {
            assertTrue(outbox.offer(link, new Wire.RoomState(Wire.Phase.PLAYING, 1, 1), null, null));
            assertTrue(outbox.offer(link, snapshot(1), delta(1, "雪 🗝"),
                    new Wire.Prompt(0, Wire.PromptKind.NONE, "", "", List.of(), List.of())));
            assertTrue(outbox.offer(link, new Wire.Error("notice"), null, null));
            assertTrue(outbox.offer(link, new Wire.RoomState(Wire.Phase.PLAYING, 2, 1), null, null));
            assertTrue(outbox.offer(link, snapshot(2), delta(2, "restart"), null));
            assertTrue(outbox.finish(new NettyTransport.Endpoint() {
                @Override public InetSocketAddress address() { throw new UnsupportedOperationException(); }
                @Override public void close() { closed.countDown(); }
            }));
            assertFalse(outbox.offer(link, new Wire.Pong(5), null, null));
            assertEquals(1, ((Wire.RoomState) peer.take()).run);
            assertEquals(1, ((Wire.Snapshot) peer.take()).revision);
            Wire.Mirror first = (Wire.Mirror) peer.take();
            assertEquals(0, first.baseRevision);
            assertEquals(MirrorSections.MAP, first.segments.get(0).id);
            assertArrayEquals("雪 🗝".getBytes(StandardCharsets.UTF_8), first.segments.get(0).inflate());
            assertTrue(peer.take() instanceof Wire.Prompt);
            assertEquals("notice", ((Wire.Error) peer.take()).reason);
            assertEquals(2, ((Wire.RoomState) peer.take()).run);
            assertEquals(2, ((Wire.Snapshot) peer.take()).revision);
            Wire.Mirror restart = (Wire.Mirror) peer.take();
            assertEquals(2, restart.revision);
            assertEquals(0, restart.baseRevision);
            assertNotSame(Thread.currentThread(), peer.sender);
            assertTrue(closed.await(5, TimeUnit.SECONDS));
        } finally {
            outbox.cancel();
        }
    }

    @Test public void stalledLinkIsBoundedAndRetirementPurgesItsQueuedFrames() throws Exception {
        RemoteOutbox outbox = new RemoteOutbox();
        Peer old = new Peer(true), rejoined = new Peer(false);
        RemoteOutbox.Link oldLink = new RemoteOutbox.Link(old), newLink = new RemoteOutbox.Link(rejoined);
        try {
            assertTrue(outbox.offer(oldLink, new Wire.Pong(0), null, null));
            assertTrue(old.entered.await(5, TimeUnit.SECONDS));
            int accepted = 1;
            while (accepted < 48 && outbox.offer(oldLink, new Wire.Pong(accepted), null, null)) accepted++;
            assertEquals(12, accepted); // Includes the in-flight write.
            outbox.retire(oldLink);
            assertFalse(outbox.offer(oldLink, new Wire.Error("must not bypass FIFO"), null, null));
            assertTrue(outbox.offer(newLink, snapshot(3), delta(3, "rejoined"), null));
            old.release.countDown();
            assertEquals(3, ((Wire.Snapshot) rejoined.take()).revision);
            assertEquals(0, ((Wire.Mirror) rejoined.take()).baseRevision);
            assertEquals(1, old.sent.size()); // Only the write that started before retirement.
        } finally {
            outbox.cancel();
            old.release.countDown();
        }
    }

    @Test public void localTextUsesTheExactFormerUtf8ChargeAndAnIsolatedGrid() {
        String input = "ASCII-é-雪-🗝-\uD800-x-\uDC00";
        LocalMirror.Text text = new LocalMirror.Text(input);
        byte[] encoded = input.getBytes(StandardCharsets.UTF_8);
        assertEquals(encoded.length, text.utf8Bytes);
        assertEquals(new String(encoded, StandardCharsets.UTF_8), text.value);
        byte[] ownerGrid = MirrorGrid.create(SIDE, SIDE);
        Object[] sections = {text, null, null, null, ownerGrid};
        LocalMirror local = new WorldMirror.Delta(1, 0, 1, 0, sections, encoded.length + ownerGrid.length).localFrame();
        Object[] received = local.takeSections();
        assertSame(text, received[0]);
        assertArrayEquals(ownerGrid, (byte[]) received[MirrorGrid.SEGMENT - 1]);
        assertNotSame(ownerGrid, received[MirrorGrid.SEGMENT - 1]);
        assertNull(local.takeSections());
    }

    private static Wire.Snapshot snapshot(int revision) {
        return new Wire.Snapshot(revision, 0, 1, 0, Wire.Mode.GROUP, Wire.Stair.NONE, SIDE, SIDE, false, 0,
                new byte[SIDE * SIDE], List.of(), List.of(), 0, new byte[SIDE * SIDE], List.of());
    }

    private static WorldMirror.Delta delta(int revision, String text) {
        Object[] sections = new Object[MirrorSections.FEATURES];
        Arrays.fill(sections, new LocalMirror.Text("{}"));
        LocalMirror.Text map = new LocalMirror.Text(text);
        sections[MirrorSections.MAP - 1] = map;
        sections[3] = null; // No effects on a reset.
        byte[] grid = MirrorGrid.create(SIDE, SIDE);
        sections[MirrorGrid.SEGMENT - 1] = grid;
        return new WorldMirror.Delta(revision, 0, 1, 0, sections, (int) map.utf8Bytes + 12 + grid.length);
    }
}
