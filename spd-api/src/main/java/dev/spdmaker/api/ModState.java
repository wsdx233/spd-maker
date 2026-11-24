package dev.spdmaker.api;

/** Durable state of one registered content instance. Keys and values are UTF-8 scalar strings. */
public interface ModState extends ModData {
    int MAX_ENTRIES = 64;
    int MAX_KEY_BYTES = 64;
    int MAX_VALUE_BYTES = 256;
}
