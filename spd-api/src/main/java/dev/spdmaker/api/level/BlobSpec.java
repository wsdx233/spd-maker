package dev.spdmaker.api.level;

import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ActorHandle;

/** Immutable definition of a registered blob. */
public final class BlobSpec {
    @FunctionalInterface public interface CellTurn { void run(ActionContext ctx, int cell, int volume, ActorHandle actor); }

    public final String name;
    public final String description;
    public final int color;
    public final String particleStyle;
    public final int decay;
    public final CellTurn onCellTurn;

    private BlobSpec(Builder builder) {
        name = builder.name;
        description = builder.description;
        color = builder.color;
        particleStyle = builder.particleStyle;
        decay = builder.decay;
        onCellTurn = builder.onCellTurn;
    }

    public static final class Builder {
        private String name = null;
        private String description = null;
        private int color = 0xAAAAAA;
        private String particleStyle = "mist";
        private int decay = 1;
        private CellTurn onCellTurn = null;

        public Builder name(String value) { name = value; return this; }
        public Builder description(String value) { description = value; return this; }
        public Builder color(int value) { color = value; return this; }
        public Builder particleStyle(String value) { particleStyle = value; return this; }
        public Builder decay(int value) { decay = value; return this; }
        public Builder onCellTurn(CellTurn value) { onCellTurn = value; return this; }

        public BlobSpec build() {
            if (color < 0 || color > 0xFFFFFF || decay < 0 || !("mist".equals(particleStyle) || "smoke".equals(particleStyle) || "spark".equals(particleStyle))) throw new IllegalArgumentException("Invalid blob settings");
            return new BlobSpec(this);
        }
    }
}
