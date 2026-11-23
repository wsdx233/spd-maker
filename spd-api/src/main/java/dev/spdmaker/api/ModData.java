package dev.spdmaker.api;

/** Persistent string data scoped to one run, hero, or floor. Keys are qualified mod IDs. */
public interface ModData {
    String get(String key);
    void put(String key, String value);
    boolean remove(String key);
}
