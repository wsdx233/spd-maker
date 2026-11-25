package dev.spdmaker.mp.server;

import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.transport.NettyTransport;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Iterator;

/** One room's FIFO for detached remote publications and control packets. Never runs authority work. */
final class RemoteOutbox {
    private static final int MAX_JOBS = 48, MAX_PEER_JOBS = 12;
    private static final int MAX_BYTES = 32 * 1024 * 1024, MAX_PEER_BYTES = 12 * 1024 * 1024;
    // Allowance for bounded controls and packet overhead. Snapshots and mirror text add a
    // projection-size charge. The queued and currently encoding jobs both count against the limits.
    private static final int PACKET_CHARGE = 2 * Wire.MAX_FRAME;

    private final ArrayDeque<Job> queue = new ArrayDeque<>();
    private int jobs, bytes;
    private boolean accepting = true;
    private volatile boolean cancelled;
    private Thread worker;
    private NettyTransport.Endpoint finishing;

    static final class Link {
        final NettyTransport.Peer peer;
        private volatile boolean retired;
        private int jobs, bytes;

        Link(NettyTransport.Peer peer) { this.peer = peer; }
        boolean retired() { return retired; }
    }

    /** A publication is admitted as a unit: snapshot, optional mirror, then optional prompt. */
    synchronized boolean offer(Link link, Wire.Packet first, WorldMirror.Delta mirror, Wire.Prompt prompt) {
        if (!accepting || link.retired) return false;
        long charge = (first instanceof Wire.Snapshot ? snapshotCharge((Wire.Snapshot) first) : PACKET_CHARGE)
                + (mirror == null ? 0 : 2L * mirror.plainBytes) + (prompt == null ? 0 : PACKET_CHARGE);
        if (jobs >= MAX_JOBS || link.jobs >= MAX_PEER_JOBS
                || charge > MAX_BYTES - bytes || charge > MAX_PEER_BYTES - link.bytes) return false;
        if (worker == null) {
            Thread thread = new Thread(this::run, "spd-room-send");
            thread.setDaemon(true);
            thread.start();
            worker = thread;
        }
        queue.addLast(new Job(link, first, mirror, prompt, (int) charge));
        jobs++;
        bytes += charge;
        link.jobs++;
        link.bytes += charge;
        notifyAll();
        return true;
    }

    private static long snapshotCharge(Wire.Snapshot snapshot) {
        // These DTOs carry bounded names/content IDs. Count the projected records as well as the arrays;
        // do not rely on encoded limits alone, which are not checked until the worker sees the packet.
        long charge = PACKET_CHARGE + (long) snapshot.tiles.length + snapshot.visible.length
                + 512L * snapshot.entities.size() + 1024L * snapshot.inventory.size();
        for (Wire.Member member : snapshot.members) {
            charge += 256L * member.effects.size();
            if (member.intent != null) charge += 32L * member.intent.route.size();
        }
        return charge;
    }

    synchronized void retire(Link link) {
        if (link.retired) return;
        link.retired = true;
        for (Iterator<Job> it = queue.iterator(); it.hasNext();) {
            Job job = it.next();
            if (job.link == link) {
                it.remove();
                release(job);
            }
        }
    }

    /** Explicit close discards pending packets and never waits for compression or Netty. */
    synchronized void cancel() {
        accepting = false;
        cancelled = true;
        clear();
        notifyAll();
    }

    /** Fatal errors are best effort: drain the already bounded FIFO before closing the endpoint. */
    synchronized boolean finish(NettyTransport.Endpoint endpoint) {
        accepting = false;
        if (worker == null) return false;
        finishing = endpoint;
        notifyAll();
        return true;
    }

    private void run() {
        try {
            while (runOne()) { /* ordered */ }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } finally {
            NettyTransport.Endpoint endpoint;
            synchronized (this) {
                cancel();
                worker = null;
                endpoint = finishing;
                finishing = null;
            }
            if (endpoint != null) endpoint.close();
        }
    }

    private boolean runOne() throws InterruptedException {
        Job job;
        synchronized (this) {
            while (queue.isEmpty() && accepting) wait();
            job = queue.pollFirst();
            if (job == null) return false;
        }
        try {
            if (!active(job.link)) return true;
            // Don't send a new decision token and leave the guest waiting on compression
            // for the movement or prompt that belongs to it.
            byte[] first = Wire.encode(job.first);
            byte[] mirror = job.mirror == null ? null : Wire.encode(job.mirror.packet());
            byte[] prompt = job.prompt == null ? null : Wire.encode(job.prompt);
            send(job.link, first);
            if (mirror != null) send(job.link, mirror);
            if (prompt != null) send(job.link, prompt);
        } catch (IOException | RuntimeException | LinkageError e) {
            // Never continue the chain after a failed encode/send. Other peers retain their order.
            retire(job.link);
            job.link.peer.close();
            System.err.println("[SPD Multiplayer] Failed to send remote room state: " + e);
        } finally {
            synchronized (this) { release(job); }
        }
        return true;
    }

    private boolean active(Link link) { return !cancelled && !link.retired; }

    private void send(Link link, byte[] payload) {
        if (active(link)) link.peer.send(payload);
    }

    private void clear() {
        Job job;
        while ((job = queue.pollFirst()) != null) release(job);
    }

    private void release(Job job) {
        jobs--;
        bytes -= job.charge;
        job.link.jobs--;
        job.link.bytes -= job.charge;
    }

    private static final class Job {
        final Link link;
        final Wire.Packet first;
        final WorldMirror.Delta mirror;
        final Wire.Prompt prompt;
        final int charge;

        Job(Link link, Wire.Packet first, WorldMirror.Delta mirror, Wire.Prompt prompt, int charge) {
            this.link = link;
            this.first = first;
            this.mirror = mirror;
            this.prompt = prompt;
            this.charge = charge;
        }
    }
}
