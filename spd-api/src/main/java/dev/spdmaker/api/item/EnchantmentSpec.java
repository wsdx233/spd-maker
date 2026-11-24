package dev.spdmaker.api.item;

public final class EnchantmentSpec extends AffixSpec {
    private EnchantmentSpec(Builder builder) { super(builder); }

    public static Builder builder() { return new Builder(); }

    public static final class Builder extends AffixSpec.Builder<Builder> {
        @Override protected Builder self() { return this; }
        public EnchantmentSpec build() { return new EnchantmentSpec(this); }
    }
}
