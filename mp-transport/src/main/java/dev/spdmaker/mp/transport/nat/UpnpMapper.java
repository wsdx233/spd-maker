package dev.spdmaker.mp.transport.nat;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.Proxy;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Best-effort local IGD mapping. All network work, including cleanup, runs off the game thread. */
final class UpnpMapper implements AutoCloseable {
    private static final String IGD = "urn:schemas-upnp-org:device:InternetGatewayDevice:";
    private static final String SERVICE = "urn:schemas-upnp-org:service:";
    private static final String SOAP = "http://schemas.xmlsoap.org/soap/envelope/";
    private static final int MAX_BODY = 32 * 1024;
    private static final int MAX_HEADERS = 8 * 1024;

    private final InetSocketAddress bind;
    private final AddressGuard guard;
    private final Consumer<InetSocketAddress> listener;
    private final Discovery discovery;
    private final CountDownLatch stopped = new CountDownLatch(1);
    private boolean started;

    UpnpMapper(InetSocketAddress bind, AddressGuard guard, Consumer<InetSocketAddress> listener) {
        this(bind, guard, listener, UpnpMapper::discover);
    }

    UpnpMapper(InetSocketAddress bind, AddressGuard guard, Consumer<InetSocketAddress> listener, Discovery discovery) {
        this.bind = bind;
        this.guard = guard;
        this.listener = listener;
        this.discovery = discovery;
    }

    synchronized void start() {
        if (started || closed()) return;
        started = true;
        Thread worker = new Thread(this::map, "spd-upnp-mapper");
        worker.setDaemon(true);
        worker.start();
    }

    @Override public void close() {
        // Do not interrupt an in-flight AddPortMapping. The worker must observe its result before deleting.
        stopped.countDown();
    }

    private boolean closed() {
        return stopped.getCount() == 0;
    }

    private void map() {
        Control control = null;
        boolean attempted = false;
        boolean added = false;
        boolean published = false;
        String description = "SPD-" + UUID.randomUUID().toString().substring(0, 13);
        String key = tag("NewRemoteHost", "") + tag("NewExternalPort", bind.getPort()) + tag("NewProtocol", "UDP");
        Inet4Address local = null;
        try {
            if (closed()) return;
            long deadline = deadline(3200);
            Gateway gateway = discovery.find(bind.getAddress(), deadline);
            if (gateway == null || closed()) return;
            local = gateway.local;
            control = gateway.control(deadline);
            if (control == null || closed()) return;
            Element external = control.reply("GetExternalIPAddress", "", deadline);
            Inet4Address ip = literal(text(external, "NewExternalIPAddress"));
            if (ip == null) return;
            InetSocketAddress mapped = new InetSocketAddress(ip, bind.getPort());
            if (!guard.allows(mapped, false) || closed()) return;
            String args = key + tag("NewInternalPort", bind.getPort()) + tag("NewInternalClient", local.getHostAddress())
                    + tag("NewEnabled", 1) + tag("NewPortMappingDescription", description) + tag("NewLeaseDuration", 0);
            attempted = true;
            added = control.reply("AddPortMapping", args, deadline) != null;
            if (!added) return;
            published = true;
            if (!closed()) listener.accept(mapped);
            stopped.await();
        } catch (IOException | SecurityException ignored) {
            // Lack of UPnP must not prevent local play or STUN traversal.
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            try {
                if (!published) listener.accept(null);
            } finally {
                if (attempted) removeMapping(control, local, description, key, added);
            }
        }
    }

    private void removeMapping(Control control, Inet4Address local, String description, String key, boolean added) {
        try {
            // A late response or a recycled port can race another mapper. Check ownership when the router can tell us.
            Element entry = control.reply("GetSpecificPortMappingEntry", key, deadline(1000));
            if (entry != null) {
                added = description.equals(text(entry, "NewPortMappingDescription"))
                        && local.equals(literal(text(entry, "NewInternalClient")))
                        && Integer.toString(bind.getPort()).equals(text(entry, "NewInternalPort"));
            }
        } catch (IOException | SecurityException ignored) {
            // A confirmed Add is sufficient on routers without GetSpecificPortMappingEntry.
        }
        if (added) {
            try {
                control.action("DeletePortMapping", key, deadline(2000));
            } catch (IOException | SecurityException ignored) {
                // Deletion is best-effort if the network or router has disappeared.
            }
        }
    }

    private static Gateway discover(InetAddress bound, long deadline) throws IOException {
        if (!bound.isAnyLocalAddress() && !bound.isSiteLocalAddress()) return null; // includes explicit loopback
        InetSocketAddress multicast = new InetSocketAddress(InetAddress.getByAddress(new byte[] {(byte) 239, (byte) 255,
                (byte) 255, (byte) 250}), 1900);
        InetAddress local = bound;
        if (local.isAnyLocalAddress()) {
            // Select the routed interface without sending any packets or consulting external DNS.
            try (DatagramSocket routing = new DatagramSocket()) {
                routing.connect(multicast);
                local = routing.getLocalAddress();
            }
        }
        if (!(local instanceof Inet4Address) || !local.isSiteLocalAddress()) return null;
        NetworkInterface iface = NetworkInterface.getByInetAddress(local);
        if (iface == null || !iface.isUp() || !iface.supportsMulticast()) return null;
        InterfaceAddress subnet = null;
        for (InterfaceAddress address : iface.getInterfaceAddresses()) {
            if (local.equals(address.getAddress())) subnet = address;
        }
        if (subnet == null) return null;
        long discoveryEnd = Math.min(deadline, deadline(1100));
        try (MulticastSocket socket = new MulticastSocket(new InetSocketAddress(local, 0))) {
            socket.setNetworkInterface(iface);
            socket.setTimeToLive(1);
            for (int version = 1; version <= 2; version++) {
                byte[] request = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\n"
                        + "MX: 1\r\nST: " + IGD + version + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
                socket.send(new DatagramPacket(request, request.length, multicast));
            }
            byte[] data = new byte[2048];
            DatagramPacket response = new DatagramPacket(data, data.length);
            while (true) {
                socket.setSoTimeout(remaining(discoveryEnd));
                response.setLength(data.length);
                socket.receive(response);
                InetAddress source = response.getAddress();
                if (response.getLength() == data.length || !(source instanceof Inet4Address)
                        || !sameSubnet(subnet, source)) continue;
                String url = location(new String(data, 0, response.getLength(), StandardCharsets.US_ASCII));
                URI uri = url == null ? null : target(url, (Inet4Address) source);
                if (uri != null) return new Gateway(uri, (Inet4Address) source, (Inet4Address) local);
            }
        } catch (SocketTimeoutException ignored) {
            return null;
        }
    }

    static boolean sameSubnet(InterfaceAddress local, InetAddress peer) {
        int bits = local.getNetworkPrefixLength();
        if (!peer.isSiteLocalAddress() || bits <= 0 || bits > 32 || local.getAddress().equals(peer)
                || peer.equals(local.getBroadcast())) return false;
        byte[] a = local.getAddress().getAddress();
        byte[] b = peer.getAddress();
        if (a.length != 4 || b.length != 4) return false;
        int source = ByteBuffer.wrap(b).getInt();
        int mask = -1 << (32 - bits);
        return (ByteBuffer.wrap(a).getInt() & mask) == (source & mask) && (bits >= 31 || (source & ~mask) != 0);
    }

    private static String location(String message) {
        String[] lines = message.split("\r\n");
        if (!isOk(lines[0])) return null;
        String location = null;
        boolean igd = false;
        for (int i = 1; i < lines.length && !lines[i].isEmpty(); i++) {
            int colon = lines[i].indexOf(':');
            if (colon <= 0) return null;
            String name = lines[i].substring(0, colon);
            String value = lines[i].substring(colon + 1).trim();
            if (name.equalsIgnoreCase("location")) {
                if (location != null) return null;
                location = value;
            } else if (name.equalsIgnoreCase("st")) {
                igd = value.equals(IGD + "1") || value.equals(IGD + "2");
            }
        }
        return igd ? location : null;
    }

    // The URL never contributes a new destination hostname/IP. Reject alternate address syntax and userinfo.
    static URI target(String value, Inet4Address gateway) {
        if (value.length() > 1024) return null;
        try {
            URI url = URI.create(URI.create(value).toASCIIString());
            if (!"http".equalsIgnoreCase(url.getScheme()) || !gateway.equals(literal(url.getHost()))
                    || url.getPort() == 0 || url.getPort() > 65535 || url.getRawUserInfo() != null
                    || url.getRawFragment() != null || url.getRawPath().startsWith("//")
                    || url.toASCIIString().length() > 1024) return null;
            return url;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static Inet4Address literal(String value) {
        if (value == null || value.length() > 15) return null;
        String[] labels = value.split("\\.", -1);
        if (labels.length != 4) return null;
        byte[] raw = new byte[4];
        for (int i = 0; i < 4; i++) {
            String label = labels[i];
            if (label.isEmpty() || label.length() > 3 || (label.length() > 1 && label.charAt(0) == '0')) return null;
            int component = 0;
            for (int j = 0; j < label.length(); j++) {
                char digit = label.charAt(j);
                if (digit < '0' || digit > '9') return null;
                component = component * 10 + digit - '0';
            }
            if (component > 255) return null;
            raw[i] = (byte) component;
        }
        try {
            return (Inet4Address) InetAddress.getByAddress(raw);
        } catch (IOException impossible) {
            throw new AssertionError(impossible);
        }
    }

    interface Discovery {
        Gateway find(InetAddress bind, long deadline) throws IOException;
    }

    static final class Gateway {
        final URI location;
        final Inet4Address source, local;

        Gateway(URI location, Inet4Address source, Inet4Address local) {
            this.location = location;
            this.source = source;
            this.local = local;
        }

        Control control(long deadline) throws IOException {
            byte[] description = exchange(this, location, null, null, deadline);
            if (description == null) return null;
            Element root = xml(description);
            if (!"root".equals(root.getLocalName())) return null;
            Element igd = child(root, "device");
            String device = text(igd, "deviceType");
            if (!(IGD + "1").equals(device) && !(IGD + "2").equals(device)) return null;
            String baseValue = text(root, "URLBase");
            URI base = baseValue == null || baseValue.isEmpty() ? location : target(baseValue, source);
            if (base == null || port(base) != port(location)) return null;
            Element children = child(igd, "deviceList");
            for (Node wan = children == null ? null : children.getFirstChild(); wan != null; wan = wan.getNextSibling()) {
                if (!device(wan, "WANDevice")) continue;
                Element wanChildren = child((Element) wan, "deviceList");
                for (Node connection = wanChildren == null ? null : wanChildren.getFirstChild(); connection != null;
                     connection = connection.getNextSibling()) {
                    if (!device(connection, "WANConnectionDevice")) continue;
                    Element services = child((Element) connection, "serviceList");
                    for (Node node = services == null ? null : services.getFirstChild(); node != null;
                         node = node.getNextSibling()) {
                        if (!(node instanceof Element) || !"service".equals(node.getLocalName())) continue;
                        String type = text((Element) node, "serviceType");
                        if (!(SERVICE + "WANIPConnection:1").equals(type) && !(SERVICE + "WANIPConnection:2").equals(type)
                                && !(SERVICE + "WANPPPConnection:1").equals(type)) continue;
                        String value = text((Element) node, "controlURL");
                        if (value == null || value.isEmpty()) continue;
                        try {
                            URI control = target(base.resolve(value).toASCIIString(), source);
                            if (control != null && port(control) == port(location)) return new Control(this, control, type);
                        } catch (IllegalArgumentException ignored) {
                            // Other services can still have usable control URLs.
                        }
                    }
                }
            }
            return null;
        }
    }

    private static boolean device(Node node, String type) {
        if (!(node instanceof Element) || !"device".equals(node.getLocalName())) return false;
        String value = text((Element) node, "deviceType");
        String prefix = "urn:schemas-upnp-org:device:" + type;
        return (prefix + ":1").equals(value) || (prefix + ":2").equals(value);
    }

    private static final class Control {
        final Gateway gateway;
        final URI url;
        final String service;

        Control(Gateway gateway, URI url, String service) {
            this.gateway = gateway;
            this.url = url;
            this.service = service;
        }

        byte[] action(String name, String args, long deadline) throws IOException {
            String body = "<?xml version=\"1.0\" encoding=\"utf-8\"?><s:Envelope xmlns:s=\"" + SOAP
                    + "\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:" + name
                    + " xmlns:u=\"" + service + "\">" + args + "</u:" + name + "></s:Body></s:Envelope>";
            return exchange(gateway, url, service + '#' + name, body.getBytes(StandardCharsets.UTF_8), deadline);
        }

        Element reply(String name, String args, long deadline) throws IOException {
            return parseReply(name, action(name, args, deadline));
        }

        Element parseReply(String name, byte[] response) throws IOException {
            if (response == null) return null;
            Element envelope = xml(response);
            if (!"Envelope".equals(envelope.getLocalName()) || !SOAP.equals(envelope.getNamespaceURI())) return null;
            Element reply = child(child(envelope, "Body"), name + "Response");
            return reply != null && service.equals(reply.getNamespaceURI()) ? reply : null;
        }
    }

    private static String tag(String name, Object value) {
        // All values are literals, validated IPv4 addresses, ports or UUIDs.
        return '<' + name + '>' + value + "</" + name + '>';
    }

    private static Element xml(byte[] body) throws IOException {
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(body)).toString();
        if (text.contains("<!DOCTYPE")) throw new IOException("UPnP DTD is not allowed");
        if (!text.isEmpty() && text.charAt(0) == '\ufeff') text = text.substring(1);
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setEntityResolver((publicId, systemId) -> { throw new SAXException("External UPnP entity"); });
            builder.setErrorHandler(new DefaultHandler());
            Document document = builder.parse(new InputSource(new StringReader(text)));
            return document.getDocumentElement();
        } catch (ParserConfigurationException | SAXException invalid) {
            throw new IOException("Invalid UPnP XML", invalid);
        }
    }

    private static Element child(Element parent, String name) {
        for (Node node = parent == null ? null : parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element && name.equals(node.getLocalName())) return (Element) node;
        }
        return null;
    }

    private static String text(Element parent, String name) {
        Element element = child(parent, name);
        if (element == null) return null;
        StringBuilder text = new StringBuilder();
        for (Node node = element.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element) return null;
            if (node.getNodeType() == Node.TEXT_NODE || node.getNodeType() == Node.CDATA_SECTION_NODE) {
                if (node.getNodeValue().length() > 1024 - text.length()) return null;
                text.append(node.getNodeValue());
            }
        }
        return text.toString().trim();
    }

    private static int port(URI uri) {
        return uri.getPort() == -1 ? 80 : uri.getPort();
    }

    private static long deadline(long milliseconds) {
        return System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(milliseconds);
    }

    private static int remaining(long deadline) throws SocketTimeoutException {
        long nanos = deadline - System.nanoTime();
        if (nanos <= 0) throw new SocketTimeoutException("UPnP timeout");
        return (int) Math.max(1, TimeUnit.NANOSECONDS.toMillis(nanos));
    }

    private static boolean isOk(String status) {
        return status.startsWith("HTTP/1.0 200 ") || status.startsWith("HTTP/1.1 200 ")
                || status.equals("HTTP/1.0 200") || status.equals("HTTP/1.1 200");
    }

    private static byte[] exchange(Gateway gateway, URI uri, String action, byte[] content, long overall) throws IOException {
        long end = Math.min(overall, deadline(2000));
        try (Socket socket = new Socket(Proxy.NO_PROXY)) {
            socket.bind(new InetSocketAddress(gateway.local, 0));
            socket.connect(new InetSocketAddress(gateway.source, port(uri)), remaining(end));
            String path = uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
            if (uri.getRawQuery() != null) path += '?' + uri.getRawQuery();
            String request = (action == null ? "GET " : "POST ") + path + " HTTP/1.1\r\nHost: "
                    + gateway.source.getHostAddress() + ':' + port(uri) + "\r\nConnection: close\r\n";
            if (action != null) request += "Content-Type: text/xml; charset=\"utf-8\"\r\nContent-Length: " + content.length
                    + "\r\nSOAPAction: \"" + action + "\"\r\n";
            OutputStream output = socket.getOutputStream();
            output.write((request + "\r\n").getBytes(StandardCharsets.US_ASCII));
            if (content != null) output.write(content);
            return new HttpInput(socket, end).response();
        }
    }

    /** Minimal HTTP reader with an absolute deadline (including headers and trickling bodies). */
    private static final class HttpInput {
        final Socket socket;
        final InputStream input;
        final long end;
        int headersLeft = MAX_HEADERS;

        HttpInput(Socket socket, long end) throws IOException {
            this.socket = socket;
            this.input = new BufferedInputStream(socket.getInputStream());
            this.end = end;
        }

        byte[] response() throws IOException {
            String status = line();
            // No proxy or redirects. We don't need bodies from refusals, including SOAP errors.
            if (!isOk(status)) return null;
            int size = -1;
            boolean chunked = false;
            for (String line = line(); !line.isEmpty(); line = line()) {
                int colon = line.indexOf(':');
                if (colon <= 0 || Character.isWhitespace(line.charAt(0))) throw new IOException("UPnP HTTP header");
                String name = line.substring(0, colon).toLowerCase(Locale.ROOT);
                String value = line.substring(colon + 1).trim();
                if (name.equals("content-length")) {
                    if (size >= 0) throw new IOException("Duplicate UPnP content length");
                    size = length(value, 10);
                } else if (name.equals("transfer-encoding")) {
                    if (chunked || !value.equalsIgnoreCase("chunked")) throw new IOException("UPnP transfer encoding");
                    chunked = true;
                } else if (name.equals("content-encoding") && !value.equalsIgnoreCase("identity")) {
                    throw new IOException("UPnP content encoding");
                }
            }
            if (chunked && size >= 0) throw new IOException("Ambiguous UPnP HTTP framing");
            ByteArrayOutputStream body = new ByteArrayOutputStream(size >= 0 ? size : 1024);
            byte[] buf = new byte[2048];
            if (chunked) {
                for (String chunk = line(); ; chunk = line()) {
                    int separator = chunk.indexOf(';');
                    int count = length(separator < 0 ? chunk : chunk.substring(0, separator), 16);
                    if (count == 0) {
                        while (!line().isEmpty()) { /* bounded trailer */ }
                        break;
                    }
                    read(body, buf, count);
                    if (!line().isEmpty()) throw new IOException("UPnP chunk terminator");
                }
            } else {
                read(body, buf, size);
            }
            return body.toByteArray();
        }

        private void read(ByteArrayOutputStream body, byte[] buf, int count) throws IOException {
            if (count > MAX_BODY - body.size()) throw new IOException("UPnP body too large");
            for (int bytes = 0; count == -1 || bytes < count; ) {
                socket.setSoTimeout(remaining(end));
                int n = input.read(buf, 0, count == -1 ? Math.min(buf.length, MAX_BODY + 1 - body.size())
                        : Math.min(buf.length, count - bytes));
                if (n < 0) {
                    if (count >= 0) throw new EOFException("Truncated UPnP body");
                    break;
                }
                if (n > MAX_BODY - body.size()) throw new IOException("UPnP body too large");
                body.write(buf, 0, n);
                bytes += n;
            }
        }

        private String line() throws IOException {
            StringBuilder line = new StringBuilder();
            while (--headersLeft >= 0) {
                socket.setSoTimeout(remaining(end));
                int b = input.read();
                if (b < 0) throw new EOFException("Truncated UPnP headers");
                if (b == '\n') {
                    if (line.length() == 0 || line.charAt(line.length() - 1) != '\r') throw new IOException("UPnP HTTP line");
                    line.setLength(line.length() - 1);
                    return line.toString();
                }
                line.append((char) b);
            }
            throw new IOException("UPnP headers too large");
        }

        private static int length(String value, int radix) throws IOException {
            try {
                if (value.isEmpty() || value.charAt(0) == '-' || value.charAt(0) == '+') throw new NumberFormatException();
                int length = Integer.parseInt(value, radix);
                if (length > MAX_BODY) throw new NumberFormatException();
                return length;
            } catch (NumberFormatException invalid) {
                throw new IOException("Invalid UPnP body length", invalid);
            }
        }
    }
}
