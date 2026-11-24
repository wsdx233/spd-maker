package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.hero.HeroEffects;
import dev.spdmaker.api.hero.HeroSpec;
import dev.spdmaker.api.hero.SubclassSpec;
import dev.spdmaker.api.hero.TalentSpec;
import dev.spdmaker.api.world.ActionContext;

/** Dispatches hero-class and learned-talent effects on authoritative gameplay only. */
public final class HeroActions {
    public enum ItemUse { FOOD, POTION, SCROLL, IDENTIFIED, WAND, ARTIFACT }
    private static final ThreadLocal<Boolean> DAMAGE = new ThreadLocal<>();
    private HeroActions() { }

    public static Item currentItem() { return ItemAccess.current(); }

    // Access a protected engine field without an accessor mixin class, which cannot be loaded in AOT.
    private abstract static class ItemAccess extends Item {
        static Item current() { return curItem; }
    }

    public interface Initializable {
        boolean spdBridge$takeInit();
        void spdBridge$markInit();
    }

    static boolean enabled(Hero hero) {
        return hero != null && hero == Dungeon.hero && Dungeon.level != null && MirrorBundles.active() == null
                && (Authority.active() || !NativePlay.active());
    }

    static ActionContext context(Hero hero, String id) {
        return GameWorld.context(id.substring(0, id.indexOf(':')), hero, null);
    }

    public static void init(Hero hero) {
        if (!enabled(hero) || !((Initializable) hero).spdBridge$takeInit()) return;
        HeroSpec spec = HeroArchetypes.spec(hero);
        if (spec != null) effect(hero, HeroArchetypes.id(hero), spec.onInit);
    }

    static void levelUp(Hero hero) {
        HeroSpec spec = HeroArchetypes.spec(hero);
        if (spec != null && enabled(hero)) effect(hero, HeroArchetypes.id(hero), spec.onLevelUp);
    }

    static void turn(Hero hero) {
        if (!enabled(hero)) return;
        HeroSpec spec = HeroArchetypes.spec(hero);
        if (spec != null) effect(hero, HeroArchetypes.id(hero), spec.onTurn);
        for (HeroTalents.Learned talent : HeroTalents.learned(hero)) {
            if (talent.spec.onTurn != null) {
                ActionContext ctx = context(hero, talent.id);
                ConsumableUse.run(() -> talent.spec.onTurn.run(ctx, ctx.hero(), talent.points));
            }
        }
    }

    public static void item(Hero hero, Item item, ItemUse action) {
        if (!enabled(hero)) return;
        for (HeroTalents.Learned talent : HeroTalents.learned(hero)) {
            TalentSpec spec = talent.spec;
            HeroEffects.ItemEffect effect;
            switch (action) {
                case FOOD: effect = spec.onFoodEaten; break;
                case POTION: effect = spec.onPotionUsed; break;
                case SCROLL: effect = spec.onScrollUsed; break;
                case IDENTIFIED: effect = spec.onItemIdentified; break;
                case WAND: effect = spec.onWandZap; break;
                default: effect = spec.onArtifactUsed; break;
            }
            if (effect != null) {
                ActionContext ctx = context(hero, talent.id);
                ConsumableUse.run(() -> effect.run(ctx, ctx.hero(), talent.points, GameWorld.item(item)));
            }
        }
    }

    static int damage(Hero hero, Char other, int amount, boolean outgoing) {
        if (amount < 0 || !enabled(hero) || ModRuntime.talents().isEmpty() && ModRuntime.subclasses().isEmpty()
                || DAMAGE.get() != null) return amount;
        DAMAGE.set(true);
        try {
            for (HeroTalents.Learned talent : HeroTalents.learned(hero)) {
                amount = damage(hero, other, amount, talent.id, talent.points,
                        outgoing ? talent.spec.onMeleeAttack : talent.spec.onDamageTaken);
            }
            String id = HeroArchetypes.subclassId(hero);
            SubclassSpec spec = ModRuntime.subclass(id);
            return spec == null ? amount : damage(hero, other, amount, id, 1,
                    outgoing ? spec.onMeleeAttack : spec.onDamageTaken);
        } finally { DAMAGE.remove(); }
    }

    private static int damage(Hero hero, Char other, int amount, String id, int points, HeroEffects.Damage effect) {
        if (effect == null) return amount;
        ActionContext ctx = context(hero, id);
        try { return Math.max(0, effect.apply(ctx, ctx.hero(), GameWorld.actor(other), amount, points)); }
        catch (RuntimeException e) {
            com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon.reportException(e);
            return amount;
        }
    }

    public static void kill(Hero hero, Char victim) {
        if (!enabled(hero) || hero == victim || victim.isAlive()) return;
        for (HeroTalents.Learned talent : HeroTalents.learned(hero)) kill(hero, victim, talent.id, talent.points, talent.spec.onKill);
        String id = HeroArchetypes.subclassId(hero);
        SubclassSpec spec = ModRuntime.subclass(id);
        if (spec != null) kill(hero, victim, id, 1, spec.onKill);
    }

    private static void kill(Hero hero, Char victim, String id, int points, HeroEffects.Kill effect) {
        if (effect == null) return;
        ActionContext ctx = context(hero, id);
        ConsumableUse.run(() -> effect.run(ctx, ctx.hero(), GameWorld.actor(victim), points));
    }

    private static void effect(Hero hero, String id, HeroEffects.Effect effect) {
        if (effect == null) return;
        ActionContext ctx = context(hero, id);
        ConsumableUse.run(() -> effect.run(ctx, ctx.hero()));
    }
}
