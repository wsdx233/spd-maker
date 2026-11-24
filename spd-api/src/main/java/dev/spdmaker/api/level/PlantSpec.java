package dev.spdmaker.api.level;

import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ActorHandle;
import dev.spdmaker.api.Names;

/** Immutable definition of a registered plant. */
public final class PlantSpec {
    @FunctionalInterface public interface Trigger { void run(ActionContext ctx, int cell, ActorHandle actor); }

    public final String name;
    public final String description;
    public final String plantTexture;
    public final String seedTexture;
    public final int image;
    public final int seedImage;
    public final float dropWeight;
    public final String alchemyPotion;
    public final Trigger onTrigger;

    private PlantSpec(Builder builder) {
        name = builder.name;
        description = builder.description;
        plantTexture = builder.plantTexture;
        seedTexture = builder.seedTexture;
        image = builder.image;
        seedImage = builder.seedImage;
        dropWeight = builder.dropWeight;
        alchemyPotion = builder.alchemyPotion;
        onTrigger = builder.onTrigger;
    }

    public static final class Builder {
        private String name = null;
        private String description = null;
        private String plantTexture = null;
        private String seedTexture = null;
        private int image = 0;
        private int seedImage = -1;
        private float dropWeight = 0;
        private String alchemyPotion = null;
        private Trigger onTrigger = null;

        public Builder name(String value) { name = value; return this; }
        public Builder description(String value) { description = value; return this; }
        public Builder plantTexture(String value) { plantTexture = value; return this; }
        public Builder seedTexture(String value) { seedTexture = value; return this; }
        public Builder image(int value) { image = value; return this; }
        public Builder seedImage(int value) { seedImage = value; return this; }
        public Builder dropWeight(float value) { dropWeight = value; return this; }
        public Builder alchemyPotion(String value) { alchemyPotion = value; return this; }
        public Builder onTrigger(Trigger value) { onTrigger = value; return this; }

        public PlantSpec build() {
            if (image < 0 || image > 15 || seedImage < -1 || !Float.isFinite(dropWeight) || dropWeight < 0 || alchemyPotion != null && !Names.isQualifiedId(alchemyPotion)) throw new IllegalArgumentException("Invalid plant settings");
            return new PlantSpec(this);
        }
    }
}
