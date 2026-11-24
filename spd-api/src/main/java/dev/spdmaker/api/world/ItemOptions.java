package dev.spdmaker.api.world;

/** Overrides applied to a newly created item; quickslot indices are zero-based. */
public final class ItemOptions {
    public static final ItemOptions DEFAULT = new ItemOptions(1, 0, null, null, -1);

    public final int quantity;
    public final int level;
    /** Null preserves vanilla identification behavior. */
    public final Boolean identified;
    /** Null preserves the item's initial curse. */
    public final Boolean cursed;
    /** -1 leaves quickslot placement to vanilla. */
    public final int quickslot;

    public ItemOptions(int quantity, int level, Boolean identified, Boolean cursed, int quickslot) {
        if (quantity < 1) throw new IllegalArgumentException("quantity must be positive");
        if (quickslot < -1) throw new IllegalArgumentException("quickslot must be -1 or a nonnegative index");
        this.quantity = quantity;
        this.level = level;
        this.identified = identified;
        this.cursed = cursed;
        this.quickslot = quickslot;
    }
}
