package dev.spdmaker.api.item;

import dev.spdmaker.api.world.Targeting;

public final class RunestoneSpec extends ItemSpec {
    public final TargetedItemEffect onActivate;

    private RunestoneSpec(Builder b) {
        super(Kind.RUNESTONE, b);
        onActivate = b.onActivate;
    }

    public static Builder builder() { return new Builder(); }

    public static final class Builder extends ItemSpec.Builder<Builder> {
        private TargetedItemEffect onActivate;

        public Builder() { targeting(Targeting.CELL); }
        @Override protected Builder self() { return this; }
        public Builder onActivate(TargetedItemEffect callback) { onActivate = callback; return this; }
        public RunestoneSpec build() { return new RunestoneSpec(this); }
    }
}
