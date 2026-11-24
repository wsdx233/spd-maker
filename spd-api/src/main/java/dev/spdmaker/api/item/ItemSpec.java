package dev.spdmaker.api.item;

import dev.spdmaker.api.Names;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.HeroHandle;
import dev.spdmaker.api.world.ItemHandle;
import dev.spdmaker.api.world.Targeting;

import java.util.Objects;
import java.util.function.Predicate;

/** Shared resource, economy and targeting options for a fixed kind of registered item. */
public abstract class ItemSpec {
    public enum Kind { WEAPON, MISSILE, ARMOR, POTION, SCROLL, ARTIFACT, WAND, RING, FOOD, RUNESTONE, SPELL, TRINKET, ITEM }

    public final Kind kind;
    public final String texture;
    public final int dropWeight, shopWeight;
    /** A negative value keeps the native item price or alchemy energy. */
    public final int price, alchemyEnergy;
    public final Targeting targeting;
    public final Predicate<ItemHandle> itemFilter;

    protected ItemSpec(Kind kind, Builder<?> builder) {
        this.kind = Objects.requireNonNull(kind, "kind");
        texture = builder.texture;
        dropWeight = builder.dropWeight;
        shopWeight = builder.shopWeight;
        price = builder.price;
        alchemyEnergy = builder.alchemyEnergy;
        targeting = builder.targeting;
        itemFilter = builder.itemFilter;
        if (itemFilter != null && targeting != Targeting.ITEM) {
            throw new IllegalArgumentException("An item filter requires ITEM targeting");
        }
    }

    @FunctionalInterface
    public interface Effect {
        void run(ActionContext context, HeroHandle hero, ItemHandle item);
    }

    public abstract static class Builder<B extends Builder<B>> {
        private String texture;
        private int dropWeight, shopWeight, price = -1, alchemyEnergy = -1;
        private Targeting targeting = Targeting.NONE;
        private Predicate<ItemHandle> itemFilter;

        protected Builder() { }
        protected abstract B self();
        public abstract ItemSpec build();

        public B texture(String path) {
            if (path != null && (!Names.isResourcePath(path) || !path.endsWith(".png"))) {
                throw new IllegalArgumentException("Expected a mod-relative PNG path: " + path);
            }
            texture = path;
            return self();
        }
        public B dropWeight(int value) { dropWeight = atLeast(value, 0, "dropWeight"); return self(); }
        public B shopWeight(int value) { shopWeight = atLeast(value, 0, "shopWeight"); return self(); }
        public B price(int value) { price = atLeast(value, -1, "price"); return self(); }
        public B alchemyEnergy(int value) { alchemyEnergy = atLeast(value, -1, "alchemyEnergy"); return self(); }
        public B targeting(Targeting value) { targeting = Objects.requireNonNull(value, "targeting"); return self(); }
        public B itemFilter(Predicate<ItemHandle> value) { itemFilter = value; return self(); }

        private static int atLeast(int value, int min, String key) {
            if (value < min) throw new IllegalArgumentException(key + " must be at least " + min);
            return value;
        }
    }
}
