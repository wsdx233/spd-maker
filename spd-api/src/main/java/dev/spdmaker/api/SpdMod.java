package dev.spdmaker.api;

/** Implemented by a locally installed, trusted API mod. Registration runs once per process. */
public interface SpdMod {
    void register(ModContext context);
}
