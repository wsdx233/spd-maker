package dev.spdmaker.api;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/** Persistent string data scoped to one run, hero, or floor. Keys are qualified mod IDs. */
public interface ModData {
    String get(String key);
    void put(String key, String value);
    boolean remove(String key);

    /** Snapshot of stored keys. Implementations predating key enumeration may return an empty set. */
    default Set<String> keys() { return Collections.emptySet(); }

    default String get(String key, String fallback) {
        String value = get(key);
        return value == null ? fallback : value;
    }

    default int getInt(String key, int fallback) {
        String value = get(key);
        if (value != null) {
            try { return Integer.parseInt(value); }
            catch (NumberFormatException ignored) { }
        }
        return fallback;
    }

    default float getFloat(String key, float fallback) {
        String value = get(key);
        if (value != null) {
            try {
                float parsed = Float.parseFloat(value);
                if (!Float.isNaN(parsed) && !Float.isInfinite(parsed)) return parsed;
            } catch (NumberFormatException ignored) { }
        }
        return fallback;
    }

    default boolean getBool(String key, boolean fallback) {
        String value = get(key);
        if ("true".equalsIgnoreCase(value)) return true;
        if ("false".equalsIgnoreCase(value)) return false;
        return fallback;
    }

    default void putInt(String key, int value) { put(key, Integer.toString(value)); }

    default void putFloat(String key, float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) throw new IllegalArgumentException("Mod data requires finite numbers");
        put(key, Float.toString(value));
    }

    default void putBool(String key, boolean value) { put(key, Boolean.toString(value)); }

    default int inc(String key, int delta) {
        long sum = (long) getInt(key, 0) + delta;
        if (sum < Integer.MIN_VALUE || sum > Integer.MAX_VALUE) throw new ArithmeticException("Mod data counter overflow");
        int result = (int) sum;
        putInt(key, result);
        return result;
    }

    /** Exposes only this mod's keys, named relative to the mod. */
    default ModData scoped(String modId) {
        if (!Names.isModId(modId)) throw new IllegalArgumentException("Invalid mod ID: " + modId);
        ModData storage = this;
        String prefix = modId + ':';
        return new ModData() {
            private String qualified(String key) {
                Objects.requireNonNull(key, "key");
                if (!Names.isContentKey(key)) throw new IllegalArgumentException("Invalid local data key: " + key);
                return prefix + key;
            }

            @Override public String get(String key) { return storage.get(qualified(key)); }
            @Override public void put(String key, String value) { storage.put(qualified(key), value); }
            @Override public boolean remove(String key) { return storage.remove(qualified(key)); }

            @Override public Set<String> keys() {
                Set<String> local = new LinkedHashSet<>();
                for (String key : storage.keys()) {
                    if (key.startsWith(prefix)) local.add(key.substring(prefix.length()));
                }
                return Collections.unmodifiableSet(local);
            }

            @Override public ModData scoped(String namespace) {
                if (!modId.equals(namespace)) throw new IllegalArgumentException("Data already scoped to " + modId);
                return this;
            }
        };
    }
}
