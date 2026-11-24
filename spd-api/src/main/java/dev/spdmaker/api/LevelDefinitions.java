package dev.spdmaker.api;

import dev.spdmaker.api.level.BlobSpec;
import dev.spdmaker.api.level.FloorSpec;
import dev.spdmaker.api.level.PlantSpec;
import dev.spdmaker.api.level.RoomSpec;
import dev.spdmaker.api.level.TrapSpec;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** Floor content follows the same immutable revision boundary as the other portable declarations. */
final class LevelDefinitions {
    static final LevelDefinitions EMPTY = new LevelDefinitions(Collections.emptyMap());
    final Map<String, FloorSpec> floors;
    final Map<String, RoomSpec> rooms;
    final Map<String, TrapSpec> traps;
    final Map<String, PlantSpec> plants;
    final Map<String, BlobSpec> blobs;

    LevelDefinitions(Map<String, ModContext> contexts) {
        floors = merge(contexts, mod -> mod.floors);
        Map<Integer, String> branches = new LinkedHashMap<>();
        for (FloorSpec floor : floors.values()) {
            if (branches.containsKey(floor.branch) && !Objects.equals(branches.get(floor.branch), floor.branchId)) {
                throw new IllegalArgumentException("Conflicting floor branch " + floor.branch + ": "
                        + branches.get(floor.branch) + " and " + floor.branchId);
            }
            branches.put(floor.branch, floor.branchId);
        }
        rooms = merge(contexts, mod -> mod.rooms);
        traps = merge(contexts, mod -> mod.traps);
        plants = merge(contexts, mod -> mod.plants);
        blobs = merge(contexts, mod -> mod.blobs);
    }

    private static <T> Map<String, T> merge(Map<String, ModContext> contexts, Function<ModContext, Map<String, T>> select) {
        Map<String, T> result = new LinkedHashMap<>();
        for (ModContext mod : contexts.values()) result.putAll(select.apply(mod));
        return Collections.unmodifiableMap(result);
    }
}
