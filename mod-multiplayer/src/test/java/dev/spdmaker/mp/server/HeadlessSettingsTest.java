package dev.spdmaker.mp.server;

import org.junit.Test;

import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class HeadlessSettingsTest {
    @Test public void privateRoomDefaultsToLoopbackAndIgnoresPublicSettings() {
        Properties properties = new Properties();
        properties.setProperty("spd.server.publicPort", "invalid");
        properties.setProperty("spd.server.nostrRelays", "invalid");
        properties.setProperty("spd.server.p2p", "true");
        HeadlessSettings settings = new HeadlessSettings(properties, false);
        assertEquals("127.0.0.1", settings.bind.getHostString());
        assertEquals(8766, settings.bind.getPort());
        assertFalse(settings.websocket);
        assertNull(settings.publication);
    }

    @Test public void publicRoomDefaultsToWildcardAndUsesActualListenerPort() {
        Properties properties = new Properties();
        properties.setProperty("spd.server.public", "true");
        properties.setProperty("spd.server.port", "0");
        HeadlessSettings settings = new HeadlessSettings(properties, false);
        assertTrue(settings.bind.getAddress().isAnyLocalAddress());
        assertEquals(0, settings.bind.getPort());
        assertEquals(0, settings.publication.publicPort);
        assertEquals(18766, settings.effectivePublicPort(18766));
        assertFalse(settings.publication.p2p);
        assertTrue(settings.publication.btAnnounce);
    }

    @Test public void publicRoomHonorsExplicitBindTransportAndMapping() {
        Properties properties = new Properties();
        properties.setProperty("spd.server.public", "true");
        properties.setProperty("spd.server.transport", "ws");
        properties.setProperty("spd.server.bind", "127.0.0.2");
        properties.setProperty("spd.server.port", "8767");
        properties.setProperty("spd.server.name", "Test room");
        properties.setProperty("spd.server.publicHost", "room.example.org");
        properties.setProperty("spd.server.publicPort", "18766");
        properties.setProperty("spd.server.p2p", "true");
        properties.setProperty("spd.server.btAnnounce", "false");
        HeadlessSettings settings = new HeadlessSettings(properties, false);
        assertTrue(settings.websocket);
        assertEquals("127.0.0.2", settings.bind.getHostString());
        assertEquals(8767, settings.bind.getPort());
        assertEquals("Test room", settings.publication.name);
        assertEquals("room.example.org", settings.publication.publicHost);
        assertEquals(18766, settings.effectivePublicPort(8767));
        assertTrue(settings.publication.p2p);
        assertFalse(settings.publication.btAnnounce);
    }

    @Test public void standaloneModeDoesNotNeedPublicFlagOrRoomSettings() {
        Properties properties = new Properties();
        properties.setProperty("spd.server.bind", "127.0.0.1");
        properties.setProperty("spd.server.mode", "invalid");
        properties.setProperty("spd.server.seed", "invalid");
        properties.setProperty("spd.server.transport", "ws");
        properties.setProperty("spd.server.port", "18766");
        properties.setProperty("spd.server.p2p", "true");
        HeadlessSettings settings = new HeadlessSettings(properties, true);
        assertNull(settings.bind);
        assertTrue(settings.websocket);
        assertEquals(18766, settings.effectivePublicPort(settings.port));
        assertFalse(settings.publication.p2p);
        assertTrue(settings.publication.btAnnounce);
    }

    @Test public void outOfRangePublicPortIdentifiesTheProperty() {
        Properties properties = new Properties();
        properties.setProperty("spd.server.public", "true");
        properties.setProperty("spd.server.publicPort", "65536");
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> new HeadlessSettings(properties, false));
        assertTrue(error.getMessage().contains("spd.server.publicPort"));
    }

    @Test public void interruptedAnnouncerClosesResourceExactlyOnce() throws InterruptedException {
        AtomicInteger calls = new AtomicInteger();
        AtomicBoolean interrupted = new AtomicBoolean();
        Thread thread = new Thread(() -> {
            AnnounceOnly.awaitShutdown(calls::incrementAndGet);
            interrupted.set(Thread.currentThread().isInterrupted());
        });
        thread.setDaemon(true);
        thread.start();
        thread.interrupt();
        thread.join(2000);
        assertFalse(thread.isAlive());
        assertEquals(1, calls.get());
        assertTrue(interrupted.get());
    }
}
