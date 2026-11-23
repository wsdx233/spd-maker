package dev.spdmaker.pc;

import dev.spdmaker.lua.LuaMods;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.Map;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardWatchEventKinds.ENTRY_CREATE;
import static java.nio.file.StandardWatchEventKinds.ENTRY_DELETE;
import static java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY;

/** PC change notifications; portable metadata scanning covers overflow and replaced roots. */
final class PcLuaWatch implements Runnable {
    private static final int MAX_KEYS = 1024;
    private final WatchService service;
    private final Map<WatchKey, Path> owners = new HashMap<>();

    private PcLuaWatch(WatchService service) { this.service = service; }

    static void start(File[] directories) {
        if (directories.length == 0) return;
        try {
            PcLuaWatch watcher = new PcLuaWatch(FileSystems.getDefault().newWatchService());
            for (File directory : directories) {
                try {
                    watcher.watch(directory.toPath(), directory.toPath());
                } catch (IOException e) {
                    LuaMods.report("WatchService", e);
                }
            }
            Thread worker = new Thread(watcher, "spd-lua-watch-pc");
            worker.setDaemon(true);
            worker.start();
        } catch (IOException | UnsupportedOperationException e) {
            LuaMods.report("WatchService", e);
        }
    }

    private void watch(Path root, Path subtree) throws IOException {
        Files.walkFileTree(subtree, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes) throws IOException {
                if (owners.size() >= MAX_KEYS) return FileVisitResult.TERMINATE;
                if (dir.getFileName().toString().startsWith(".") || root.relativize(dir).getNameCount() > 8) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                owners.put(dir.register(service, ENTRY_CREATE, ENTRY_DELETE, ENTRY_MODIFY), root);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    @Override public void run() {
        try (WatchService ignored = service) {
            while (!owners.isEmpty()) {
                WatchKey key = service.take();
                Path owner = owners.get(key);
                boolean changed = false;
                for (WatchEvent<?> event : key.pollEvents()) {
                    if (owner == null) continue;
                    if (event.context() instanceof Path) {
                        Path child = ((Path) key.watchable()).resolve((Path) event.context());
                        if (child.getFileName().toString().startsWith(".")) continue;
                        if (event.kind() == ENTRY_CREATE && Files.isDirectory(child, NOFOLLOW_LINKS)) {
                            try {
                                watch(owner, child);
                            } catch (IOException e) {
                                LuaMods.report("WatchService", e);
                            }
                        }
                    }
                    changed = true;
                }
                if (!key.reset()) owners.remove(key);
                if (changed) LuaMods.changed(owner.toFile());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException e) {
            LuaMods.report("WatchService", e);
        }
    }
}
