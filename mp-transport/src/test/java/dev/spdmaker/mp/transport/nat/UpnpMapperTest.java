package dev.spdmaker.mp.transport.nat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

public class UpnpMapperTest {
    private static final String DEVICE = "urn:schemas-upnp-org:device:";
    private static final String WAN_IP = "urn:schemas-upnp-org:service:WANIPConnection:1";

    @Test public void onlyAcceptsLiteralHttpUrlsPinnedToGateway() throws Exception {
        Inet4Address gateway = (Inet4Address) InetAddress.getByName("192.168.1.1");
        assertEquals(URI.create("http://192.168.1.1:49153/desc.xml"), UpnpMapper.target("http://192.168.1.1:49153/desc.xml", gateway));
        assertNull(UpnpMapper.target("http://192.168.1.2/", gateway));
        assertNull(UpnpMapper.target("http://router.test/", gateway));
        assertNull(UpnpMapper.target("http://attacker@192.168.1.1/", gateway));
        assertNull(UpnpMapper.target("https://192.168.1.1/", gateway));
        assertNull(UpnpMapper.target("http://192.168.1.1:0/", gateway));
        assertNull(UpnpMapper.target("http://192.168.1.1//outside", gateway));
    }

    @Test public void closeRacingAdditionDeletesTheLateMapping() throws Exception {
        Inet4Address ip = loopback();
        HttpServer router = HttpServer.create(new InetSocketAddress(ip, 0), 4);
        CountDownLatch adding = new CountDownLatch(1);
        CountDownLatch permitAdd = new CountDownLatch(1);
        CompletableFuture<String> deletion = new CompletableFuture<>();
        AtomicReference<String> addArgs = new AtomicReference<>();
        AtomicReference<InetSocketAddress> candidate = new AtomicReference<>();
        router.createContext("/igd.xml", exchange -> send(exchange, description("/wan")));
        router.createContext("/wan", exchange -> {
            String action = exchange.getRequestHeaders().getFirst("SOAPAction");
            String body = read(exchange.getRequestBody());
            if (action.endsWith("#GetExternalIPAddress\"")) {
                send(exchange, soap("GetExternalIPAddress", "<NewExternalIPAddress>8.8.8.8</NewExternalIPAddress>"));
            } else if (action.endsWith("#AddPortMapping\"")) {
                addArgs.set(body);
                adding.countDown();
                try {
                    if (!permitAdd.await(2, TimeUnit.SECONDS)) throw new IOException("Test did not release addition");
                } catch (InterruptedException stop) {
                    Thread.currentThread().interrupt();
                    throw new IOException(stop);
                }
                send(exchange, soap("AddPortMapping", ""));
            } else if (action.endsWith("#DeletePortMapping\"")) {
                send(exchange, soap("DeletePortMapping", ""));
                deletion.complete(body);
            } else {
                exchange.sendResponseHeaders(500, -1);
                exchange.close();
            }
        });
        router.start();
        try (UpnpMapper mapper = new UpnpMapper(new InetSocketAddress(ip, 12345), new AddressGuard(), candidate::set,
                (bind, deadline) -> gateway(router, ip, "/igd.xml"))) {
            mapper.start();
            assertTrue(adding.await(2, TimeUnit.SECONDS));
            mapper.close();
            permitAdd.countDown();
            String delete = deletion.get(2, TimeUnit.SECONDS);
            assertTrue(addArgs.get().contains("<NewInternalClient>127.0.0.1</NewInternalClient>"));
            assertTrue(addArgs.get().contains("<NewInternalPort>12345</NewInternalPort>"));
            assertTrue(delete.contains("<NewExternalPort>12345</NewExternalPort>"));
            assertTrue(delete.contains("<NewProtocol>UDP</NewProtocol>"));
            assertNull(candidate.get());
        } finally {
            permitAdd.countDown();
            router.stop(0);
        }
    }

    @Test public void refusesRedirectsDtdAndControlUrlsOnAnotherPort() throws Exception {
        Inet4Address ip = loopback();
        HttpServer router = HttpServer.create(new InetSocketAddress(ip, 0), 4);
        CompletableFuture<Void> escaped = new CompletableFuture<>();
        router.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().set("Location", "/trap");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        router.createContext("/dtd", exchange -> send(exchange,
                "<!DOCTYPE root SYSTEM \"http://127.0.0.1:" + router.getAddress().getPort() + "/trap\">"
                        + description("/trap")));
        router.createContext("/another-port", exchange -> send(exchange, description("http://127.0.0.1:1/trap")));
        router.createContext("/trap", exchange -> {
            escaped.complete(null);
            send(exchange, "unexpected request");
        });
        router.start();
        try {
            for (String path : new String[] {"/redirect", "/dtd", "/another-port"}) {
                CompletableFuture<InetSocketAddress> result = new CompletableFuture<>();
                try (UpnpMapper mapper = new UpnpMapper(new InetSocketAddress(ip, 12345), new AddressGuard(), result::complete,
                        (bind, deadline) -> gateway(router, ip, path))) {
                    mapper.start();
                    assertNull(result.get(3, TimeUnit.SECONDS));
                    assertFalse(escaped.isDone());
                }
            }
        } finally {
            router.stop(0);
        }
    }

    private static Inet4Address loopback() throws IOException {
        return (Inet4Address) InetAddress.getByName("127.0.0.1");
    }

    private static UpnpMapper.Gateway gateway(HttpServer server, Inet4Address address, String path) {
        return new UpnpMapper.Gateway(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path), address, address);
    }

    private static String description(String control) {
        return "<root xmlns=\"urn:schemas-upnp-org:device-1-0\"><device><deviceType>" + DEVICE
                + "InternetGatewayDevice:1</deviceType><deviceList><device><deviceType>" + DEVICE
                + "WANDevice:1</deviceType><deviceList><device><deviceType>" + DEVICE
                + "WANConnectionDevice:1</deviceType><serviceList><service><serviceType>" + WAN_IP
                + "</serviceType><controlURL>" + control + "</controlURL></service></serviceList>"
                + "</device></deviceList></device></deviceList></device></root>";
    }

    private static String soap(String action, String args) {
        return "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"><s:Body><u:" + action
                + "Response xmlns:u=\"" + WAN_IP + "\">" + args + "</u:" + action + "Response></s:Body></s:Envelope>";
    }

    private static void send(HttpExchange exchange, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(200, bytes.length);
        try {
            exchange.getResponseBody().write(bytes);
        } finally {
            exchange.close();
        }
    }

    private static String read(InputStream input) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[512];
        for (int count; (count = input.read(buffer)) != -1; ) out.write(buffer, 0, count);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}
