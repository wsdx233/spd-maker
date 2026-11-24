package dev.spdmaker.api.item;

import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ActorHandle;
import dev.spdmaker.api.world.HeroHandle;
import dev.spdmaker.api.world.ItemHandle;
import dev.spdmaker.api.world.Targeting;

import java.util.Objects;
import java.util.function.Predicate;

/** Shared callback signatures and a declaration for an extra equipment action. */
public final class EquipmentEffects {
    private EquipmentEffects() { }

    @FunctionalInterface public interface Damage {
        int apply(ActionContext context, ActorHandle attacker, ActorHandle defender, int amount, ItemHandle item);
    }
    @FunctionalInterface public interface Roll {
        int apply(ActionContext context, ActorHandle owner, int amount, ItemHandle item);
    }
    @FunctionalInterface public interface AttackRoll {
        float apply(ActionContext context, ActorHandle attacker, ActorHandle defender, float accuracy, ItemHandle item);
    }
    @FunctionalInterface public interface Activate {
        void run(ActionContext context, HeroHandle hero, ItemHandle item, Object target);
    }
    @FunctionalInterface public interface CellEffect {
        void run(ActionContext context, HeroHandle hero, int cell, ItemHandle item);
    }
    @FunctionalInterface public interface BattlemageHit {
        void run(ActionContext context, HeroHandle hero, ActorHandle target, int amount, ItemHandle item);
    }
    @FunctionalInterface public interface MissileHit {
        void run(ActionContext context, HeroHandle hero, ActorHandle target, int cell, ItemHandle item);
    }
    @FunctionalInterface public interface Text {
        String get(ItemHandle item);
    }
    @FunctionalInterface public interface TextEffect {
        String get(ActionContext context, ItemHandle item);
    }
    @FunctionalInterface public interface LootEffect {
        ItemHandle roll(ActionContext context, HeroHandle hero, ItemHandle loot, String category, int tier, ItemHandle item);
    }
    @FunctionalInterface public interface MobEffect {
        void run(ActionContext context, HeroHandle hero, ActorHandle mob, ItemHandle item);
    }

    /** Target is null, the hero, a cell number, or an ItemHandle, according to targeting. */
    public static final class Action {
        public final String key;
        public final Targeting targeting;
        public final Predicate<ItemHandle> itemFilter;
        public final float time;

        public Action(String key, Targeting targeting, Predicate<ItemHandle> itemFilter, float time) {
            if (key == null || !key.matches("[A-Za-z][A-Za-z0-9_]{0,63}")) {
                throw new IllegalArgumentException("Invalid equipment action key: " + key);
            }
            if (!Float.isFinite(time) || time < 0) throw new IllegalArgumentException("Invalid action time");
            this.key = key;
            this.targeting = Objects.requireNonNull(targeting, "targeting");
            this.itemFilter = itemFilter == null ? null : targeting.itemFilter(itemFilter);
            this.time = time;
        }

        public Action(String key, float time) { this(key, Targeting.NONE, null, time); }
    }

    @FunctionalInterface public interface ActionEffect {
        void run(ActionContext context, HeroHandle hero, String action, ItemHandle item, Object target);
    }

    static int nonnegative(int value) {
        if (value < 0) throw new IllegalArgumentException("Expected a nonnegative value: " + value);
        return value;
    }

    static float nonnegative(float value) {
        if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException("Expected a finite nonnegative value: " + value);
        return value;
    }

    static int tier(int value) {
        if (value < 1 || value > 5) throw new IllegalArgumentException("Equipment tier must be 1–5");
        return value;
    }

    static void range(int min, int max) {
        if (min >= 0 && max >= 0 && min > max) throw new IllegalArgumentException("Minimum exceeds maximum");
    }

    static java.util.List<Action> actions(java.util.List<Action> actions) {
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Action action : actions) {
            if (!seen.add(action.key) || action.key.matches("EQUIP|UNEQUIP|DROP|THROW|ABILITY|DETACH|ZAP")) {
                throw new IllegalArgumentException("Reserved or duplicate action key: " + action.key);
            }
        }
        return java.util.List.copyOf(actions);
    }
}
