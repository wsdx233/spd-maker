package dev.spdmaker.api;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

/** Switches explicit overlays and mod namespaces into the asset resolution path. */
public final class Vfs {
    private Vfs() { }

    /** Resolves a mod namespace or an opted-in vanilla path. Null means use the built-in asset. */
    public static Resource resolve(String path) throws IOException {
        Snapshot snapshot = ModRuntime.vfs();
        int split = path.indexOf(':');
        if (split < 0) return snapshot == null ? null : snapshot.overlays.get(path);
        if (snapshot == null) throw new IOException("Mod registry is not frozen: " + path);
        return snapshot.qualified(path, split);
    }

    /** Returns a registered namespaced translation or null, without substituting the key. */
    public static String findText(String qualifiedKey, String language) {
        Snapshot snapshot = ModRuntime.vfs();
        return snapshot == null ? null : snapshot.properties.findText(qualifiedKey, language);
    }

    public static boolean hasPropertyOverlays() {
        Snapshot snapshot = ModRuntime.vfs();
        return snapshot != null && !snapshot.properties.overlays.isEmpty();
    }

    /** Looks for a key in the supplied vanilla property paths, in caller-specified fallback order. */
    public static String overlayText(String key, String... paths) {
        Snapshot snapshot = ModRuntime.vfs();
        if (snapshot == null) return null;
        Map<String, Map<String, String>> overlays = snapshot.properties.overlays;
        for (String path : paths) {
            String value = lookup(overlays, path, key);
            if (value != null) return value;
        }
        return null;
    }

    /** Reopens all registered UTF-8 property files. On failure, the entire previous revision stays live. */
    public static void refreshProperties() throws IOException {
        synchronized (ModRuntime.class) {
            Snapshot snapshot = ModRuntime.vfs();
            if (snapshot == null) throw new IllegalStateException("Mod registry is not frozen");
            snapshot.refreshProperties();
        }
    }

    /** Replaces a registered source and its translations together. The caller must own the old source. */
    public static void replaceResources(String owner, ResourceSource previous, ResourceSource replacement) throws IOException {
        ModRuntime.replaceResources(owner, previous, replacement);
    }

    static void validateOverlay(String vanillaPath, String modPath) {
        if (Names.isResourcePath(vanillaPath) && Names.isResourcePath(modPath)) {
            for (String suffix : new String[]{".png", ".ogg", ".mp3", ".wav", ".properties"}) {
                if (vanillaPath.endsWith(suffix) && modPath.endsWith(suffix)) return;
            }
        }
        throw new IllegalArgumentException("Invalid resource overlay: " + vanillaPath + " -> " + modPath);
    }

    /** A resolved mod-provided resource. Opening it produces a new caller-owned stream. */
    public static final class Resource {
        private final String modId;
        private final String path;
        private final ResourceSource source;

        private Resource(String modId, String path, ResourceSource source) {
            this.modId = modId;
            this.path = path;
            this.source = source;
        }

        public String id() {
            return modId + ':' + path;
        }

        public InputStream open() throws IOException {
            return source.open(path);
        }

        private Resource withSource(String owner, ResourceSource replacement) {
            return modId.equals(owner) ? new Resource(modId, path, replacement) : this;
        }
    }

    static final class MessageFile {
        final String language;
        final String path;

        MessageFile(String language, String path) {
            this.language = language;
            this.path = path;
        }
    }

    static final class Builder {
        private final Map<String, ModFiles> mods = new TreeMap<>();

        void addMod(String id, ResourceSource source, Map<String, String> overlays,
                    List<MessageFile> messageFiles, Map<String, Map<String, String>> initialMessages) {
            mods.put(id, new ModFiles(source, overlays, messageFiles, initialMessages));
        }

        Snapshot build() {
            Map<String, ResourceSource> sources = new HashMap<>();
            Map<String, Resource> overlays = new HashMap<>();
            List<PropertyFile> vanillaFiles = new ArrayList<>();
            List<PropertyFile> messageFiles = new ArrayList<>();
            PropertyTables properties = new PropertyTables();
            // Iterate ascending so later (lexicographically higher) mod IDs win.
            for (Map.Entry<String, ModFiles> entry : mods.entrySet()) {
                String id = entry.getKey();
                ModFiles mod = entry.getValue();
                sources.put(id, mod.source);
                for (Map.Entry<String, String> overlay : mod.overlays.entrySet()) {
                    String target = overlay.getKey();
                    Resource resource = new Resource(id, overlay.getValue(), mod.source);
                    overlays.put(target, resource);
                    if (target.endsWith(".properties")) vanillaFiles.add(new PropertyFile(target, resource));
                }
                for (MessageFile file : mod.messageFiles) {
                    messageFiles.add(new PropertyFile(file.language, new Resource(id, file.path, mod.source)));
                }
                for (Map.Entry<String, Map<String, String>> message : mod.initialMessages.entrySet()) {
                    entries(properties.messages, message.getKey()).putAll(message.getValue());
                }
            }
            try {
                load(properties.overlays, vanillaFiles, false);
            } catch (IOException e) {
                throw new IllegalArgumentException("Cannot load vanilla property overlays", e);
            }
            return new Snapshot(sources, overlays, vanillaFiles, messageFiles, properties);
        }
    }

    static final class Snapshot {
        private final Map<String, ResourceSource> sources;
        private final Map<String, Resource> overlays;
        private final List<PropertyFile> vanillaFiles;
        private final List<PropertyFile> messageFiles;
        private volatile PropertyTables properties;

        private Snapshot(Map<String, ResourceSource> sources, Map<String, Resource> overlays,
                         List<PropertyFile> vanillaFiles, List<PropertyFile> messageFiles,
                         PropertyTables properties) {
            this.sources = sources;
            this.overlays = overlays;
            this.vanillaFiles = vanillaFiles;
            this.messageFiles = messageFiles;
            this.properties = properties;
        }

        InputStream open(String qualifiedResource) throws IOException {
            return qualified(qualifiedResource, qualifiedResource.indexOf(':')).open();
        }

        private Resource qualified(String path, int split) throws IOException {
            if (split <= 0) throw new IOException("Invalid mod resource: " + path);
            String owner = path.substring(0, split);
            String relative = path.substring(split + 1);
            if (!Names.isModId(owner) || !Names.isResourcePath(relative)) {
                throw new IOException("Invalid mod resource: " + path);
            }
            ResourceSource source = sources.get(owner);
            if (source == null) throw new IOException("No mod owns resource: " + path);
            return new Resource(owner, relative, source);
        }

        String text(String qualifiedKey, String language) {
            String value = properties.findText(qualifiedKey, language);
            return value != null ? value : qualifiedKey;
        }

        Snapshot withSource(String owner, ResourceSource previous, ResourceSource replacement) throws IOException {
            if (previous == null || sources.get(owner) != previous || replacement == null) {
                throw new IllegalArgumentException("Not the active resource source for " + owner);
            }
            Map<String, ResourceSource> nextSources = new HashMap<>(sources);
            nextSources.put(owner, replacement);
            Map<String, Resource> nextOverlays = new HashMap<>();
            for (Map.Entry<String, Resource> overlay : overlays.entrySet()) {
                nextOverlays.put(overlay.getKey(), overlay.getValue().withSource(owner, replacement));
            }
            Snapshot next = new Snapshot(nextSources, nextOverlays, replace(vanillaFiles, owner, replacement),
                    replace(messageFiles, owner, replacement), null);
            next.refreshProperties();
            return next;
        }

        private static List<PropertyFile> replace(List<PropertyFile> files, String owner, ResourceSource replacement) {
            List<PropertyFile> next = new ArrayList<>(files.size());
            for (PropertyFile file : files) {
                Resource resource = file.resource.withSource(owner, replacement);
                next.add(resource == file.resource ? file : new PropertyFile(file.target, resource));
            }
            return next;
        }

        private synchronized void refreshProperties() throws IOException {
            PropertyTables next = new PropertyTables();
            load(next.overlays, vanillaFiles, false);
            load(next.messages, messageFiles, true);
            properties = next;
        }
    }

    private static final class ModFiles {
        final ResourceSource source;
        final Map<String, String> overlays;
        final List<MessageFile> messageFiles;
        final Map<String, Map<String, String>> initialMessages;

        ModFiles(ResourceSource source, Map<String, String> overlays, List<MessageFile> messageFiles,
                 Map<String, Map<String, String>> initialMessages) {
            this.source = source;
            this.overlays = overlays;
            this.messageFiles = messageFiles;
            this.initialMessages = initialMessages;
        }
    }

    private static final class PropertyFile {
        final String target;
        final Resource resource;

        PropertyFile(String target, Resource resource) {
            this.target = target;
            this.resource = resource;
        }
    }

    private static final class PropertyTables {
        final Map<String, Map<String, String>> overlays = new HashMap<>();
        final Map<String, Map<String, String>> messages = new HashMap<>();

        String findText(String key, String language) {
            String tag = language == null ? "en" : language.toLowerCase(Locale.ROOT).replace('-', '_');
            String value = lookup(messages, tag, key);
            int region = tag.indexOf('_');
            if (value == null && region > 0) value = lookup(messages, tag.substring(0, region), key);
            if (value == null && !tag.equals("en")) value = lookup(messages, "en", key);
            return value;
        }
    }

    private static String lookup(Map<String, Map<String, String>> table, String path, String key) {
        Map<String, String> values = table.get(path);
        return values == null ? null : values.get(key);
    }

    private static Map<String, String> entries(Map<String, Map<String, String>> table, String path) {
        Map<String, String> values = table.get(path);
        if (values == null) {
            values = new HashMap<>();
            table.put(path, values);
        }
        return values;
    }

    private static void load(Map<String, Map<String, String>> table, List<PropertyFile> files,
                             boolean namespaced) throws IOException {
        for (PropertyFile file : files) {
            Properties values = new Properties();
            try (Reader reader = new InputStreamReader(file.resource.open(), StandardCharsets.UTF_8)) {
                values.load(reader);
                Map<String, String> target = entries(table, file.target);
                for (String key : values.stringPropertyNames()) {
                    if (namespaced && !Names.isContentKey(key)) throw new IllegalArgumentException("Invalid content id: " + key);
                    target.put(namespaced ? file.resource.modId + ':' + key : key, values.getProperty(key));
                }
            } catch (IOException | IllegalArgumentException e) {
                throw new IOException("Cannot load properties from " + file.resource.id(), e);
            }
        }
    }
}
