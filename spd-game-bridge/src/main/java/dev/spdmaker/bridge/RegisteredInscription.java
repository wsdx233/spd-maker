package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.RecallInscription;
import com.shatteredpixel.shatteredpixeldungeon.effects.Enchanting;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HolyTome;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.watabou.utils.Random;
import dev.spdmaker.api.ModRuntime;

/** Retains the exact ID and instance state instead of rebuilding a proxy from its Java class. */
public final class RegisteredInscription {
    private RegisteredInscription() { }

    public interface Tracker {
        void spdBridge$remember(Item item);
        Item spdBridge$remembered();
    }

    static void used(Hero hero, Item item) {
        int points = hero.pointsInTalent(Talent.RECALL_INSCRIPTION);
        if (points == 0) return;
        if (hero.heroClass == HeroClass.CLERIC) {
            RecallInscription.UsedItemTracker tracker = Buff.prolong(hero, RecallInscription.UsedItemTracker.class,
                    points == 2 ? 300f : 10f);
            tracker.item = item.getClass();
            if (tracker instanceof Tracker) ((Tracker) tracker).spdBridge$remember(item.duplicate().quantity(1));
        } else if (Random.Int(20) < 1 + points) {
            item.duplicate().quantity(1).collect();
            GLog.p(Messages.get(Talent.class, Talent.RECALL_INSCRIPTION.name() + ".refunded"));
        }
    }

    public static boolean available(Item item) {
        if (item == null) return false;
        String id = ContentBundles.id(item);
        dev.spdmaker.api.item.ItemSpec spec = id == null ? null : ModRuntime.itemSpec(id);
        return spec instanceof dev.spdmaker.api.item.ScrollSpec && item instanceof RegisteredScroll
                || spec instanceof dev.spdmaker.api.item.RunestoneSpec && item instanceof RegisteredRunestone;
    }

    public static Item remembered(RecallInscription.UsedItemTracker tracker) {
        return tracker instanceof Tracker ? ((Tracker) tracker).spdBridge$remembered() : null;
    }

    /** Returns true only for a registered inscription (including unavailable saved content). */
    public static boolean cast(RecallInscription spell, HolyTome tome, Hero hero) {
        RecallInscription.UsedItemTracker tracker = hero.buff(RecallInscription.UsedItemTracker.class);
        Item original = remembered(tracker);
        if (original == null) return false;
        if (!available(original)) return true;
        Item item = original.duplicate();
        item.setCurrent(hero);
        hero.sprite.operate(hero.pos);
        if (Authority.active()) RoomPrompts.useGeneratedInscription(hero, item, () -> use(item, hero));
        else {
            Enchanting.show(hero, item);
            use(item, hero);
        }
        spell.onSpellCast(tome, hero);
        tracker.detach();
        return true;
    }

    private static void use(Item item, Hero hero) {
        if (item instanceof RegisteredScroll) {
            RegisteredScroll scroll = (RegisteredScroll) item;
            scroll.anonymize();
            scroll.talentChance = 0;
            scroll.doRead();
        } else {
            ((RegisteredRunestone) item).recall(hero);
        }
    }
}
