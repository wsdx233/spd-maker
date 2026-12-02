package dev.spdmaker.mp.protocol;

import org.junit.Test;

import java.net.URI;
import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

public class RoomAddressTest {
    private static final String KEY = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    private static final String P2P = "p2p://" + KEY;

    @Test public void parsesDirectEndpointsWithIpv4DnsAndBracketedIpv6() {
        assertEquals(URI.create("tcp://192.168.1.3:8766"), RoomAddress.parse(" 192.168.1.3:8766 "));
        assertEquals(URI.create("tcp://rooms.example:8766"), RoomAddress.parse("rooms.example:8766"));
        assertEquals(URI.create("ws://rooms.example:8766/spd"), RoomAddress.parse("ws://rooms.example:8766/spd"));

        URI ipv6 = URI.create("tcp://[2001:db8::1]:8766");
        assertEquals(ipv6, RoomAddress.parse("[2001:db8::1]:8766"));
        assertEquals(ipv6, RoomAddress.parse(ipv6.toString()));
        URI ipv6Ws = URI.create("ws://[2001:db8::1]:8766/spd");
        assertEquals(ipv6Ws, RoomAddress.parse(ipv6Ws.toString()));
        reject("2001:db8::1:8766");
        reject("tcp://[2001:db8::1]");
        reject("ws://[2001:db8::1]:8766/");
    }

    @Test public void acceptsOnlyBareLowercaseHexP2pAuthority() {
        assertEquals(KEY, RoomAddress.parse(P2P).getRawAuthority());
        assertEquals(URI.create(P2P), RoomAddress.parse(P2P));
        String digits = "1234567890123456789012345678901234567890123456789012345678901234";
        assertEquals(digits, RoomAddress.parse("p2p://" + digits).getRawAuthority());
        reject(P2P.substring(0, P2P.length() - 1));
        reject(P2P + "0");
        reject("p2p://" + KEY.toUpperCase(Locale.ROOT));
        reject("p2p://g" + KEY.substring(1));
        reject("p2p://%30" + KEY.substring(1));
        reject("p2p://name@" + KEY);
        reject(P2P + ":8766");
        reject(P2P + "/");
        reject(P2P + "?");
        reject(P2P + "#");
        rejectInvite(URI.create(P2P));
    }

    @Test public void keepsSpd1InvitesPrivateIpv4Only() {
        URI tcp = URI.create("tcp://10.0.0.5:8766");
        URI ws = URI.create("ws://192.168.1.3:8766/spd");
        assertEquals(tcp, RoomAddress.parse(RoomAddress.invite(tcp)));
        String code = RoomAddress.invite(ws);
        assertEquals(ws, RoomAddress.parse(code.toLowerCase(Locale.ROOT)));
        char badDigit = code.charAt(code.length() - 1) == '0' ? '1' : '0';
        reject(code.substring(0, code.length() - 1) + badDigit);
        rejectInvite(URI.create("tcp://[2001:db8::1]:8766"));
        rejectInvite(URI.create("tcp://rooms.example:8766"));
    }

    private static void reject(String address) {
        try {
            RoomAddress.parse(address);
            fail("Accepted invalid address: " + address);
        } catch (IllegalArgumentException expected) { }
    }

    private static void rejectInvite(URI uri) {
        try {
            RoomAddress.invite(uri);
            fail("Created invite for " + uri);
        } catch (IllegalArgumentException expected) { }
    }
}
