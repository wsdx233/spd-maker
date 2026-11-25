package dev.spdmaker.api.runtime;

import dev.spdmaker.api.debug.RemoteDebugServer;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Properties;

/** Per-instance settings, not part of a pack or any remotely returned status. */
public final class DebugConfig {
    public static final String FILE = "lua-push.properties";
    public final boolean development, enabled, reflection;
    public final String bind, password;
    public final int port;
    private final long timeoutMs;

    private DebugConfig(boolean development, boolean enabled, String bind, int port, boolean reflection,
                        String password, long timeoutMs) {
        this.development = development;
        this.enabled = development && enabled;
        this.reflection = development && reflection;
        this.bind = bind.isEmpty() ? "0.0.0.0" : bind;
        this.port = port;
        this.password = password;
        this.timeoutMs = timeoutMs;
    }

    public static DebugConfig from(Properties settings, boolean devDefault) {
        if (settings == null) settings = new Properties();
        int port = RemoteDebugServer.DEFAULT_PORT;
        try {
            port = Integer.parseInt(settings.getProperty("port", Integer.toString(port)));
            if (port < 1 || port > 65535) port = RemoteDebugServer.DEFAULT_PORT;
        } catch (NumberFormatException ignored) { /* Retain the default on a damaged setting. */ }
        boolean dev = Boolean.parseBoolean(settings.getProperty("development", Boolean.toString(devDefault)));
        // The old push flag never opts a user into the more capable debugger.
        boolean enabled = Boolean.parseBoolean(settings.getProperty("remote_debug", "false"));
        boolean reflection = Boolean.parseBoolean(settings.getProperty("reflection", "false"));
        long timeout = -1;
        try { timeout = Math.max(-1, Long.parseLong(settings.getProperty("timeout_ms", "-1"))); }
        catch (NumberFormatException ignored) { /* Retain the default on a damaged setting. */ }
        return new DebugConfig(dev, enabled, settings.getProperty("bind", ""), port, reflection,
                settings.getProperty("password", settings.getProperty("key", "")), timeout);
    }

    public DebugConfig edited(boolean dev, boolean enabled, String bind, int port, boolean reflection,
                              String password) throws IOException {
        if (enabled && !dev) throw new IOException("Enable development mode before enabling remote debugging.");
        if (port < 1 || port > 65535) throw new IOException("Enter a port between 1 and 65535.");
        if (enabled && !RemoteDebugServer.validatePassword(password)) {
            throw new IOException("Password needs at least 16 printable ASCII characters and two character categories.");
        }
        return new DebugConfig(dev, enabled, bind.trim(), port, reflection, password, timeoutMs);
    }

    public long timeoutMillis() { return development ? timeoutMs : -1; }

    public Properties properties() {
        Properties props = new Properties();
        props.setProperty("development", Boolean.toString(development));
        props.setProperty("remote_debug", Boolean.toString(enabled));
        props.setProperty("reflection", Boolean.toString(reflection));
        props.setProperty("bind", bind);
        props.setProperty("port", Integer.toString(port));
        props.setProperty("password", password);
        if (timeoutMs >= 0) props.setProperty("timeout_ms", Long.toString(timeoutMs));
        return props;
    }

    public static Properties read(File file) throws IOException {
        Properties settings = new Properties();
        if (!file.exists()) return settings;
        if (!file.isFile() || file.length() > 65536) throw new IOException("Invalid private remote debug settings file.");
        try (FileInputStream input = new FileInputStream(file)) {
            settings.load(input);
        } catch (IllegalArgumentException error) { throw new IOException("Invalid remote debug settings.", error); }
        return settings;
    }
}
