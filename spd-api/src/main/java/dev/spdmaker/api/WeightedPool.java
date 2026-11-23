package dev.spdmaker.api;

import java.util.ArrayList;
import java.util.List;

/** An additive pool. The original game result has weight 100 in each configured pool. */
final class WeightedPool<T> {
    private static final int VANILLA_WEIGHT = 100;
    private final List<T> values = new ArrayList<>();
    private final List<Integer> limits = new ArrayList<>();
    private int total = VANILLA_WEIGHT;

    void add(T value, int weight) {
        if (weight <= 0 || weight > Integer.MAX_VALUE - total) {
            throw new IllegalArgumentException("Invalid total drop/spawn pool weight");
        }
        total += weight;
        values.add(value);
        limits.add(total);
    }

    T choose(ModRuntime.Roll random) {
        if (values.isEmpty()) return null;
        int draw = random.nextInt(total);
        if (draw < VANILLA_WEIGHT) return null;
        for (int i = 0; i < limits.size(); i++) {
            if (draw < limits.get(i)) return values.get(i);
        }
        throw new IllegalArgumentException("Roll must be less than its exclusive upper bound");
    }
}
