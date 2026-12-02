package dev.spdmaker.launcher;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Launches an isolated authority without a desktop session or JavaFX/AWT. */
public final class ServerBootstrap {
    private static final Set<String> OPTIONS = Set.of("--game", "--instance", "--bind", "--port", "--transport", "--seed", "--mode");
    private static final String USAGE = "Usage: spd-server --game FILE --instance DIR"
            + " [--bind ADDRESS] [--port PORT] [--transport tcp|ws] [--seed LONG] [--mode group|split]\n"
            + "Defaults: 127.0.0.1 (all interfaces with -Dspd.server.public=true), port 8766, tcp, random seed, group floors.\n"
            + "Port 0 chooses a free port. Rooms are not authenticated or encrypted.\n"
            + "Pass discovery settings as spd.server.* JVM properties (e.g. via JAVA_TOOL_OPTIONS).\n"
            + "Standalone BitTorrent (from the distribution root, no game JAR needed):\n"
            + "  java -cp builtin/mod-multiplayer.jar dev.spdmaker.mp.server.AnnounceOnly";

    private ServerBootstrap() { }

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("--help")) {
            System.out.println(USAGE);
            return;
        }
        Map<String, String> properties;
        try {
            properties = properties(args);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.err.println(USAGE);
            System.exit(2);
            return;
        }
        properties.forEach(System::setProperty);
        PcBootstrap.main(new String[0]);
    }

    private static Map<String, String> properties(String[] args) {
        Map<String, String> options = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i += 2) {
            String key = args[i];
            if (!OPTIONS.contains(key)) throw new IllegalArgumentException("Unknown option: " + key);
            if (i + 1 >= args.length || args[i + 1].isBlank() || args[i + 1].startsWith("--")) {
                throw new IllegalArgumentException("Missing value for " + key);
            }
            if (options.putIfAbsent(key, args[i + 1]) != null) throw new IllegalArgumentException("Duplicate option: " + key);
        }
        Map<String, String> result = new LinkedHashMap<>();
        result.put("java.awt.headless", "true");
        result.put("spd.server", "true");
        result.put("spd.gameJar", path(options, "--game"));
        result.put("spd.gamedir", path(options, "--instance"));
        if (options.containsKey("--bind")) result.put("spd.server.bind", options.get("--bind"));
        String transport = options.getOrDefault("--transport", "tcp");
        if (!transport.equals("tcp") && !transport.equals("ws")) throw new IllegalArgumentException("Expected tcp or ws");
        result.put("spd.server.transport", transport);
        String mode = options.getOrDefault("--mode", "group");
        if (!mode.equals("group") && !mode.equals("split")) throw new IllegalArgumentException("Expected group or split");
        result.put("spd.server.mode", mode);
        String port = options.getOrDefault("--port", "8766");
        try {
            int parsed = Integer.parseInt(port);
            if (parsed < 0 || parsed > 65535) throw new NumberFormatException();
            result.put("spd.server.port", Integer.toString(parsed));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Port must be an integer from 0 to 65535");
        }
        if (options.containsKey("--seed")) {
            try {
                result.put("spd.server.seed", Long.toString(Long.parseLong(options.get("--seed"))));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Seed must be a signed 64-bit integer");
            }
        }
        return result;
    }

    private static String path(Map<String, String> options, String key) {
        String value = options.get(key);
        if (value == null) throw new IllegalArgumentException("Required option: " + key);
        try {
            return Path.of(value).toAbsolutePath().normalize().toString();
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException("Invalid path for " + key);
        }
    }
}
