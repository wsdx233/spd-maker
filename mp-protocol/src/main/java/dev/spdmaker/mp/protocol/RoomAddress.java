package dev.spdmaker.mp.protocol;

import java.net.URI;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

/** Room addresses and copyable LAN invites. An invite is not a credential. */
public final class RoomAddress {
    private static final String PREFIX = "SPD1-";
    private static final String DIGITS = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    private static final int CHECK_BITS = 11;
    private static final int CHECK_MASK = (1 << CHECK_BITS) - 1;
    private static final Pattern P2P_KEY = Pattern.compile("[0-9a-f]{64}");

    private RoomAddress() { }

    /** Accepts direct endpoints (IPv6 literals must be bracketed), LAN invites and internal P2P targets. */
    public static URI parse(String address) {
        String text = address.trim();
        if (text.indexOf(':') < 0 && text.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) return decode(text);
        if (text.length() <= 180) {
            try {
                URI uri = URI.create(text.contains("://") ? text : "tcp://" + text);
                if (valid(uri) || p2p(uri)) return uri;
            } catch (IllegalArgumentException ignored) { }
        }
        throw new IllegalArgumentException("Use an SPD invite code, host:port, tcp://host:port or ws://host:port/spd.");
    }

    /** Returns a code only for a numeric, private IPv4 endpoint, without resolving DNS. */
    public static String invite(URI endpoint) {
        if (!valid(endpoint)) throw new IllegalArgumentException("Invalid room endpoint.");
        long ip = ipv4(endpoint.getHost());
        if (!privateIp(ip)) throw new IllegalArgumentException("An invite needs a private IPv4 address.");
        long data = (ip << 17) | ((long) endpoint.getPort() << 1) | (websocket(endpoint) ? 1 : 0);
        long code = (data << CHECK_BITS) | checksum(data);
        StringBuilder text = new StringBuilder(19).append(PREFIX);
        for (int i = 11; i >= 0; i--) {
            text.append(DIGITS.charAt((int) (code >>> (5 * i)) & 31));
            if (i == 8 || i == 4) text.append('-');
        }
        return text.toString();
    }

    private static URI decode(String text) {
        if (text.length() != 19 || text.charAt(9) != '-' || text.charAt(14) != '-') throw badCode();
        long code = 0;
        for (int i = PREFIX.length(); i < text.length(); i++) {
            if (i == 9 || i == 14) continue;
            char c = text.charAt(i);
            if (c >= 'a' && c <= 'z') c -= 'a' - 'A';
            int digit = c == 'O' ? 0 : c == 'I' || c == 'L' ? 1 : DIGITS.indexOf(c);
            if (digit < 0) throw badCode();
            code = (code << 5) | digit;
        }
        long data = code >>> CHECK_BITS;
        long ip = data >>> 17;
        int port = (int) ((data >>> 1) & 65535);
        if ((code & CHECK_MASK) != checksum(data) || port == 0 || !privateIp(ip)) throw badCode();
        boolean ws = (data & 1) != 0;
        return URI.create((ws ? "ws://" : "tcp://") + (ip >>> 24) + "." + ((ip >>> 16) & 255)
                + "." + ((ip >>> 8) & 255) + "." + (ip & 255) + ":" + port + (ws ? "/spd" : ""));
    }

    private static IllegalArgumentException badCode() {
        return new IllegalArgumentException("Invalid SPD invite code. Copy the entire code from the host's lobby.");
    }

    private static boolean valid(URI uri) {
        return (websocket(uri) || "tcp".equals(uri.getScheme())) && uri.getHost() != null
                && uri.getPort() > 0 && uri.getPort() <= 65535 && uri.getRawUserInfo() == null
                && uri.getRawQuery() == null && uri.getRawFragment() == null
                && (websocket(uri) ? "/spd".equals(uri.getRawPath()) : "".equals(uri.getRawPath()));
    }

    private static boolean p2p(URI uri) {
        String key = uri.getRawAuthority();
        return "p2p".equals(uri.getScheme()) && key != null && P2P_KEY.matcher(key).matches()
                && "".equals(uri.getRawPath()) && uri.getRawQuery() == null && uri.getRawFragment() == null;
    }

    private static boolean websocket(URI uri) { return "ws".equals(uri.getScheme()); }

    private static long ipv4(String host) {
        long value = 0;
        int dots = 0, octet = 0, digits = 0;
        for (int i = 0; i < host.length(); i++) {
            char c = host.charAt(i);
            if (c == '.') {
                if (digits == 0 || ++dots > 3) return -1;
                value = (value << 8) | octet;
                octet = digits = 0;
            } else {
                if (c < '0' || c > '9' || (digits > 0 && octet == 0) || ++digits > 3) return -1;
                octet = octet * 10 + c - '0';
                if (octet > 255) return -1;
            }
        }
        return dots == 3 && digits != 0 ? (value << 8) | octet : -1;
    }

    private static boolean privateIp(long ip) {
        return ip >>> 24 == 10 || ip >>> 20 == 0xac1 || ip >>> 16 == 0xc0a8;
    }

    private static long checksum(long data) {
        CRC32 crc = new CRC32();
        for (int shift = 48; shift >= 0; shift -= 8) crc.update((int) (data >>> shift));
        return crc.getValue() & CHECK_MASK;
    }
}
