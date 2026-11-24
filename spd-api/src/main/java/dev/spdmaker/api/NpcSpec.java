package dev.spdmaker.api;

import dev.spdmaker.api.level.FloorSpec;
import dev.spdmaker.api.level.RoomSpec;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ActorHandle;
import dev.spdmaker.api.world.HeroHandle;

/** A neutral character with optional automatic placement on a newly generated floor. */
public final class NpcSpec {
    @FunctionalInterface public interface Interaction {
        void interact(ActionContext ctx, HeroHandle hero, ActorHandle npc);
    }

    public static final class Spawn {
        public final int depth, branch;
        /** Null allows any suitable cell. An explicit kind requires a room of that kind. */
        public final RoomSpec.Kind roomKind;

        public Spawn(int depth, int branch, RoomSpec.Kind roomKind) {
            if (depth < 1 || depth > FloorSpec.MAX_DEPTH || branch < 0 || branch > FloorSpec.MAX_BRANCH) {
                throw new IllegalArgumentException("Invalid NPC spawn: " + depth + " / " + branch);
            }
            this.depth = depth;
            this.branch = branch;
            this.roomKind = roomKind;
        }
    }

    public final SpriteSpec sprite;
    public final Spawn spawn;
    public final boolean invulnerable;
    /** Optional qualified key for the mod's quest state. */
    public final String questId;
    public final Interaction onInteract;

    private NpcSpec(Builder b) {
        sprite = b.sprite;
        spawn = b.spawn;
        invulnerable = b.invulnerable;
        questId = b.questId;
        onInteract = b.onInteract;
    }

    public static Builder builder() { return new Builder(); }

    public static final class Builder {
        private SpriteSpec sprite;
        private Spawn spawn;
        private boolean invulnerable = true;
        private String questId;
        private Interaction onInteract;

        public Builder sprite(SpriteSpec value) { sprite = value; return this; }
        public Builder spawn(Spawn value) { spawn = value; return this; }
        public Builder spawn(int depth, int branch, RoomSpec.Kind kind) { return spawn(new Spawn(depth, branch, kind)); }
        public Builder invulnerable(boolean value) { invulnerable = value; return this; }
        public Builder questId(String value) {
            if (value != null && !Names.isQualifiedId(value)) throw new IllegalArgumentException("Invalid quest ID: " + value);
            questId = value;
            return this;
        }
        public Builder onInteract(Interaction value) { onInteract = value; return this; }
        public NpcSpec build() { return new NpcSpec(this); }
    }
}
