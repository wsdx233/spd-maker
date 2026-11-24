package dev.spdmaker.api.level;

import dev.spdmaker.api.Names;
import dev.spdmaker.api.world.GameRandom;

/** Generation-time context. The floor is not active yet; all changes go through the room editor. */
public interface RoomContext {
    String modId();
    int depth();
    int branch();
    /** The seeded floor stream, available only during the callback. */
    GameRandom rng();

    default String id(String localId) {
        String id = modId() + ":" + localId;
        if (localId == null || !Names.isQualifiedId(id)) throw new IllegalArgumentException("Invalid local ID: " + localId);
        return id;
    }
}
