package dev.spdmaker.mp.discovery;

import com.watabou.utils.FileUtils;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.transport.nat.AddressGuard;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Bounded instance-local persistence. Bad cache data is disposable; a persisted identity never leaves this instance. */
public final class DiscoveryCache {
    private static final int MAX_JSON = 64 * 1024;
    private static final int MAX_SERVERS = 64, MAX_NODES = 120, MAX_BLOCKED = 768;
    private static final long SERVER_AGE = 7 * 24 * 60 * 60L;
    private static final Object DISK = new Object();
    private final File directory;
    private Set<String> blocked;

    public DiscoveryCache(File directory) { this.directory = directory.getAbsoluteFile(); }

    public static DiscoveryCache game() {
        File data = FileUtils.getFileHandle("mp_known_servers.json").file().getAbsoluteFile().getParentFile();
        File config = data.getName().equals("saves") ? new File(data.getParentFile(), "config") : data;
        return new DiscoveryCache(config);
    }

    public List<ServerListing> loadServers() {
        synchronized (DISK) {
            List<ServerListing> servers = new ArrayList<>();
            long now = System.currentTimeMillis() / 1000;
            for (Object value : json("mp_known_servers.json")) {
                if (!(value instanceof Map<?, ?>)) continue;
                try {
                    Map<?, ?> row = (Map<?, ?>) value;
                    long time = number(row, "time");
                    if (time < now - SERVER_AGE || time > now + 60) continue;
                    ServerListing listing = new ServerListing(string(row, "name"), string(row, "host"),
                            integer(row, "port"), ServerListing.Transport.valueOf(string(row, "transport")),
                            string(row, "key"), ServerListing.NatHint.valueOf(string(row, "hint")),
                            string(row, "game"), integer(row, "protocol"), Wire.Mode.valueOf(string(row, "mode")),
                            integer(row, "combat"), Wire.Phase.valueOf(string(row, "phase")), integer(row, "players"),
                            integer(row, "max"), integer(row, "mods"), time, ServerListing.CACHE);
                    // A cached disk record is not a fresh signed Nostr advertisement.
                    if (listing.directKey() == null || blocked(listing.host) || blocked(listing.hostPubkey)) continue;
                    servers.add(listing.withState(ServerListing.VerifyState.CACHED, ServerListing.CACHE));
                    if (servers.size() == MAX_SERVERS) break;
                } catch (RuntimeException ignored) { /* one broken record must not hide the remaining ones */ }
            }
            return servers;
        }
    }

    public void saveServers(Collection<ServerListing> listings) {
        List<ServerListing> sorted = new ArrayList<>(listings);
        sorted.sort(Comparator.comparingLong((ServerListing server) -> server.updatedAtEpochSec).reversed());
        List<Object> rows = new ArrayList<>();
        synchronized (DISK) {
            for (ServerListing server : sorted) {
                if (server.directKey() == null || server.verifyState != ServerListing.VerifyState.VERIFIED
                        && server.verifyState != ServerListing.VerifyState.CACHED
                        || blocked(server.host) || blocked(server.hostPubkey)) continue;
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("name", server.name);
                row.put("host", server.host);
                row.put("port", server.port);
                row.put("transport", server.transport.name());
                row.put("key", server.hostPubkey == null ? "" : server.hostPubkey);
                row.put("hint", server.natHint.name());
                row.put("game", server.gameVersion);
                row.put("protocol", server.protocolVersion);
                row.put("mode", server.mode.name());
                row.put("combat", server.combatMode);
                row.put("phase", server.phase.name());
                row.put("players", server.playerCount);
                row.put("max", server.maxPlayers);
                row.put("mods", server.requiredModCount);
                row.put("time", server.updatedAtEpochSec);
                rows.add(row);
                if (rows.size() == MAX_SERVERS) break;
            }
            saveJson("mp_known_servers.json", rows);
        }
    }

    public List<MainlineDhtClient.Node> loadDhtNodes() {
        synchronized (DISK) {
            List<MainlineDhtClient.Node> nodes = new ArrayList<>();
            for (Object value : json("mp_dht_nodes.json")) {
                if (!(value instanceof Map<?, ?>)) continue;
                try {
                    Map<?, ?> row = (Map<?, ?>) value;
                    InetAddress ip = literal(string(row, "ip"));
                    if (!AddressGuard.isPublic(ip)) continue;
                    nodes.add(new MainlineDhtClient.Node(unhex(string(row, "id"), 20),
                            new InetSocketAddress(ip, integer(row, "port")), number(row, "time")));
                    if (nodes.size() == MAX_NODES) break;
                } catch (RuntimeException | IOException ignored) { }
            }
            return nodes;
        }
    }

    public void saveDhtNodes(List<MainlineDhtClient.Node> nodes) {
        List<Object> rows = new ArrayList<>();
        for (MainlineDhtClient.Node node : nodes) {
            if (node.address.isUnresolved() || !AddressGuard.isPublic(node.address.getAddress())) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", hex(node.id));
            row.put("ip", node.address.getAddress().getHostAddress());
            row.put("port", node.address.getPort());
            row.put("time", node.lastSeen);
            rows.add(row);
            if (rows.size() == MAX_NODES) break;
        }
        synchronized (DISK) { saveJson("mp_dht_nodes.json", rows); }
    }

    public byte[] identity() throws IOException {
        synchronized (DISK) {
            File file = new File(directory, "mp_nostr_identity.dat");
            byte[] existing = read(file, 32);
            if (existing != null && existing.length == 32) {
                try { Secp256k1Schnorr.publicKey(existing); return existing; }
                catch (IllegalArgumentException ignored) { /* repair corrupt local key */ }
            }
            byte[] generated = Secp256k1Schnorr.generateSecret();
            replace(file, generated, true);
            return generated;
        }
    }

    public boolean blocked(String key) {
        if (key == null || key.isEmpty()) return false;
        synchronized (DISK) { return blockedKeys().contains(normalizeKey(key)); }
    }

    public void block(Collection<String> keys) {
        synchronized (DISK) {
            for (String key : keys) {
                if (key == null || key.isEmpty() || key.length() > 253) continue;
                blockedKeys().add(normalizeKey(key));
            }
            // Bound the serialized size without changing existing keys during normal room browsing.
            List<String> saved = new ArrayList<>();
            int size = 0;
            for (String key : blockedKeys()) {
                if (++size > MAX_BLOCKED) break;
                saved.add(key);
            }
            saveJson("mp_blocked_servers.json", saved);
        }
    }

    public void clearBlocked() {
        synchronized (DISK) {
            blockedKeys().clear();
            saveJson("mp_blocked_servers.json", Collections.emptyList());
        }
    }

    private Set<String> blockedKeys() {
        if (blocked == null) {
            blocked = new LinkedHashSet<>();
            for (Object value : json("mp_blocked_servers.json")) {
                if (value instanceof String && ((String) value).length() <= 253) blocked.add(normalizeKey((String) value));
                if (blocked.size() == MAX_BLOCKED) break;
            }
        }
        return blocked;
    }

    private static String normalizeKey(String key) {
        String host = ServerListing.normalizeHost(key);
        try {
            InetAddress ip = literal(host);
            if (ip != null) return ip.getHostAddress();
        } catch (IOException ignored) { }
        return host;
    }

    static InetAddress literal(String text) throws IOException {
        if (text.indexOf(':') >= 0 && text.matches("[0-9a-fA-F:.]+") || text.matches("[0-9]+(?:\\.[0-9]+){3}")) {
            return InetAddress.getByName(text);
        }
        return null;
    }

    private List<?> json(String name) {
        try {
            byte[] bytes = read(new File(directory, name), MAX_JSON);
            Object decoded = bytes == null ? null : MiniJson.parse(new String(bytes, StandardCharsets.UTF_8));
            if (decoded instanceof List<?>) return (List<?>) decoded;
        } catch (IOException | RuntimeException ignored) { }
        return Collections.emptyList();
    }

    private void saveJson(String name, List<?> rows) {
        try { replace(new File(directory, name), MiniJson.stringify(rows).getBytes(StandardCharsets.UTF_8), false); }
        catch (IOException | RuntimeException ignored) { /* discovery remains usable without its optional cache */ }
    }

    private static byte[] read(File file, int max) throws IOException {
        if (!file.isFile() || file.length() > max) return null;
        try (FileInputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] block = new byte[Math.min(4096, max + 1)];
            for (int n; (n = in.read(block)) != -1;) {
                if (n > max - out.size()) return null;
                out.write(block, 0, n);
            }
            return out.toByteArray();
        }
    }

    private void replace(File target, byte[] bytes, boolean privateFile) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) {
            throw new IOException("Cannot create multiplayer configuration directory");
        }
        File temp = File.createTempFile(target.getName() + ".", ".tmp", directory);
        try {
            if (privateFile) {
                // Best-effort owner-only permissions; non-POSIX filesystems (e.g. Windows/FAT) may return false.
                if (temp.setReadable(false, false)) temp.setReadable(true, true);
                if (temp.setWritable(false, false)) temp.setWritable(true, true);
            }
            try (FileOutputStream out = new FileOutputStream(temp)) { out.write(bytes); }
            if (!temp.renameTo(target)) {
                // Windows File.renameTo does not replace an existing file; keep the old data until commit.
                File backup = new File(directory, target.getName() + ".old");
                if (backup.exists() && !backup.delete() || !target.renameTo(backup)) throw new IOException("Cannot update cache");
                if (!temp.renameTo(target)) {
                    backup.renameTo(target);
                    throw new IOException("Cannot update cache");
                }
                backup.delete();
            }
        } finally { temp.delete(); }
    }

    static String hex(byte[] bytes) {
        char[] text = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            text[2 * i] = Character.forDigit((bytes[i] & 255) >> 4, 16);
            text[2 * i + 1] = Character.forDigit(bytes[i] & 15, 16);
        }
        return new String(text);
    }

    private static byte[] unhex(String text, int length) {
        if (text.length() != length * 2) throw new IllegalArgumentException("Wrong key length");
        byte[] bytes = new byte[length];
        for (int i = 0; i < length; i++) {
            int hi = Character.digit(text.charAt(2 * i), 16), lo = Character.digit(text.charAt(2 * i + 1), 16);
            if (hi < 0 || lo < 0) throw new IllegalArgumentException("Invalid hex key");
            bytes[i] = (byte) ((hi << 4) | lo);
        }
        return bytes;
    }

    private static String string(Map<?, ?> row, String key) { return (String) row.get(key); }
    private static long number(Map<?, ?> row, String key) { return ((Number) row.get(key)).longValue(); }
    private static int integer(Map<?, ?> row, String key) { return Math.toIntExact(number(row, key)); }
}
