package dev.spdmaker.api.debug;

import static org.junit.Assert.*;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class RemoteDebugServerTest {
    private static final String PASSWORD = " test Password-123 ";
    private static final byte[] EMPTY = new byte[0];
    private static final String PUSH = "/api/v1/mods/push?name=sample.zip";
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void validatesPasswordsAndNumericBindings() {
        assertTrue(RemoteDebugServer.validatePassword(PASSWORD));
        assertTrue(RemoteDebugServer.validatePassword("12abcdef".repeat(8)));
        String generated = RemoteDebugServer.generatePassword();
        assertTrue(generated.matches("[A-HJ-NP-Za-kmnp-z2-9]{4}(-[A-HJ-NP-Za-kmnp-z2-9]{4}){4}"));
        assertTrue(RemoteDebugServer.validatePassword(generated));
        assertFalse(RemoteDebugServer.validatePassword("TooShort1!"));
        assertFalse(RemoteDebugServer.validatePassword("1234567890123456"));
        assertFalse(RemoteDebugServer.validatePassword(PASSWORD + "\n"));
        assertFalse(RemoteDebugServer.validatePassword(PASSWORD + "\u00e9"));
        assertTrue(RemoteDebugServer.validateBindAddress(null));
        assertTrue(RemoteDebugServer.validateBindAddress("127.0.0.1"));
        assertTrue(RemoteDebugServer.validateBindAddress("::1"));
        assertFalse(RemoteDebugServer.validateBindAddress("localhost"));
        assertFalse(RemoteDebugServer.validateBindAddress("127.1"));
        assertFalse(RemoteDebugServer.validateBindAddress("127.0.0.256"));
        assertEquals("http://127.0.0.1:8765", RemoteDebugServer.addresses("127.0.0.1", 8765).get(0));
        assertFalse(RemoteDebugServer.addresses(null, 8765).isEmpty());
    }

    @Test public void signsResponsesAndBindsQueryAndOneUseNonce() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        try (RemoteDebugServer server = start(req -> {
            calls.incrementAndGet();
            return RemoteDebugServer.DebugResponse.text(200, req.method() + " " + req.path() + " " + req.query());
        })) {
            String target = "/api/v1/logs?since=1";
            String nonce = challenge(server);
            String head = signedHead("GET", target, nonce, EMPTY, EMPTY.length, false);
            Reply ok = exchange(server, head, EMPTY);
            assertSigned(200, nonce, ok);
            assertEquals("GET /api/v1/logs since=1", ok.text());
            assertUnsigned(401, exchange(server, head, EMPTY));

            String tamperedNonce = challenge(server);
            String original = signedHead("GET", target, tamperedNonce, EMPTY, EMPTY.length, false);
            assertUnsigned(401, exchange(server, original.replace("since=1", "since=2"), EMPTY));
            assertUnsigned(401, exchange(server, original, EMPTY));
            assertEquals(1, calls.get());
        }
    }

    @Test public void authenticatesHeadersBeforeStagingAndCleansUpUploads() throws Exception {
        File stagingParent = temp.newFolder();
        AtomicReference<File> received = new AtomicReference<>();
        byte[] upload = "sample bytes".getBytes(StandardCharsets.US_ASCII);
        try (RemoteDebugServer server = RemoteDebugServer.start("127.0.0.1", 0, PASSWORD, stagingParent, req -> {
            File staged = req.bodyFile();
            assertNotNull(staged);
            assertEquals(stagingParent.getCanonicalFile(), staged.getParentFile().getParentFile());
            assertArrayEquals(upload, Files.readAllBytes(staged.toPath()));
            if (Files.getFileAttributeView(staged.getParentFile().toPath(), PosixFileAttributeView.class) != null) {
                assertEquals(PosixFilePermissions.fromString("rwx------"), Files.getPosixFilePermissions(staged.getParentFile().toPath()));
            }
            received.set(staged);
            return RemoteDebugServer.DebugResponse.json(201, "{\"ok\":true}");
        })) {
            String invalid = challenge(server);
            String head = signedHead("POST", PUSH, invalid, upload, upload.length, true);
            assertUnsigned(401, exchange(server, head.replaceFirst("X-SPD-MAC: .+", "X-SPD-MAC: invalid"), EMPTY));
            assertEquals(0, stagingParent.list().length);

            String oversized = challenge(server);
            assertSigned(413, oversized, exchange(server, signedHead("POST", PUSH, oversized, EMPTY,
                    RemoteDebugServer.MAX_BODY_BYTES + 1, true), EMPTY));
            assertEquals(0, stagingParent.list().length);

            String mismatch = challenge(server);
            byte[] altered = upload.clone();
            altered[0] ^= 1;
            assertSigned(400, mismatch, exchange(server, signedHead("POST", PUSH, mismatch, upload, upload.length, false), altered));
            assertNull(received.get());
            assertEquals(0, stagingParent.list().length);

            String valid = challenge(server);
            try (Socket socket = socket(server)) {
                write(socket, signedHead("POST", PUSH, valid, upload, upload.length, true), EMPTY);
                InputStream in = new BufferedInputStream(socket.getInputStream());
                assertEquals(100, reply(in).status);
                socket.getOutputStream().write(upload);
                assertSigned(201, valid, reply(in));
            }
            assertNotNull(received.get());
            assertFalse(received.get().exists());
            assertEquals(0, stagingParent.list().length);
        }
    }

    @Test public void rejectsAmbiguousHttpFraming() throws Exception {
        try (RemoteDebugServer server = start(req -> { throw new AssertionError("Must not reach handler"); })) {
            String start = "POST /api/v1/mods/reload HTTP/1.1\r\nHost: localhost\r\nContent-Length: 0\r\n";
            assertUnsigned(400, exchange(server, start + "Content-Length: 0\r\n\r\n", EMPTY));
            assertUnsigned(400, exchange(server, start + "Transfer-Encoding: chunked\r\n\r\n", EMPTY));
        }
    }

    @Test public void boundsRepeatedAuthenticationFailures() throws Exception {
        try (RemoteDebugServer server = start(req -> { throw new AssertionError("Must not reach handler"); })) {
            for (int i = 0; i < 5; i++) {
                String nonce = challenge(server);
                String head = signedHead("GET", "/api/v1/status", nonce, EMPTY, 0, false);
                assertUnsigned(401, exchange(server, head.replaceFirst("X-SPD-MAC: .+", "X-SPD-MAC: invalid"), EMPTY));
            }
            assertUnsigned(429, exchange(server, challengeHead(), EMPTY));
        }
    }

    @Test public void returnsSignedExceptionAndRunsOnlySuccessfulCompletion() throws Exception {
        AtomicInteger denied = new AtomicInteger();
        CountDownLatch successful = new CountDownLatch(1);
        try (RemoteDebugServer server = start(req -> {
            if (req.path().endsWith("status")) throw new IOException("outer", new IllegalArgumentException("inner"));
            if (req.query().equals("deny=1")) {
                return RemoteDebugServer.DebugResponse.json(409, "{\"ok\":false}").afterSend(denied::incrementAndGet);
            }
            return RemoteDebugServer.DebugResponse.json(200, "{\"ok\":true}").afterSend(successful::countDown);
        })) {
            String failed = challenge(server);
            Reply response = exchange(server, signedHead("GET", "/api/v1/status", failed, EMPTY, 0, false), EMPTY);
            assertSigned(500, failed, response);
            String trace = new JSONObject(response.text()).getString("stacktrace");
            assertTrue(trace.contains("java.io.IOException: outer"));
            assertTrue(trace.contains("Caused by: java.lang.IllegalArgumentException: inner"));

            String rejected = challenge(server);
            assertSigned(409, rejected, exchange(server, signedHead("POST", "/api/v1/restart?deny=1", rejected, EMPTY, 0, false), EMPTY));
            String accepted = challenge(server);
            assertSigned(200, accepted, exchange(server, signedHead("POST", "/api/v1/restart", accepted, EMPTY, 0, false), EMPTY));
            assertTrue(successful.await(2, TimeUnit.SECONDS));
            assertEquals(0, denied.get());
        }
    }

    private RemoteDebugServer start(RemoteDebugServer.Handler handler) throws IOException {
        return RemoteDebugServer.start("127.0.0.1", 0, PASSWORD, temp.newFolder(), handler);
    }

    private static String challenge(RemoteDebugServer server) throws Exception {
        Reply reply = exchange(server, challengeHead(), EMPTY);
        assertUnsigned(200, reply);
        JSONObject challenge = new JSONObject(reply.text());
        assertEquals("SPDDBG2", challenge.getString("protocol"));
        assertTrue(challenge.getLong("expires_ms") <= 60_000);
        return challenge.getString("nonce");
    }

    private static String challengeHead() {
        return "GET /api/v1/challenge HTTP/1.1\r\nHost: localhost\r\n\r\n";
    }

    private static String signedHead(String method, String target, String nonce, byte[] claimed, long length, boolean expect)
            throws Exception {
        String hash = digest(claimed);
        return method + " " + target + " HTTP/1.1\r\nHost: localhost\r\nContent-Length: " + length
                + "\r\nX-SPD-Nonce: " + nonce + "\r\nX-SPD-Body-SHA256: " + hash
                + "\r\nX-SPD-MAC: " + hmac(nonce + method + target + hash) + "\r\n"
                + (expect ? "Expect: 100-continue\r\n" : "") + "\r\n";
    }

    private static void assertUnsigned(int status, Reply response) {
        assertEquals(response.text(), status, response.status);
        assertNull(response.headers.get("X-SPD-Response-MAC"));
    }

    private static void assertSigned(int status, String nonce, Reply response) throws Exception {
        assertEquals(response.text(), status, response.status);
        assertEquals(hmac("response:" + nonce + status + digest(response.body)), response.headers.get("X-SPD-Response-MAC"));
    }

    private static Socket socket(RemoteDebugServer server) throws IOException {
        Socket socket = new Socket("127.0.0.1", server.port());
        socket.setSoTimeout(5000);
        return socket;
    }

    private static Reply exchange(RemoteDebugServer server, String head, byte[] body) throws IOException {
        try (Socket socket = socket(server)) {
            write(socket, head, body);
            InputStream in = new BufferedInputStream(socket.getInputStream());
            Reply response = reply(in);
            assertEquals(-1, in.read());
            return response;
        }
    }

    private static void write(Socket socket, String head, byte[] body) throws IOException {
        OutputStream out = socket.getOutputStream();
        out.write(head.getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }

    private static Reply reply(InputStream in) throws IOException {
        Reply response = new Reply();
        String status = line(in);
        assertTrue(status.startsWith("HTTP/1.1 "));
        response.status = Integer.parseInt(status.split(" ", 3)[1]);
        String line;
        while (!(line = line(in)).isEmpty()) {
            int split = line.indexOf(':');
            response.headers.put(line.substring(0, split), line.substring(split + 1).trim());
        }
        int length = Integer.parseInt(response.headers.getOrDefault("Content-Length", "0"));
        response.body = in.readNBytes(length);
        assertEquals(length, response.body.length);
        return response;
    }

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != '\n') {
            if (c < 0) throw new EOFException();
            if (c != '\r') out.write(c);
        }
        return out.toString(StandardCharsets.US_ASCII);
    }

    private static String digest(byte[] data) throws Exception {
        return hex(MessageDigest.getInstance("SHA-256").digest(data));
    }

    private static String hmac(String message) throws Exception {
        byte[] key = MessageDigest.getInstance("SHA-256").digest(("SPDDBG2:" + PASSWORD).getBytes(StandardCharsets.US_ASCII));
        Mac hmac = Mac.getInstance("HmacSHA256");
        hmac.init(new SecretKeySpec(key, "HmacSHA256"));
        return hex(hmac.doFinal(message.getBytes(StandardCharsets.US_ASCII)));
    }

    private static String hex(byte[] bytes) {
        StringBuilder hex = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) hex.append(String.format("%02x", b & 255));
        return hex.toString();
    }

    private static final class Reply {
        int status;
        Map<String, String> headers = new HashMap<>();
        byte[] body;
        String text() { return new String(body, StandardCharsets.UTF_8); }
    }
}
