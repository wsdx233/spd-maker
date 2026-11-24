package dev.spdmaker.api.world;

import java.util.Objects;
import java.util.function.Predicate;

/** The kind of target an action requests. Item filters are evaluated against the current inventory. */
public enum Targeting {
    NONE, SELF, CELL, ITEM;

    public Predicate<ItemHandle> itemFilter(Predicate<ItemHandle> filter) {
        if (this != ITEM) throw new IllegalStateException("Only item targeting accepts an item filter");
        return Objects.requireNonNull(filter, "filter");
    }
}
