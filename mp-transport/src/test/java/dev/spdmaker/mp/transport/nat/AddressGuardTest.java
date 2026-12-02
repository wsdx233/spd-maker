package dev.spdmaker.mp.transport.nat;

import org.junit.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class AddressGuardTest {
    @Test public void rejectsNonPublicAndInfrastructurePorts() throws Exception {
        AddressGuard guard = new AddressGuard();
        for (String ip : new String[] {"0.1.2.3", "127.0.0.2", "10.2.3.4", "172.31.2.3", "192.168.0.4",
                "169.254.1.2", "100.127.2.3", "224.1.2.3", "192.0.2.5", "255.255.255.255", "::", "::1",
                "::ffff:127.1.1.1", "fc00::7", "fe80::5", "ff02::1", "2001:db8::1"}) {
            assertFalse(ip, guard.allows(new InetSocketAddress(InetAddress.getByName(ip), 8766), false));
        }
        assertTrue(guard.allows(new InetSocketAddress("1.1.1.1", 8766), false));
        assertTrue(guard.allows(new InetSocketAddress("2606:4700::1", 8766), false));
        assertFalse(guard.allows(new InetSocketAddress("1.1.1.1", 443), false));
        assertTrue(guard.allowsInfrastructure(new InetSocketAddress("1.1.1.1", 443)));
    }

    @Test public void dnsAnswersAreFilteredAndLanIsExplicit() throws Exception {
        AddressGuard guard = new AddressGuard() {
            @Override protected InetAddress[] lookup(String host) throws java.io.IOException {
                if (host.equals("mixed.invalid")) return new InetAddress[] {
                        InetAddress.getByName("192.168.1.1"), InetAddress.getByName("8.8.8.8")};
                return new InetAddress[] {InetAddress.getByName("127.0.0.1")};
            }
            @Override protected boolean onLocalSubnet(InetAddress ip) { return ip.getHostAddress().startsWith("192.168.1."); }
        };
        assertTrue(guard.resolve("private.invalid", 8766).isEmpty());
        assertEquals(new InetSocketAddress("8.8.8.8", 8766), guard.resolve("mixed.invalid", 8766).get(0));
        assertEquals(1, guard.resolve("mixed.invalid", 8766).size());
        assertFalse(guard.allows(new InetSocketAddress("192.168.1.2", 8766), false));
        assertTrue(guard.allows(new InetSocketAddress("192.168.1.2", 8766), true));
        assertFalse(guard.allows(new InetSocketAddress("192.168.2.2", 8766), true));
    }

    @Test public void allowsProxyFakeIpOnlyFromHostnameResolution() throws Exception {
        AddressGuard guard = new AddressGuard() {
            @Override protected InetAddress[] lookup(String host) throws java.io.IOException {
                return new InetAddress[] {InetAddress.getByName("198.18.0.38")};
            }
        };
        assertFalse(guard.allows(new InetSocketAddress("198.18.0.38", 15124), false));
        assertTrue(guard.resolve("198.18.0.38", 15124).isEmpty());
        assertEquals(1, guard.resolve("frps.example.com", 15124).size());
        assertEquals(1, guard.resolveInfrastructure("nos.lol", 443).size());
        assertTrue(guard.allowsResolvedInfrastructure("nos.lol", new InetSocketAddress("198.18.0.38", 443)));
        assertFalse(guard.allowsResolvedInfrastructure("198.18.0.38", new InetSocketAddress("198.18.0.38", 443)));
    }

    @Test public void capsDistinctPortsAtTwoAndTotalInFlightAtTwelve() throws Exception {
        AddressGuard.ProbeBudget round = new AddressGuard.ProbeBudget();
        List<AddressGuard.Permit> permits = new ArrayList<>();
        try {
            for (int i = 0; i < 12; i++) {
                InetAddress ip = InetAddress.getByAddress(new byte[] {8, 8, 8, (byte) (i / 2 + 1)});
                AddressGuard.Permit permit = round.tryAcquire(new InetSocketAddress(ip, 8766 + i % 2));
                assertNotNull(permit);
                permits.add(permit);
            }
            InetSocketAddress other = new InetSocketAddress("8.8.8.20", 8766);
            assertNull(new AddressGuard.ProbeBudget().tryAcquire(other));
            permits.get(0).close();
            assertNull(round.tryAcquire(new InetSocketAddress("8.8.8.1", 8768)));
            assertNull(round.tryAcquire(new InetSocketAddress("8.8.8.1", 8766)));
            try (AddressGuard.Permit next = round.tryAcquire(other)) { assertNotNull(next); }
        } finally {
            permits.forEach(AddressGuard.Permit::close);
        }
    }
}
