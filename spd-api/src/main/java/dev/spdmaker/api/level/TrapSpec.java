package dev.spdmaker.api.level;

import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ActorHandle;

/** Immutable definition of a registered trap. */
public final class TrapSpec {
    @FunctionalInterface public interface Trigger { void run(ActionContext ctx, int cell, ActorHandle actor); }

    public final String name;
    public final String description;
    public final int color;
    public final int shape;
    public final String texture;
    public final boolean visible;
    public final boolean searchable;
    public final int minDepth;
    public final int maxDepth;
    public final float weight;
    public final Trigger onTrigger;

    private TrapSpec(Builder builder) {
        name = builder.name;
        description = builder.description;
        color = builder.color;
        shape = builder.shape;
        texture = builder.texture;
        visible = builder.visible;
        searchable = builder.searchable;
        minDepth = builder.minDepth;
        maxDepth = builder.maxDepth;
        weight = builder.weight;
        onTrigger = builder.onTrigger;
    }

    public static final class Builder {
        private String name = null;
        private String description = null;
        private int color = 0;
        private int shape = 0;
        private String texture = null;
        private boolean visible = false;
        private boolean searchable = true;
        private int minDepth = 1;
        private int maxDepth = Integer.MAX_VALUE;
        private float weight = 0;
        private Trigger onTrigger = null;

        public Builder name(String value) { name = value; return this; }
        public Builder description(String value) { description = value; return this; }
        public Builder color(int value) { color = value; return this; }
        public Builder shape(int value) { shape = value; return this; }
        public Builder texture(String value) { texture = value; return this; }
        public Builder visible(boolean value) { visible = value; return this; }
        public Builder searchable(boolean value) { searchable = value; return this; }
        public Builder weight(float value) { weight = value; return this; }
        public Builder onTrigger(Trigger value) { onTrigger = value; return this; }
        public Builder depths(int min, int max) { minDepth = min; maxDepth = max; return this; }

        public TrapSpec build() {
            if (color < 0 || color > 8 || shape < 0 || shape > 6 || minDepth < 1 || maxDepth < minDepth || !Float.isFinite(weight) || weight < 0) throw new IllegalArgumentException("Invalid trap settings");
            return new TrapSpec(this);
        }
    }
}
