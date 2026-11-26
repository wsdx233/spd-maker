package dev.spdmaker.lua;

import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ResourceSource;
import dev.spdmaker.api.SpdMod;

import java.util.List;
import java.util.Map;

/** The production registry freezes once per process; install independent fixtures on that registry. */
final class LuaTestRegistry {
    private static boolean frozen;

    private LuaTestRegistry() { }

    static synchronized void install(String id, SpdMod mod, ResourceSource source) {
        if (!frozen) {
            ModRuntime.load(id, mod, source);
            freeze();
        } else {
            ModRuntime.replaceMods(Map.of(), List.of(ModRuntime.prepareMod(id, mod, source)));
        }
    }

    static synchronized void freeze() {
        if (frozen) return;
        ModRuntime.freeze();
        frozen = true;
    }
}
