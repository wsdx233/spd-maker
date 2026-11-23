package dev.spdmaker.android;

import dev.spdmaker.lua.LuaMods;
import java.io.EOFException;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.security.DigestException;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import javax.crypto.Mac;
import javax.crypto.ShortBufferException;
import javax.crypto.spec.SecretKeySpec;

/** Opt-in development listener. Authenticated transport, not encrypted transport. */
public final class LuaPushReceiver {
    private static final byte[] MAGIC = "SPDLUA1\n".getBytes(StandardCharsets.US_ASCII);
    private static final int HASH_BYTES = 32;
    private static final int NONCE_BYTES = 32;
    private static final int FRAME_BYTES = Integer.BYTES + HASH_BYTES + NONCE_BYTES;
    private static final int MAX_ZIP_BYTES = 8 * 1024 * 1024;
    private static final long DEADLINE_NANOS = TimeUnit.SECONDS.toNanos(20);
    private static final byte REQUEST = 0;
    private static final byte READY = 1;
    private static final byte ACCEPTED = 2;
    private static final byte REJECTED = 3;

    private static Thread worker;

    private final File cacheDirectory;
    private final Mac mac;
    private final MessageDigest digest;
    private final SecureRandom random = new SecureRandom();
    private final byte[] nonce = new byte[NONCE_BYTES];
    private final byte[] computed = new byte[HASH_BYTES];
    private final ByteBuffer greeting = ByteBuffer.allocate(MAGIC.length + NONCE_BYTES);
    private final ByteBuffer request = ByteBuffer.allocate(FRAME_BYTES + HASH_BYTES);
    private final ByteBuffer response = ByteBuffer.allocate(1 + HASH_BYTES);
    private final ByteBuffer chunk = ByteBuffer.allocate(32 * 1024);

    private LuaPushReceiver(File cacheDirectory, byte[] key) throws IOException {
        this.cacheDirectory = cacheDirectory;
        try {
            mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            digest = MessageDigest.getInstance("SHA-256");
        } catch (GeneralSecurityException e) {
            throw new IOException("Lua push requires HMAC-SHA256 and SHA-256", e);
        }
    }

    public static synchronized void start(File cacheDirectory, String bindAddress, int port, String hexKey)
            throws IOException {
        if (worker != null && worker.isAlive()) throw new IOException("Lua push is already listening");
        if (port < 1 || port > 65535) throw new IOException("Invalid Lua push port");
        InetAddress address = privateAddress(bindAddress);
        if (cacheDirectory == null) throw new IOException("Lua push requires a private cache directory");
        File cache = cacheDirectory.getCanonicalFile();
        if (!cache.isDirectory()) throw new IOException("Lua push cache directory does not exist");

        byte[] key = decodeKey(hexKey);
        LuaPushReceiver receiver;
        try {
            receiver = new LuaPushReceiver(cache, key);
        } finally {
            Arrays.fill(key, (byte) 0);
        }

        ServerSocketChannel server = ServerSocketChannel.open();
        Selector selector = null;
        try {
            selector = Selector.open();
            server.socket().bind(new InetSocketAddress(address, port), 1);
            Selector dispatch = selector;
            Thread thread = new Thread(() -> receiver.serve(server, dispatch), "spd-lua-push");
            thread.setDaemon(true);
            thread.start();
            worker = thread;
        } catch (IOException | RuntimeException | Error e) {
            try {
                server.close();
            } catch (IOException close) {
                e.addSuppressed(close);
            }
            if (selector != null) {
                try {
                    selector.close();
                } catch (IOException close) {
                    e.addSuppressed(close);
                }
            }
            throw e;
        }
    }

    public static synchronized void stop() throws IOException {
        Thread previous = worker;
        if (previous == null) return;
        previous.interrupt();
        try {
            previous.join(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while stopping Lua push.", e);
        }
        if (previous.isAlive()) throw new IOException("Lua push is still shutting down.");
        worker = null;
    }

    private static InetAddress privateAddress(String text) throws IOException {
        if (text != null) {
            InetAddress address = null;
            if (text.matches("(0|[1-9][0-9]{0,2})(\\.(0|[1-9][0-9]{0,2})){3}")) {
                String[] parts = text.split("\\.");
                byte[] octets = new byte[4];
                for (int i = 0; i < octets.length; i++) {
                    int value = Integer.parseInt(parts[i]);
                    if (value > 255) throw new IOException("Invalid Lua push bind address");
                    octets[i] = (byte) value;
                }
                address = InetAddress.getByAddress(octets);
            } else if (text.indexOf(':') >= 0 && text.matches("[0-9A-Fa-f:.]+")) {
                // A numeric IPv6 literal only; never resolve an arbitrary hostname for binding.
                address = InetAddress.getByName(text);
            }
            if (address != null) {
                if (address.isLoopbackAddress()) return address;
                byte[] bytes = address.getAddress();
                int first = bytes[0] & 0xff;
                int second = bytes[1] & 0xff;
                if ((bytes.length == 4 && (first == 10 || (first == 172 && second >= 16 && second <= 31)
                        || (first == 192 && second == 168))) || (bytes.length == 16 && (first & 0xfe) == 0xfc)) {
                    return address;
                }
            }
        }
        throw new IOException("Lua push must bind to an explicit private or loopback IP address");
    }

    private static byte[] decodeKey(String hexKey) throws IOException {
        if (hexKey == null || !hexKey.matches("[0-9A-Fa-f]{64}")) {
            throw new IOException("Lua push requires a 64-character hexadecimal key");
        }
        byte[] key = new byte[32];
        for (int i = 0; i < key.length; i++) {
            key[i] = (byte) ((Character.digit(hexKey.charAt(2 * i), 16) << 4)
                    | Character.digit(hexKey.charAt(2 * i + 1), 16));
        }
        return key;
    }

    private void serve(ServerSocketChannel listener, Selector dispatch) {
        try (ServerSocketChannel server = listener; Selector selector = dispatch) {
            while (!Thread.currentThread().isInterrupted()) {
                SocketChannel connection = server.accept();
                long deadline = System.nanoTime() + DEADLINE_NANOS;
                try (SocketChannel peer = connection) {
                    peer.configureBlocking(false);
                    receive(peer.register(selector, 0), deadline);
                } catch (CleanupFailure e) {
                    // Do not allow cache files to accumulate if the private cache cannot be cleaned.
                    return;
                } catch (IOException | RuntimeException e) {
                    // Close failed peers without disclosing request or runtime details.
                }
                // Deregister the closed peer, even when all its I/O finished without selecting.
                selector.selectNow();
                selector.selectedKeys().clear();
            }
        } catch (IOException ignored) {
            // A listener/selector failure stops this optional service.
        }
    }

    private void receive(SelectionKey key, long deadline) throws IOException {
        random.nextBytes(nonce);
        // Use Buffer signatures rather than Java 9's covariant ByteBuffer methods on API 21.
        ((Buffer) greeting).clear();
        greeting.put(MAGIC).put(nonce);
        ((Buffer) greeting).flip();
        transfer(key, greeting, deadline, true);

        ((Buffer) request).clear();
        transfer(key, request, deadline, false);
        int length = request.getInt(0);
        if (length < 1 || length > MAX_ZIP_BYTES) return;
        sign(REQUEST, computed, 0);
        if (!matches(computed, request.array(), FRAME_BYTES)) return;
        reply(key, READY, deadline);

        File zip = File.createTempFile("spd-lua-", ".zip", cacheDirectory);
        byte result = REJECTED;
        try {
            if (receiveZip(key, deadline, length, zip)) {
                remainingNanos(deadline);
                try {
                    LuaMods.acceptPush(zip);
                    result = ACCEPTED;
                } catch (IOException | RuntimeException ignored) {
                    // The runtime owns validation/installation of authenticated archives.
                }
            }
        } finally {
            if (!zip.delete() && zip.exists()) throw new CleanupFailure();
        }
        reply(key, result, deadline);
    }

    private boolean receiveZip(SelectionKey key, long deadline, int length, File zip) throws IOException {
        digest.reset();
        try (FileOutputStream file = new FileOutputStream(zip)) {
            while (length > 0) {
                int count = Math.min(length, chunk.capacity());
                ((Buffer) chunk).clear();
                ((Buffer) chunk).limit(count);
                transfer(key, chunk, deadline, false);
                file.write(chunk.array(), 0, count);
                digest.update(chunk.array(), 0, count);
                length -= count;
            }
        }
        try {
            digest.digest(computed, 0, HASH_BYTES);
        } catch (DigestException e) {
            throw new AssertionError(e);
        }
        return matches(computed, request.array(), Integer.BYTES);
    }

    // HMAC(K, magic || server nonce || length || ZIP SHA-256 || client nonce || message type).
    private void sign(byte type, byte[] output, int offset) {
        mac.update(MAGIC);
        mac.update(nonce);
        mac.update(request.array(), 0, FRAME_BYTES);
        mac.update(type);
        try {
            mac.doFinal(output, offset);
        } catch (ShortBufferException e) {
            throw new AssertionError(e);
        }
    }

    private void reply(SelectionKey key, byte type, long deadline) throws IOException {
        response.array()[0] = type;
        sign(type, response.array(), 1);
        ((Buffer) response).clear();
        transfer(key, response, deadline, true);
    }

    private static boolean matches(byte[] computed, byte[] received, int offset) {
        int difference = 0;
        for (int i = 0; i < HASH_BYTES; i++) difference |= computed[i] ^ received[offset + i];
        return difference == 0;
    }

    private static long remainingNanos(long deadline) throws SocketTimeoutException {
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0) throw new SocketTimeoutException("Lua push deadline exceeded");
        return remaining;
    }

    private static void transfer(SelectionKey key, ByteBuffer buffer, long deadline, boolean writing)
            throws IOException {
        SocketChannel peer = (SocketChannel) key.channel();
        while (buffer.hasRemaining()) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Lua push stopped.");
            remainingNanos(deadline);
            int count = writing ? peer.write(buffer) : peer.read(buffer);
            if (count < 0) throw new EOFException();
            if (count == 0) {
                key.interestOps(writing ? SelectionKey.OP_WRITE : SelectionKey.OP_READ);
                Selector selector = key.selector();
                long millis = 1 + (remainingNanos(deadline) - 1) / 1_000_000;
                selector.select(millis);
                selector.selectedKeys().clear();
            }
        }
        remainingNanos(deadline);
    }

    private static final class CleanupFailure extends IOException {
        private static final long serialVersionUID = 1L;
    }
}
