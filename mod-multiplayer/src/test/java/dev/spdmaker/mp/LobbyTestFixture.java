package dev.spdmaker.mp;

import dev.spdmaker.api.ModRuntime;

/** Lightweight lobby fixtures share the process registry but never install mods. */
public final class LobbyTestFixture {
    private LobbyTestFixture() { }

    public static void prepareRegistry() {
        synchronized (ModRuntime.class) {
            try { ModRuntime.weapons(); }
            catch (IllegalStateException notFrozen) { ModRuntime.freeze(); }
        }
    }
}
