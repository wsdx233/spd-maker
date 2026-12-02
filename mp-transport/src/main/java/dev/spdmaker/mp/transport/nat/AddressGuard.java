package dev.spdmaker.mp.transport.nat;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;

/** Trust boundary for addresses learned from the public network. Use the returned numeric destination, never re-resolve it. */
public class AddressGuard {
    public static final int MAX_PROBES = 12;
    public static final int PROBE_TIMEOUT_MS = 3_500;
    private static final Semaphore PROBES = new Semaphore(MAX_PROBES);

    public List<InetSocketAddress> resolve(String host, int port) throws IOException {
        return resolve(host, port, false);
    }

    public List<InetSocketAddress> resolveInfrastructure(String host, int port) throws IOException {
        return resolve(host, port, true);
    }

    private List<InetSocketAddress> resolve(String host, int port, boolean infrastructure) throws IOException {
        if (host == null || host.isEmpty() || host.length() > 253 || port < 1 || port > 65535
                || !infrastructure && port < 1024) return Collections.emptyList();
        if (host.charAt(0) == '[' && host.endsWith("]")) host = host.substring(1, host.length() - 1);
        boolean literal = isIpLiteral(host);
        List<InetSocketAddress> safe = new ArrayList<>(2);
        for (InetAddress ip : lookup(host)) {
            InetSocketAddress socket = new InetSocketAddress(ip, port);
            boolean allowed = infrastructure ? allowsInfrastructure(socket) : allows(socket, false);
            // Local TUN/Fake-IP proxies (e.g. Clash/Sing-box) map domain lookups to 198.18.0.0/15.
            if (!allowed && !literal && isFakeIp(ip)) allowed = true;
            if (allowed && !safe.contains(socket)) {
                safe.add(socket);
                if (safe.size() == 8) break;
            }
        }
        return safe;
    }

    protected InetAddress[] lookup(String host) throws IOException { return InetAddress.getAllByName(host); }

    public boolean allowsInfrastructure(InetSocketAddress address) {
        return address != null && address.getPort() > 0 && isPublic(address.getAddress());
    }

    public boolean allowsResolvedInfrastructure(String host, InetSocketAddress address) {
        return allowsInfrastructure(address) || address != null && address.getPort() > 0
                && !address.isUnresolved() && !isIpLiteral(host) && isFakeIp(address.getAddress());
    }

    public static boolean isFakeIp(InetAddress ip) {
        if (ip == null) return false;
        byte[] a = ip.getAddress();
        return a.length == 4 && (a[0] & 255) == 198 && ((a[1] & 255) == 18 || (a[1] & 255) == 19);
    }

    public static boolean isIpLiteral(String host) {
        if (host == null || host.isEmpty()) return false;
        String text = host;
        if (text.charAt(0) == '[' && text.endsWith("]")) text = text.substring(1, text.length() - 1);
        if (text.indexOf(':') >= 0) return text.matches("[0-9a-fA-F:.]+");
        return text.matches("[0-9]+(?:\\.[0-9]+){3}");
    }

    /** Set lan only on explicitly typed LAN candidates. Private addresses must also be on-link. */
    public boolean allows(InetSocketAddress address, boolean lan) {
        if (address == null || address.getPort() < 1024 || address.isUnresolved()) return false;
        InetAddress ip = address.getAddress();
        return isPublic(ip) || lan && isPrivate(ip) && onLocalSubnet(ip);
    }

    public static boolean isPublic(InetAddress ip) {
        if (ip == null || ip.isAnyLocalAddress() || ip.isLoopbackAddress() || ip.isLinkLocalAddress()
                || ip.isMulticastAddress() || isPrivate(ip)) return false;
        byte[] a = ip.getAddress();
        int x = a[0] & 255, y = a[1] & 255;
        if (a.length == 4) {
            int z = a[2] & 255;
            return x != 0 && x < 224 && !(x == 100 && y >= 64 && y <= 127)
                    && !(x == 192 && (y == 0 && (z == 0 || z == 2) || y == 88 && z == 99))
                    && !(x == 198 && (y == 18 || y == 19 || y == 51 && z == 100))
                    && !(x == 203 && y == 0 && z == 113);
        }
        // Restrict to global unicast; reject special-purpose, documentation and IPv4 tunnel prefixes.
        return (x & 0xe0) == 0x20 && !(x == 0x20 && (y == 2 || y == 1
                && ((a[2] & 0xfe) == 0 || a[2] == 0x0d && a[3] == (byte) 0xb8)))
                && !(x == 0x3f && y == 0xff && (a[2] & 0xf0) == 0);
    }

    public static boolean isPrivate(InetAddress ip) {
        byte[] a = ip.getAddress();
        int x = a[0] & 255, y = a[1] & 255;
        return a.length == 4 ? x == 10 || x == 172 && (y & 240) == 16 || x == 192 && y == 168
                : (x & 254) == 252;
    }

    protected boolean onLocalSubnet(InetAddress ip) {
        byte[] target = ip.getAddress();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface iface = interfaces.nextElement();
                if (!iface.isUp() || iface.isLoopback() || iface.isPointToPoint()) continue;
                for (InterfaceAddress entry : iface.getInterfaceAddresses()) {
                    InetAddress local = entry.getAddress();
                    int bits = entry.getNetworkPrefixLength();
                    if (local == null || !isPrivate(local) || bits < (target.length == 4 ? 8 : 7)
                            || bits > target.length * 8 || ip.equals(local) || ip.equals(entry.getBroadcast())) continue;
                    byte[] own = local.getAddress();
                    if (target.length == own.length && samePrefix(target, own, bits)
                            && !(target.length == 4 && bits < 31 && networkAddress(target, bits))) return true;
                }
            }
        } catch (SocketException | SecurityException ignored) {
            // Fail closed if the interface data is unavailable.
        }
        return false;
    }

    private static boolean networkAddress(byte[] address, int bits) {
        for (int i = bits; i < 32; i++) if ((address[i / 8] & (128 >> i % 8)) != 0) return false;
        return true;
    }

    private static boolean samePrefix(byte[] a, byte[] b, int bits) {
        int bytes = bits / 8;
        for (int i = 0; i < bytes; i++) if (a[i] != b[i]) return false;
        int rest = bits % 8;
        return rest == 0 || ((a[bytes] ^ b[bytes]) & (255 << (8 - rest))) == 0;
    }

    /** One immutable set of attempts per browse round; permits are global across rounds/windows. */
    public static final class ProbeBudget {
        private final Map<InetAddress, Set<Integer>> attempted = new HashMap<>();

        public synchronized Permit tryAcquire(InetSocketAddress pinned) {
            InetAddress ip = pinned.getAddress();
            if (ip == null || pinned.getPort() < 1024) return null;
            Set<Integer> ports = attempted.get(ip);
            if (ports != null && (ports.size() >= 2 || ports.contains(pinned.getPort())) || !PROBES.tryAcquire()) {
                return null;
            }
            if (ports == null) {
                ports = new HashSet<>(2);
                attempted.put(ip, ports);
            }
            ports.add(pinned.getPort());
            return new Permit();
        }
    }

    public static final class Permit implements AutoCloseable {
        private final AtomicBoolean released = new AtomicBoolean();
        private Permit() { }
        @Override public void close() { if (released.compareAndSet(false, true)) PROBES.release(); }
    }
}
