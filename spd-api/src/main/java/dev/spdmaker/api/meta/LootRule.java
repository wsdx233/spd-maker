package dev.spdmaker.api.meta;

import dev.spdmaker.api.Names;
import java.util.Locale;
import java.util.Set;

/** Adds a weighted entry to a native generator pool (tier-specific for weapons and missiles). */
public final class LootRule {
    private static final Set<String> POOLS = Set.of("wep_t1", "wep_t2", "wep_t3", "wep_t4", "wep_t5",
            "mis_t1", "mis_t2", "mis_t3", "mis_t4", "mis_t5", "armor", "potion", "scroll", "wand",
            "ring", "artifact", "seed", "stone", "food", "trinket");
    public final String poolCategory, itemId;
    public final int weight;

    public LootRule(String poolCategory, String itemId, int weight) {
        String pool = poolCategory.toLowerCase(Locale.ROOT);
        if (!POOLS.contains(pool) || !Names.isQualifiedId(itemId) || weight <= 0) {
            throw new IllegalArgumentException("Invalid loot pool entry: " + poolCategory + "/" + itemId);
        }
        this.poolCategory = pool;
        this.itemId = itemId;
        this.weight = weight;
    }
}
