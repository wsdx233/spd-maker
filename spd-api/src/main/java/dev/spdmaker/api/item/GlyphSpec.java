package dev.spdmaker.api.item;

public final class GlyphSpec extends AffixSpec {
    private GlyphSpec(Builder builder) { super(builder); }

    public static Builder builder() { return new Builder(); }

    public static final class Builder extends AffixSpec.Builder<Builder> {
        @Override protected Builder self() { return this; }
        public GlyphSpec build() { return new GlyphSpec(this); }
    }
}
