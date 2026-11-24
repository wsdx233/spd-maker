package dev.spdmaker.api.world;

import dev.spdmaker.api.ModState;
import dev.spdmaker.api.Names;

/** Capabilities available during a gameplay callback. */
public interface ActionContext {
    String modId();
    World world();
    default HeroHandle hero() { return world().hero(); }
    ActorHandle actor();
    GameRandom rng();
    ModState state();
    default String id(String localId) {
        String id = modId() + ":" + localId;
        if (localId == null || !Names.isQualifiedId(id)) throw new IllegalArgumentException("Invalid local ID: " + localId);
        return id;
    }
}
