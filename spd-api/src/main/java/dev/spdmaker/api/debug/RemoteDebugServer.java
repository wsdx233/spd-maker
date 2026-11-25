package dev.spdmaker.api.debug;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryFlag;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONObject;

/**
 * Explicitly enabled HTTP/1.1 transport for trusted local networks. Authentication
 * does not encrypt traffic; never expose this listener to untrusted networks.
 *
 * <p>Fetch a nonce with {@code GET /api/v1/challenge}. All other requests must
 * send {@code X-SPD-Nonce}, {@code X-SPD-Body-SHA256}, and {@code X-SPD-MAC} as
 * lowercase hex. Key = SHA256(ASCII("SPDDBG2:" + password)). Request MAC =
 * HMAC-SHA256(key, ASCII(nonce + method + raw origin target including query +
 * body hash)). After header authentication, final responses (including errors)
 * have {@code X-SPD-Response-MAC} = HMAC-SHA256(key, ASCII("response:" + nonce
 * + decimal status + SHA256-hex(body))). Pre-authentication failures and the
 * challenge itself are unsigned. Only Content-Length framing is supported.</p>
 */
public final class RemoteDebugServer implements Closeable {
    public static final int DEFAULT_PORT = 8765;
    public static final long MAX_BODY_BYTES = 64L * 1024 * 1024;
    public static final int MAX_JSON_BYTES = 1024 * 1024;
    public static final int MAX_RESPONSE_BYTES = 8 * 1024 * 1024;
    public static final String WARNING = "Remote debugging is unencrypted; use only on a trusted LAN, never on the public internet.";

    private static final String CHALLENGE = "/api/v1/challenge";
    private static final String UPLOAD = "/api/v1/mods/push";
    private static final int MAX_HEADER_BYTES = 16 * 1024;
    private static final int MAX_HEADER_COUNT = 64;
    private static final int WORKERS = 8;
    private static final int HEADER_TIMEOUT = 5_000;
    private static final int BODY_TIMEOUT = 30_000;
    private static final int WRITE_TIMEOUT = 5_000;
    private static final long NONCE_LIFETIME = 30_000;
    private static final long PEER_LIFETIME = 120_000;
    private static final int MAX_PEERS = 2048;
    private static final int MAX_NONCES = 1024;
    private static final int MAX_PEER_NONCES = 32;
    private static final int CHALLENGE_BURST = 16;
    private static final int CHALLENGE_INTERVAL = 125;
    private static final int[] BACKOFF_SECONDS = {10, 30, 60};
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String PASSWORD_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    @FunctionalInterface
    public interface Handler {
        /** Runs on a bounded transport worker; marshal game operations to the owning thread. */
        DebugResponse handle(DebugRequest request) throws Exception;
    }

    /** Only fully authenticated requests with a verified body reach a handler. */
    public static final class DebugRequest {
        private final RequestHead head;
        private final File bodyFile;
        private final byte[] body;
        private final String remoteAddress;

        private DebugRequest(RequestHead head, File bodyFile, byte[] body, String remoteAddress) {
            this.head = head;
            this.bodyFile = bodyFile;
            this.body = body;
            this.remoteAddress = remoteAddress;
        }

        public String method() { return head.method; }
        public String path() { return head.path; }
        /** Raw query text, without '?'; empty when absent. */
        public String query() { return head.query; }
        /** Headers are not covered by the MAC. Use the target or body for application parameters. */
        public String header(String name) { return head.headers.get(name.toLowerCase(Locale.ROOT)); }
        public String remoteAddress() { return remoteAddress; }
        /** For non-upload paths. Use {@link #bodyFile()} for uploads. */
        public byte[] body() {
            if (bodyFile != null) throw new IllegalStateException("Use bodyFile() for an upload");
            return body;
        }
        /** Verified upload; owned by the server and valid only during this handler call. */
        public File bodyFile() { return bodyFile; }
    }

    public static final class DebugResponse {
        private final int status;
        private final String contentType;
        private final byte[] body;
        private final Runnable afterSend;

        private DebugResponse(int status, String contentType, byte[] body, Runnable afterSend) {
            if (status < 200 || status > 599 || status == 204 || status == 205 || status == 304) {
                throw new IllegalArgumentException("Expected a final status that permits a body");
            }
            this.status = status;
            this.contentType = contentType;
            this.body = body;
            this.afterSend = afterSend;
        }

        public static DebugResponse json(int status, String json) {
            return new DebugResponse(status, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8), null);
        }
        public static DebugResponse json(int status, JSONObject json) { return json(status, json.toString()); }
        public static DebugResponse text(int status, String text) {
            return new DebugResponse(status, "text/plain; charset=utf-8", text.getBytes(StandardCharsets.UTF_8), null);
        }
        /** Runs on the worker, after a successful 2xx response is flushed and the socket is closed. */
        public DebugResponse afterSend(Runnable callback) {
            return new DebugResponse(status, contentType, body, callback);
        }
    }

    private final ServerSocket listener;
    private final File stagingParent;
    private final String bindAddress;
    private final byte[] key;
    private final Handler handler;
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(WORKERS, WORKERS,
            0, TimeUnit.SECONDS, new SynchronousQueue<Runnable>(), threads("spd-debug-http"));
    private final ScheduledThreadPoolExecutor watchdog = new ScheduledThreadPoolExecutor(1, threads("spd-debug-deadline"));
    private final Set<Connection> active = Collections.newSetFromMap(new ConcurrentHashMap<Connection, Boolean>());
    private final AuthState auth = new AuthState();
    private final AtomicBoolean closed = new AtomicBoolean();

    private RemoteDebugServer(ServerSocket listener, String bindAddress, String password, File stagingParent, Handler handler) {
        this.listener = listener;
        this.stagingParent = stagingParent;
        this.bindAddress = bindAddress;
        this.key = sha256().digest(("SPDDBG2:" + password).getBytes(StandardCharsets.US_ASCII));
        this.handler = handler;
    }

    public static RemoteDebugServer start(String bindAddress, int port, String password, Handler handler) throws IOException {
        return start(bindAddress, port, password, new File(System.getProperty("java.io.tmpdir")), handler);
    }

    /** Starts the listener; null bind address selects 0.0.0.0. Supply an app-owned staging parent when available. */
    public static RemoteDebugServer start(String bindAddress, int port, String password, File stagingParent, Handler handler)
            throws IOException {
        if (!validatePassword(password)) throw new IllegalArgumentException("Use 16+ printable ASCII characters from at least two categories");
        InetAddress address = numericAddress(bindAddress);
        if (port < 0 || port > 65535) throw new IllegalArgumentException("Port outside 0–65535");
        if (handler == null) throw new NullPointerException("handler");
        File parent = stagingParent.getCanonicalFile();
        if (!parent.isDirectory()) throw new IOException("Remote debug staging parent must be an existing directory");
        ServerSocket listener = new ServerSocket();
        try {
            listener.setReuseAddress(true);
            listener.bind(new InetSocketAddress(address, port), WORKERS);
            RemoteDebugServer server = new RemoteDebugServer(listener, address.getHostAddress(), password, parent, handler);
            server.watchdog.scheduleAtFixedRate(server::expireConnections, 100, 100, TimeUnit.MILLISECONDS);
            threads("spd-debug-listener").newThread(server::acceptLoop).start();
            System.err.println(WARNING);
            return server;
        } catch (IOException | RuntimeException e) {
            closeQuietly(listener);
            throw e;
        }
    }

    public int port() { return listener.getLocalPort(); }
    public String bindAddress() { return bindAddress; }
    public boolean isRunning() { return !listener.isClosed(); }

    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        closeQuietly(listener);
        for (Connection connection : active) closeQuietly(connection.socket);
        watchdog.shutdownNow();
        workers.shutdownNow();
    }

    public static String generatePassword() {
        StringBuilder out = new StringBuilder(24);
        // Twenty independent base-56 symbols give about 116 bits; separators are fixed.
        for (int i = 0; i < 20; i++) {
            if (i > 0 && i % 4 == 0) out.append('-');
            out.append(PASSWORD_CHARS.charAt(RANDOM.nextInt(PASSWORD_CHARS.length())));
        }
        return out.toString();
    }

    public static boolean validatePassword(String password) {
        if (password == null || password.length() < 16) return false;
        int categories = 0;
        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            if (c < ' ' || c > '~') return false;
            if (c >= 'A' && c <= 'Z') categories |= 1;
            else if (c >= 'a' && c <= 'z') categories |= 2;
            else if (c >= '0' && c <= '9') categories |= 4;
            else categories |= 8;
        }
        return Integer.bitCount(categories) >= 2;
    }

    public static boolean validateBindAddress(String address) {
        try { numericAddress(address); return true; }
        catch (IllegalArgumentException e) { return false; }
    }

    private static InetAddress numericAddress(String address) {
        if (address == null) address = "0.0.0.0";
        try {
            if (address.indexOf(':') >= 0 && address.matches("[0-9a-fA-F:.]+")) return InetAddress.getByName(address);
            String[] octets = address.split("\\.", -1);
            if (octets.length == 4) {
                byte[] bytes = new byte[4];
                for (int i = 0; i < 4; i++) {
                    if (!octets[i].matches("0|[1-9][0-9]{0,2}")) throw new IllegalArgumentException("Expected a numeric bind address");
                    int value = Integer.parseInt(octets[i]);
                    if (value > 255) throw new IllegalArgumentException("Invalid IPv4 bind address");
                    bytes[i] = (byte) value;
                }
                return InetAddress.getByAddress(bytes);
            }
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException("Invalid numeric bind address", e);
        }
        throw new IllegalArgumentException("Expected a numeric bind address");
    }

    /** HTTP base URLs for the configured endpoint; wildcard binds list active LAN addresses. */
    public static List<String> addresses(String bindAddress, int port) {
        InetAddress bind = numericAddress(bindAddress);
        if (!bind.isAnyLocalAddress()) return Collections.singletonList(url(bind, port));
        Set<String> result = new TreeSet<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface network = interfaces.nextElement();
                if (!network.isUp() || network.isLoopback()) continue;
                Enumeration<InetAddress> addresses = network.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress address = addresses.nextElement();
                    if (address instanceof Inet4Address && !address.isAnyLocalAddress() && !address.isLoopbackAddress()) {
                        result.add(url(address, port));
                    }
                }
            }
        } catch (SocketException | SecurityException ignored) { }
        if (result.isEmpty()) result.add("http://127.0.0.1:" + port);
        return Collections.unmodifiableList(new ArrayList<>(result));
    }

    private static String url(InetAddress address, int port) {
        String host = address.getHostAddress();
        return "http://" + (address instanceof Inet4Address ? host : "[" + host + "]") + ":" + port;
    }

    private void acceptLoop() {
        try {
            while (!listener.isClosed()) {
                Connection connection = new Connection(listener.accept());
                active.add(connection);
                try {
                    workers.execute(() -> serve(connection));
                } catch (RejectedExecutionException e) {
                    active.remove(connection);
                    closeQuietly(connection.socket);
                }
            }
        } catch (IOException ignored) {
            close();
        }
    }

    private void expireConnections() {
        long now = now();
        for (Connection connection : active) connection.expire(now);
    }

    private static final class Connection {
        final Socket socket;
        private long deadline = now() + HEADER_TIMEOUT;
        Connection(Socket socket) { this.socket = socket; }
        synchronized void timeout(int millis) throws SocketException {
            socket.setSoTimeout(millis);
            deadline = millis == 0 ? Long.MAX_VALUE : now() + millis;
        }
        synchronized void expire(long now) {
            if (now >= deadline) closeQuietly(socket);
        }
    }

    private void serve(Connection connection) {
        Socket socket = connection.socket;
        Runnable afterSend = null;
        String nonce = null;
        try (Socket ignored = socket) {
            try {
                connection.timeout(HEADER_TIMEOUT);
                InputStream input = new BufferedInputStream(socket.getInputStream(), 8192);
                RequestHead head = readHead(input);
                String remote = socket.getInetAddress().getHostAddress();
                if ("GET".equals(head.method) && CHALLENGE.equals(head.target)) {
                    if (head.length != 0 || head.expectContinue) throw new HttpError(400, "Invalid challenge request");
                    String issued = auth.issue(remote);
                    send(connection, DebugResponse.json(200, "{\"ok\":true,\"protocol\":\"SPDDBG2\",\"nonce\":\""
                            + issued + "\",\"expires_ms\":" + NONCE_LIFETIME + "}"), null);
                    return;
                }
                nonce = auth.verify(remote, head, key);
                boolean upload = "POST".equals(head.method) && UPLOAD.equals(head.path);
                if (head.length > (upload ? MAX_BODY_BYTES : MAX_JSON_BYTES)) throw new HttpError(413, "Request body too large");
                connection.timeout(BODY_TIMEOUT);
                if (head.expectContinue) {
                    OutputStream out = socket.getOutputStream();
                    out.write("HTTP/1.1 100 Continue\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                    out.flush();
                }
                DebugResponse response = dispatch(connection, input, head, upload, remote);
                if (response == null) response = error(404, "Unknown debug endpoint");
                if (response.body.length > MAX_RESPONSE_BYTES) response = error(500, "Debug response exceeds size limit");
                send(connection, response, nonce);
                if (response.status >= 200 && response.status < 300) afterSend = response.afterSend;
            } catch (HttpError e) {
                send(connection, error(e.status, e.getMessage()), nonce);
            } catch (SocketTimeoutException e) {
                send(connection, error(408, "Request timed out"), nonce);
            }
        } catch (IOException ignored) {
            // Framing errors and peer disconnects must not log any request data.
        } finally {
            active.remove(connection);
        }
        if (afterSend != null) {
            try { afterSend.run(); }
            catch (Exception | LinkageError | AssertionError ignored) { /* The signed response has already been sent. */ }
        }
    }

    private DebugResponse dispatch(Connection connection, InputStream input, RequestHead head, boolean upload, String remote)
            throws HttpError, IOException {
        File directory = null;
        File file = null;
        try {
            MessageDigest digest = sha256();
            byte[] body = null;
            if (upload) {
                try {
                    directory = createPrivateDirectory(stagingParent);
                    file = new File(directory, "package.upload");
                    try (OutputStream output = new FileOutputStream(file)) {
                        copyBody(input, output, digest, head.length);
                    }
                } catch (SocketException | SocketTimeoutException e) {
                    throw e;
                } catch (IOException e) {
                    return exception("Unable to stage upload", e);
                }
            } else {
                body = new byte[(int) head.length];
                int offset = 0;
                while (offset < body.length) {
                    int count = input.read(body, offset, body.length - offset);
                    if (count < 0) throw new HttpError(400, "Incomplete request body");
                    offset += count;
                }
                digest.update(body);
            }
            if (!MessageDigest.isEqual(digest.digest(), decodeHex(head.bodyHash))) throw new HttpError(400, "Body digest mismatch");
            connection.timeout(0); // Application work is separate from the read and write deadlines.
            try {
                return handler.handle(new DebugRequest(head, file, body, remote));
            } catch (Exception | LinkageError | AssertionError e) {
                return exception("Debug request failed", e);
            }
        } finally {
            if (file != null) file.delete();
            if (directory != null) directory.delete();
        }
    }

    private static void copyBody(InputStream input, OutputStream output, MessageDigest digest, long remaining)
            throws IOException, HttpError {
        byte[] buffer = new byte[32 * 1024];
        while (remaining > 0) {
            int count = input.read(buffer, 0, (int) Math.min(buffer.length, remaining));
            if (count < 0) throw new HttpError(400, "Incomplete request body");
            output.write(buffer, 0, count);
            digest.update(buffer, 0, count);
            remaining -= count;
        }
    }

    private static File createPrivateDirectory(File parent) throws IOException {
        File dir = new File(parent, "spd-debug-" + randomHex(16));
        if (!dir.mkdir()) throw new IOException("Cannot create debug upload directory");
        try {
            if (System.getProperty("os.name", "").startsWith("Windows")) {
                // Isolate Desktop-only NIO attributes from the Android API 21 path.
                WindowsPrivateDirectory.restrict(dir);
            } else {
                dir.setReadable(false, false);
                dir.setReadable(true, true);
                dir.setWritable(false, false);
                dir.setWritable(true, true);
                dir.setExecutable(false, false);
                dir.setExecutable(true, true);
            }
        } catch (IOException | SecurityException | UnsupportedOperationException ignored) {
            // Some filesystems do not expose permission changes. The caller can supply app-private storage.
        }
        return dir;
    }

    private static final class WindowsPrivateDirectory {
        static void restrict(File directory) throws IOException {
            Path path = directory.toPath();
            AclFileAttributeView attributes = Files.getFileAttributeView(path, AclFileAttributeView.class);
            if (attributes == null) return;
            AclEntry owner = AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(attributes.getOwner())
                    .setPermissions(EnumSet.allOf(AclEntryPermission.class))
                    .setFlags(AclEntryFlag.FILE_INHERIT, AclEntryFlag.DIRECTORY_INHERIT).build();
            attributes.setAcl(Collections.singletonList(owner));
        }
    }

    private static RequestHead readHead(InputStream input) throws IOException, HttpError {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream(1024);
        int suffix = 0;
        while (buffer.size() < MAX_HEADER_BYTES) {
            int c = input.read();
            if (c == -1) throw new HttpError(400, "Incomplete request headers");
            if ((c < 32 && c != '\r' && c != '\n' && c != '\t') || c > 126) throw new HttpError(400, "Invalid request headers");
            buffer.write(c);
            suffix = (suffix << 8) | c;
            if (suffix == 0x0d0a0d0a) break;
        }
        if (suffix != 0x0d0a0d0a) throw new HttpError(431, "Request headers too large");
        String[] lines = new String(buffer.toByteArray(), StandardCharsets.US_ASCII).split("\r\n");
        if (lines.length == 0 || lines.length > MAX_HEADER_COUNT + 1) throw new HttpError(400, "Invalid request headers");
        String[] request = lines[0].split(" ", -1);
        if (request.length != 3 || !"HTTP/1.1".equals(request[2]) || !request[0].matches("[A-Z]{1,16}")
                || !request[1].matches("/[!-~]*") || request[1].indexOf('#') >= 0 || request[1].startsWith("//")) {
            throw new HttpError(400, "Expected an HTTP/1.1 origin request");
        }
        RequestHead head = new RequestHead(request[0], request[1]);
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon < 1 || !lines[i].substring(0, colon).matches("[!#$%&'*+.^_`|~0-9a-zA-Z-]+")) {
                throw new HttpError(400, "Invalid header name");
            }
            String value = lines[i].substring(colon + 1);
            if (value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0) throw new HttpError(400, "Invalid header value");
            if (head.headers.put(lines[i].substring(0, colon).toLowerCase(Locale.ROOT), value.trim()) != null) {
                throw new HttpError(400, "Duplicate request header");
            }
        }
        String host = head.headers.get("host");
        if (host == null || host.isEmpty() || head.headers.containsKey("transfer-encoding")) {
            throw new HttpError(400, "Expected Host and Content-Length framing");
        }
        String length = head.headers.get("content-length");
        if (length != null) {
            if (!length.matches("[0-9]{1,18}")) throw new HttpError(400, "Invalid Content-Length");
            head.length = Long.parseLong(length);
        }
        String expect = head.headers.get("expect");
        if (expect != null && !"100-continue".equalsIgnoreCase(expect)) throw new HttpError(417, "Unsupported expectation");
        head.expectContinue = expect != null;
        head.bodyHash = head.headers.get("x-spd-body-sha256");
        return head;
    }

    private static final class RequestHead {
        final String method, target, path, query;
        final Map<String, String> headers = new HashMap<>();
        String bodyHash;
        long length;
        boolean expectContinue;
        RequestHead(String method, String target) {
            this.method = method;
            this.target = target;
            int at = target.indexOf('?');
            this.path = at < 0 ? target : target.substring(0, at);
            this.query = at < 0 ? "" : target.substring(at + 1);
        }
    }

    private static final class HttpError extends Exception {
        final int status;
        HttpError(int status, String message) { super(message); this.status = status; }
    }

    private static final class Peer {
        long seen, nextChallenge, blockedUntil;
        int nonceCount, failures;
        Peer(long now) {
            seen = blockedUntil = now;
            nextChallenge = now - (CHALLENGE_BURST - 1L) * CHALLENGE_INTERVAL;
        }
    }

    private static final class Nonce {
        final Peer peer;
        final long expires;
        Nonce(Peer peer, long now) { this.peer = peer; expires = now + NONCE_LIFETIME; }
    }

    private static final class AuthState {
        private final Map<String, Peer> peers = new LinkedHashMap<>(16, 0.75f, true);
        private final Map<String, Nonce> nonces = new LinkedHashMap<>();

        synchronized String issue(String remote) throws HttpError {
            long now = now();
            Peer peer = peer(remote, now);
            long available = Math.max(peer.nextChallenge, now - (CHALLENGE_BURST - 1) * CHALLENGE_INTERVAL);
            if (available > now || nonces.size() >= MAX_NONCES || peer.nonceCount >= MAX_PEER_NONCES) throw limited();
            peer.nextChallenge = available + CHALLENGE_INTERVAL;
            String value;
            do { value = randomHex(32); } while (nonces.containsKey(value));
            nonces.put(value, new Nonce(peer, now));
            peer.nonceCount++;
            return value;
        }

        synchronized String verify(String remote, RequestHead head, byte[] key) throws HttpError {
            long now = now();
            Peer peer = peer(remote, now);
            String value = head.headers.get("x-spd-nonce");
            String supplied = head.headers.get("x-spd-mac");
            Nonce nonce = validHex(value) ? nonces.get(value) : null;
            if (nonce != null && nonce.peer == peer) {
                nonces.remove(value); // Consume on the first attempt, even if the MAC is wrong.
                peer.nonceCount--;
                if (validHex(supplied) && validHex(head.bodyHash)) {
                    byte[] expected = mac(key, value + head.method + head.target + head.bodyHash);
                    if (MessageDigest.isEqual(expected, decodeHex(supplied))) {
                        peer.failures = 0;
                        return value;
                    }
                }
            }
            peer.failures = Math.min(peer.failures + 1, 4 + BACKOFF_SECONDS.length);
            if (peer.failures >= 5) peer.blockedUntil = now + 1000L * BACKOFF_SECONDS[peer.failures - 5];
            throw new HttpError(401, "Authentication failed");
        }

        private Peer peer(String remote, long now) throws HttpError {
            Iterator<Nonce> challenges = nonces.values().iterator();
            while (challenges.hasNext()) {
                Nonce nonce = challenges.next();
                if (now < nonce.expires) break;
                nonce.peer.nonceCount--;
                challenges.remove();
            }
            Iterator<Peer> tracked = peers.values().iterator();
            while (tracked.hasNext()) {
                if (now - tracked.next().seen < PEER_LIFETIME) break;
                tracked.remove();
            }
            Peer peer = peers.get(remote);
            if (peer == null) {
                if (peers.size() >= MAX_PEERS) throw limited();
                peer = new Peer(now);
                peers.put(remote, peer);
            }
            peer.seen = now;
            if (now < peer.blockedUntil) throw limited();
            return peer;
        }

        private static HttpError limited() { return new HttpError(429, "Debug rate limit exceeded; try again later"); }
    }

    private void send(Connection connection, DebugResponse response, String nonce) throws IOException {
        connection.timeout(WRITE_TIMEOUT);
        String signature = nonce == null ? "" : "X-SPD-Response-MAC: " + hex(mac(key,
                "response:" + nonce + response.status + hex(sha256().digest(response.body)))) + "\r\n";
        String headers = "HTTP/1.1 " + response.status + " " + reason(response.status) + "\r\n"
                + "Content-Type: " + response.contentType + "\r\n"
                + "Content-Length: " + response.body.length + "\r\n"
                + "Cache-Control: no-store\r\nConnection: close\r\n" + signature + "\r\n";
        OutputStream out = connection.socket.getOutputStream();
        out.write(headers.getBytes(StandardCharsets.US_ASCII));
        out.write(response.body);
        out.flush();
    }

    private static String reason(int status) {
        switch (status) {
            case 200: return "OK";
            case 400: return "Bad Request";
            case 401: return "Unauthorized";
            case 404: return "Not Found";
            case 408: return "Request Timeout";
            case 413: return "Content Too Large";
            case 417: return "Expectation Failed";
            case 429: return "Too Many Requests";
            case 431: return "Request Header Fields Too Large";
            case 500: return "Internal Server Error";
            default: return "Debug Response";
        }
    }

    private static DebugResponse error(int status, String message) {
        return DebugResponse.json(status, "{\"ok\":false,\"error\":" + JSONObject.quote(message) + "}");
    }

    private static DebugResponse exception(String message, Throwable exception) {
        StringWriter stacktrace = new StringWriter();
        exception.printStackTrace(new PrintWriter(stacktrace));
        return DebugResponse.json(500, "{\"ok\":false,\"error\":" + JSONObject.quote(message)
                + ",\"stacktrace\":" + JSONObject.quote(stacktrace.toString()) + "}");
    }

    private static long now() { return TimeUnit.NANOSECONDS.toMillis(System.nanoTime()); }
    private static ThreadFactory threads(String name) {
        return task -> {
            Thread thread = new Thread(task, name);
            thread.setDaemon(true);
            return thread;
        };
    }
    private static void closeQuietly(Closeable resource) {
        try { resource.close(); }
        catch (IOException ignored) { }
    }
    private static byte[] mac(byte[] key, String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(value.getBytes(StandardCharsets.US_ASCII));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }
    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (GeneralSecurityException e) { throw new IllegalStateException("SHA-256 unavailable", e); }
    }
    private static boolean validHex(String text) {
        if (text == null || text.length() != 64) return false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!(c >= '0' && c <= '9') && !(c >= 'a' && c <= 'f')) return false;
        }
        return true;
    }
    private static byte[] decodeHex(String text) {
        byte[] bytes = new byte[text.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) ((Character.digit(text.charAt(i * 2), 16) << 4) | Character.digit(text.charAt(i * 2 + 1), 16));
        }
        return bytes;
    }
    private static String randomHex(int length) {
        byte[] random = new byte[length];
        RANDOM.nextBytes(random);
        return hex(random);
    }
    private static String hex(byte[] data) {
        char[] chars = new char[data.length * 2];
        for (int i = 0; i < data.length; i++) {
            chars[i * 2] = HEX[(data[i] >>> 4) & 15];
            chars[i * 2 + 1] = HEX[data[i] & 15];
        }
        return new String(chars);
    }
}
