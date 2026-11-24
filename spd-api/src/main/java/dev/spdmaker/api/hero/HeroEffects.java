package dev.spdmaker.api.hero;

import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ActorHandle;
import dev.spdmaker.api.world.HeroHandle;
import dev.spdmaker.api.world.ItemHandle;
import dev.spdmaker.api.world.Targeting;

import java.util.Objects;

/** Portable hooks shared by classes, talents, subclasses and armor abilities. */
public final class HeroEffects {
    private HeroEffects() { }

    @FunctionalInterface public interface Effect { void run(ActionContext ctx, HeroHandle hero); }
    @FunctionalInterface public interface Points { void run(ActionContext ctx, HeroHandle hero, int points); }
    @FunctionalInterface public interface Damage { int apply(ActionContext ctx, HeroHandle hero, ActorHandle other, int damage, int points); }
    @FunctionalInterface public interface ItemEffect { void run(ActionContext ctx, HeroHandle hero, int points, ItemHandle item); }
    @FunctionalInterface public interface Kill { void run(ActionContext ctx, HeroHandle hero, ActorHandle victim, int points); }
    @FunctionalInterface public interface Cast { void run(ActionContext ctx, HeroHandle hero, Object target, int points); }
    @FunctionalInterface public interface Activate { void run(ActionContext ctx, HeroHandle hero, int targetCell); }
    @FunctionalInterface public interface Description { String get(ActionContext ctx, HeroHandle hero, int points); }

    public static final class Skill {
        public final String icon;
        public final int cooldown;
        public final Targeting targeting;
        public final Cast onCast;

        public Skill(String icon, int cooldown, Targeting targeting, Cast onCast) {
            this.icon = HeroSpec.icon(icon);
            if (cooldown < 0 || cooldown > 1_000_000) throw new IllegalArgumentException("Invalid skill cooldown");
            this.cooldown = cooldown;
            this.targeting = Objects.requireNonNull(targeting, "targeting");
            if (targeting == Targeting.ITEM) throw new IllegalArgumentException("Hero skills cannot target items");
            this.onCast = Objects.requireNonNull(onCast, "onCast");
        }
    }
}
