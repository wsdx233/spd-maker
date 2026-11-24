package dev.spdmaker.api.item;

public final class FoodSpec extends ItemSpec {
    public final float hungerValue, eatTime;
    public final Effect onEat;

    private FoodSpec(Builder b) {
        super(Kind.FOOD, b);
        hungerValue = b.hungerValue;
        eatTime = b.eatTime;
        onEat = b.onEat;
    }

    public static Builder builder() { return new Builder(); }

    public static final class Builder extends ItemSpec.Builder<Builder> {
        private float hungerValue = 300, eatTime = 3;
        private Effect onEat;

        @Override protected Builder self() { return this; }
        public Builder hungerValue(float value) {
            if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException("Invalid hunger value");
            hungerValue = value;
            return this;
        }
        public Builder eatTime(float value) {
            if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException("Invalid eating time");
            eatTime = value;
            return this;
        }
        public Builder onEat(Effect callback) { onEat = callback; return this; }
        public FoodSpec build() { return new FoodSpec(this); }
    }
}
