package dev.spdmaker.lua;

import java.io.IOException;

/** Explicit participation of a Lua pack in a multiplayer room. */
enum LuaMultiplayerMode {
    CLIENT_ONLY("client_only"),
    HOST_ONLY("host_only"),
    BOTH_REQUIRED("both_required"),
    UNSUPPORTED("unsupported");

    final String id;

    LuaMultiplayerMode(String id) {
        this.id = id;
    }

    static LuaMultiplayerMode parse(Object value, String modId) throws IOException {
        if (!(value instanceof String)) {
            throw new IOException("multiplayer must be a string: " + modId);
        }
        for (LuaMultiplayerMode mode : values()) {
            if (mode.id.equals(value)) return mode;
        }
        throw new IOException("Unknown multiplayer mode '" + value + "': " + modId);
    }
}
