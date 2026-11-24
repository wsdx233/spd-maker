package dev.spdmaker.mp.server;

import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.transport.NettyTransport;

import java.io.IOException;
import java.net.InetSocketAddress;

/** Host-only byte transport. Both listeners just enqueue events; neither endpoint dispatches game work. */
final class LocalConnection implements NettyTransport.Endpoint {
    private final InetSocketAddress address;
    private final Side host, room;
    private boolean closed;

    LocalConnection(InetSocketAddress address, NettyTransport.Listener client, NettyTransport.Listener server) {
        this.address = address;
        host = new Side(client);
        room = new Side(server);
    }

    synchronized void open() throws IOException {
        room.other = host;
        host.other = room;
        room.open();
        if (closed) throw new IOException("Room did not accept the local connection");
        host.open();
    }

    synchronized boolean closed() { return closed; }
    @Override public InetSocketAddress address() { return address; }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        try {
            room.notifyClosed();
        } finally {
            host.notifyClosed();
        }
    }

    private final class Side implements NettyTransport.Peer {
        private final NettyTransport.Listener listener;
        private Side other;
        private boolean opened;

        Side(NettyTransport.Listener listener) { this.listener = listener; }

        void open() {
            opened = true;
            listener.opened(this);
        }

        @Override public void send(byte[] payload) {
            if (payload.length == 0 || payload.length > Wire.MAX_FRAME) throw new IllegalArgumentException("Invalid frame length");
            synchronized (LocalConnection.this) {
                // send transfers ownership of the already encoded payload to the normal bounded inbox.
                if (!closed && other.opened) other.listener.received(other, payload);
            }
        }

        @Override public void close() { LocalConnection.this.close(); }

        void notifyClosed() { if (opened) listener.closed(this); }
    }
}
