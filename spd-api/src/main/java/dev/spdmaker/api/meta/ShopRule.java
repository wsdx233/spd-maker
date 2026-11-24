package dev.spdmaker.api.meta;

import dev.spdmaker.api.Names;

/** An extra item offered by a chapter shop; chapters are numbered from one. */
public final class ShopRule {
    public final int chapter, price;
    public final float chance;
    public final String itemId;

    public ShopRule(int chapter, String itemId, float chance, int price) {
        if (chapter < 1 || !Names.isQualifiedId(itemId) || !(chance >= 0 && chance <= 1) || price < 0) {
            throw new IllegalArgumentException("Invalid shop entry: " + chapter + "/" + itemId);
        }
        this.chapter = chapter;
        this.itemId = itemId;
        this.chance = chance;
        this.price = price;
    }
}
