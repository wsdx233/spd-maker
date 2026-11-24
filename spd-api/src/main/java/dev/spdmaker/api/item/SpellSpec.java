package dev.spdmaker.api.item;

public final class SpellSpec extends ItemSpec {
    public final TargetedItemEffect onActivate;

    private SpellSpec(Builder b) {
        super(Kind.SPELL, b);
        onActivate = b.onActivate;
    }

    public static Builder builder() { return new Builder(); }

    public static final class Builder extends ItemSpec.Builder<Builder> {
        private TargetedItemEffect onActivate;

        @Override protected Builder self() { return this; }
        public Builder onActivate(TargetedItemEffect callback) { onActivate = callback; return this; }
        public SpellSpec build() { return new SpellSpec(this); }
    }
}
