package dev.spdmaker.bridge.ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Native instance operations. The host delivers all replies on the game's render lane. */
public interface PlatformHostBridge {
    default boolean managesInstances() { return false; }
    default boolean supportsRemoteDebug() { return false; }
    default boolean multiplayerBlocked() { return false; }
    void snapshot(Reply<Snapshot> callback);
    default void create(String id, String label, Reply<Void> callback) { unsupported(callback); }
    default void prepareSwitch(String id, Reply<Restart> callback) { unsupported(callback); }
    default void change(Mod mod, boolean enabled, boolean delete, Reply<Restart> callback) { unsupported(callback); }
    default void choose(boolean pack, Reply<Import> callback) { unsupported(callback); }
    /** A nonempty key replaces the existing password verbatim; an empty key keeps it. */
    default void setPush(Push config, String key, Reply<Void> callback) { unsupported(callback); }
    default void openModsFolder(Reply<Void> callback) { unsupported(callback); }

    private static void unsupported(Reply<?> callback) { callback.done(null, new UnsupportedOperationException()); }

    @FunctionalInterface interface Reply<T> { void done(T value, Exception error); }
    @FunctionalInterface interface Restart { void restart(); }
    interface Import {
        default boolean includesMixins() { return false; }
        List<String> executable();
        void decide(boolean trust, Reply<Restart> callback);
    }
    enum Kind { LUA, JAVA, MIXIN }

    final class Snapshot {
        public final String active, path;
        public final List<Instance> instances;
        public final List<Mod> mods;
        public final Push push;
        public Snapshot(String active, String path, List<Instance> instances, List<Mod> mods, Push push) {
            this.active = active; this.path = path;
            this.instances = Collections.unmodifiableList(new ArrayList<>(instances));
            this.mods = Collections.unmodifiableList(new ArrayList<>(mods));
            this.push = push;
        }
    }
    final class Instance {
        public final String id, name;
        public final int saves;
        public Instance(String id, String name, int saves) { this.id = id; this.name = name; this.saves = saves; }
    }
    final class Mod {
        public final String id, name, version;
        public final Kind kind;
        public final boolean enabled;
        public Mod(String id, String name, String version, Kind kind, boolean enabled) {
            this.id = id; this.name = name; this.version = version; this.kind = kind; this.enabled = enabled;
        }
    }
    final class Push {
        public final boolean development, reflection;
        /** Effective listener state in a snapshot; requested listener state in setPush. */
        public final boolean enabled;
        public final String bind;
        public final int port;
        /** Local UI snapshot only. Do not include credentials in remote status or diagnostics. */
        public final String password;
        public final List<String> endpoints;

        public Push(boolean development, boolean enabled, String bind, int port) {
            this(development, enabled, bind, port, false, "", Collections.emptyList());
        }

        public Push(boolean development, boolean enabled, String bind, int port, boolean reflection,
                    String password, List<String> endpoints) {
            this.development = development;
            this.enabled = enabled;
            this.bind = bind;
            this.port = port;
            this.reflection = reflection;
            this.password = password;
            this.endpoints = Collections.unmodifiableList(new ArrayList<>(endpoints));
        }
    }
    final class Host {
        private static volatile PlatformHostBridge current = cb -> cb.done(null, new IllegalStateException("Platform host not initialized"));
        private Host() { }

        // Keep woven callers independent of Android's per-module interface desugaring.
        public static PlatformHostBridge current() { return current; }
        public static void install(PlatformHostBridge host) { current = Objects.requireNonNull(host); }
    }
}
