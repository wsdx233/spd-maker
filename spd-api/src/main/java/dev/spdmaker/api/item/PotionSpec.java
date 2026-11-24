package dev.spdmaker.api.item;

import dev.spdmaker.api.Names;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ItemHandle;

/** A potion's native drinking and impact behavior. */
public final class PotionSpec extends ItemSpec {
    public enum Style { DRINKABLE, THROWABLE, BOTH, BREW, ELIXIR }

    @FunctionalInterface
    public interface Shatter { void run(ActionContext ctx, int cell, ItemHandle item); }

    public final Style style;
    public final boolean harmful, identifiedByDefault;
    public final String exoticId;
    public final float talentFactor;
    public final Effect onDrink;
    public final Shatter onShatter;

    private PotionSpec(Builder b) {
        super(Kind.POTION, b);
        style = b.style;
        harmful = b.harmful;
        identifiedByDefault = b.identified == null ? style == Style.BREW || style == Style.ELIXIR : b.identified;
        exoticId = b.exoticId;
        talentFactor = b.talentFactor;
        onDrink = b.onDrink;
        onShatter = b.onShatter;
    }

    public static Builder builder() { return new Builder(); }

    public static final class Builder extends ItemSpec.Builder<Builder> {
        private Style style = Style.DRINKABLE;
        private boolean harmful;
        private Boolean identified;
        private String exoticId;
        private float talentFactor = 1;
        private Effect onDrink;
        private Shatter onShatter;

        @Override protected Builder self() { return this; }
        public Builder style(Style value) { style = java.util.Objects.requireNonNull(value, "style"); return this; }
        public Builder harmful(boolean value) { harmful = value; return this; }
        public Builder identifiedByDefault(boolean value) { identified = value; return this; }
        public Builder exoticId(String value) {
            if (value != null && !Names.isQualifiedId(value)) throw new IllegalArgumentException("Invalid exotic ID: " + value);
            exoticId = value;
            return this;
        }
        public Builder talentFactor(float value) {
            if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException("Invalid potion talent factor");
            talentFactor = value;
            return this;
        }
        public Builder onDrink(Effect callback) { onDrink = callback; return this; }
        public Builder onShatter(Shatter callback) { onShatter = callback; return this; }
        public PotionSpec build() { return new PotionSpec(this); }
    }
}
