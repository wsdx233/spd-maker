package dev.spdmaker.api.world;

import java.util.Objects;

/** An item offered by a mod shop, at a fixed price in gold. */
public final class ShopEntry {
    public final String itemId;
    public final int price;
    public final ItemOptions options;

    public ShopEntry(String itemId, int price, ItemOptions options) {
        if (price < 0) throw new IllegalArgumentException("Shop price must not be negative");
        this.itemId = Objects.requireNonNull(itemId, "itemId");
        this.price = price;
        this.options = Objects.requireNonNull(options, "options");
    }

    public ShopEntry(String itemId, int price) { this(itemId, price, ItemOptions.DEFAULT); }
}
