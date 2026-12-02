package dev.spdmaker.mp.server;

import dev.spdmaker.mp.discovery.DiscoveryCache;
import dev.spdmaker.mp.discovery.ServerPublisher;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;

/** Standalone BT DHT/tracker announcer. Its classpath does not need the game or libGDX. */
public final class AnnounceOnly {
    private AnnounceOnly() { }

    public static void main(String[] args) throws IOException {
        Properties properties = System.getProperties();
        HeadlessSettings settings = new HeadlessSettings(properties, true);
        Path config = Files.createDirectories(Paths.get(properties.getProperty("spd.gamedir", ".")).resolve("config"));
        AutoCloseable announcer = ServerPublisher.announceOnly(new DiscoveryCache(config.toFile()),
                settings.publication, settings.websocket, settings.port);
        System.out.println(HeadlessSettings.LOG + "BitTorrent announce-only mode (" + settings.transport
                + ", public port " + settings.effectivePublicPort(settings.port) + "); no game listener");
        awaitShutdown(announcer);
    }

    static void awaitShutdown(AutoCloseable announcer) {
        Runtime runtime = Runtime.getRuntime();
        CountDownLatch stopped = new CountDownLatch(1);
        Thread shutdown = new Thread(() -> {
            try {
                close(announcer);
            } finally {
                stopped.countDown();
            }
        }, "spd-bt-announcer-shutdown");
        try {
            runtime.addShutdownHook(shutdown);
        } catch (RuntimeException e) {
            close(announcer);
            throw e;
        }
        try {
            stopped.await();
        } catch (InterruptedException e) {
            try {
                if (runtime.removeShutdownHook(shutdown)) close(announcer);
            } catch (IllegalStateException shuttingDown) {
                // The registered hook already owns cleanup.
            } finally {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static void close(AutoCloseable announcer) {
        try {
            announcer.close();
        } catch (Exception e) {
            System.err.println(HeadlessSettings.LOG + "Failed to close BitTorrent announcer: " + e);
        }
    }
}
