package dev.spdmaker.api.item;

import dev.spdmaker.api.Names;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.HeroHandle;
import dev.spdmaker.api.world.ItemHandle;

public final class ScrollSpec extends ItemSpec {
    @FunctionalInterface public interface TargetCell {
        void run(ActionContext ctx, HeroHandle hero, int cell, ItemHandle item);
    }
    @FunctionalInterface public interface TargetItem {
        void run(ActionContext ctx, HeroHandle hero, ItemHandle target, ItemHandle item);
    }

    public final boolean identifiedByDefault;
    public final String exoticId, runestoneId;
    public final float talentFactor;
    public final Effect onRead;
    public final TargetCell onTargetCell;
    public final TargetItem onTargetItem;

    private ScrollSpec(Builder b) {
        super(Kind.SCROLL, b);
        identifiedByDefault = b.identifiedByDefault;
        exoticId = b.exoticId;
        runestoneId = b.runestoneId;
        talentFactor = b.talentFactor;
        onRead = b.onRead;
        onTargetCell = b.onTargetCell;
        onTargetItem = b.onTargetItem;
    }

    public static Builder builder() { return new Builder(); }

    public static final class Builder extends ItemSpec.Builder<Builder> {
        private boolean identifiedByDefault;
        private String exoticId, runestoneId;
        private float talentFactor = 1;
        private Effect onRead;
        private TargetCell onTargetCell;
        private TargetItem onTargetItem;

        @Override protected Builder self() { return this; }
        public Builder identifiedByDefault(boolean value) { identifiedByDefault = value; return this; }
        public Builder exoticId(String value) {
            if (value != null && !Names.isQualifiedId(value)) throw new IllegalArgumentException("Invalid exotic ID: " + value);
            exoticId = value;
            return this;
        }
        public Builder runestoneId(String value) {
            if (value != null && !Names.isQualifiedId(value)) throw new IllegalArgumentException("Invalid runestone ID: " + value);
            runestoneId = value;
            return this;
        }
        public Builder talentFactor(float value) {
            if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException("Invalid scroll talent factor");
            talentFactor = value;
            return this;
        }
        public Builder onRead(Effect callback) { onRead = callback; return this; }
        public Builder onTargetCell(TargetCell callback) { onTargetCell = callback; return this; }
        public Builder onTargetItem(TargetItem callback) { onTargetItem = callback; return this; }
        public ScrollSpec build() { return new ScrollSpec(this); }
    }
}
