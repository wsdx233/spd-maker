package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Blindness;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Invisibility;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.UnstableSpellbook;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.watabou.noosa.audio.Sample;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.item.ScrollSpec;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ItemHandle;

import java.util.ArrayList;

public final class RegisteredScroll extends Scroll implements ContentBundles.Content, ItemArtVisibility {
    private final ItemContent content = new ItemContent("scroll");
    private ConsumableUse.Presentation room;
    private boolean maskedAnonymous;

    public RegisteredScroll() { this(null); }
    public RegisteredScroll(String id) { content.bind(this, id, ItemSpriteSheet.SCROLL_HOLDER); }
    private ScrollSpec spec() { return content.spec(ScrollSpec.class); }
    @Override public String contentId() { return content.id(); }
    @Override public ModState state() { return content.state(); }
    @Override public boolean isSimilar(Item item) { return content.similar(item); }
    @Override public void reset() {
        super.reset();
        if (content != null) content.bind(this, contentId(), ItemSpriteSheet.SCROLL_HOLDER);
    }
    @Override public boolean isKnown() {
        if (room != null) return room.known;
        ScrollSpec spec = spec();
        return anonymous || spec != null && ModIdentification.known(contentId(), spec.identifiedByDefault);
    }
    @Override public void setKnown() { identify(true); }
    @Override public Item identify(boolean byHero) {
        if (!anonymous && !content.mirrored() && spec() != null) {
            boolean newlyKnown = !isKnown();
            ModIdentification.identify(contentId());
            if (byHero) ConsumableUse.discover("scroll", contentId());
            if (newlyKnown) {
                Item.updateQuickslot();
                if (byHero) GameEvents.identify(this);
            }
        }
        return this;
    }
    @Override public boolean collect(Bag bag) {
        boolean collected = super.collect(bag);
        if (collected && !anonymous && isKnown() && spec() != null) ConsumableUse.discover("scroll", contentId());
        return collected;
    }
    @Override public void anonymize() { maskedAnonymous = !isKnown(); super.anonymize(); }
    @Override public boolean showRegisteredArt() { return isKnown() && !maskedAnonymous; }
    @Override public int image() { return showRegisteredArt() ? super.image() : ItemSpriteSheet.SCROLL_HOLDER; }
    @Override public String name() {
        String fallback = Messages.get(Scroll.PlaceHolder.class, "name");
        return room != null || isKnown() || spec() == null ? content.name(fallback) : fallback;
    }
    @Override public String desc() {
        String fallback = Messages.get(Scroll.class, "unknown_desc");
        return room != null || isKnown() || spec() == null ? content.desc(fallback) : fallback;
    }
    @Override public String defaultAction() { return room != null ? room.defaultAction : spec() == null ? null : AC_READ; }
    @Override public ArrayList<String> actions(Hero hero) {
        if (room != null) return room.actions();
        ArrayList<String> actions = super.actions(hero);
        if (spec() == null) actions.remove(AC_READ);
        return actions;
    }
    @Override public void execute(Hero hero, String action) {
        if (ConsumableUse.forward(content, this, hero, action) || !ConsumableUse.held(hero, this)) return;
        if (!AC_READ.equals(action) || spec() != null) super.execute(hero, action);
    }
    @Override public void doRead() {
        Hero hero = curUser;
        if (spec() == null || (!anonymous && !ConsumableUse.held(hero, this))) return;
        content.target(hero, Messages.get(Item.class, "prompt"), (ctx, target) -> {
            if (!anonymous && !ConsumableUse.held(hero, this)) return;
            if (hero.buff(MagicImmune.class) != null || hero.buff(Blindness.class) != null
                    || hero.buff(UnstableSpellbook.bookRecharge.class) != null
                    && hero.buff(UnstableSpellbook.bookRecharge.class).isCursed()) return;
            RegisteredScroll scroll = anonymous ? this : (RegisteredScroll) detach(hero.belongings.backpack);
            if (scroll != null) scroll.read(hero, target);
        });
    }
    private void read(Hero hero, Object target) {
        ScrollSpec spec = spec();
        ActionContext ctx = content.context(hero);
        if (spec == null || ctx == null) return;
        identify(true);
        ItemHandle item = GameWorld.item(this);
        if (spec.onRead != null) ConsumableUse.run(() -> spec.onRead.run(ctx, ctx.hero(), item));
        if (target instanceof Integer && spec.onTargetCell != null) {
            ConsumableUse.run(() -> spec.onTargetCell.run(ctx, ctx.hero(), (Integer) target, item));
        } else if (target instanceof ItemHandle && spec.onTargetItem != null) {
            ConsumableUse.run(() -> spec.onTargetItem.run(ctx, ctx.hero(), (ItemHandle) target, item));
        }
        setCurrent(hero);
        readAnimation();
        Sample.INSTANCE.play(Assets.Sounds.READ);
    }
    @Override public void readAnimation() {
        Hero hero = curUser;
        Invisibility.dispel();
        hero.spend(TIME_TO_READ);
        hero.busy();
        ((HeroSprite) hero.sprite).read();
        ScrollSpec spec = spec();
        if (!anonymous && spec != null) HeroActions.item(hero, this, HeroActions.ItemUse.SCROLL);
        if (spec != null && Random.Float() < talentChance) {
            // The native talent otherwise reconstructs items by class, collapsing every custom ID.
            Talent.onScrollUsed(hero, hero.pos, spec.talentFactor, Item.class);
            if (!anonymous) RegisteredInscription.used(hero, this);
        }
    }
    @Override public int value() {
        ScrollSpec spec = spec();
        return spec == null || spec.price < 0 ? super.value() : ConsumableUse.total(spec.price, quantity());
    }
    @Override public int energyVal() {
        ScrollSpec spec = spec();
        return spec == null || spec.alchemyEnergy < 0 ? super.energyVal() : ConsumableUse.total(spec.alchemyEnergy, quantity());
    }
    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        content.store(this, bundle);
        ConsumableUse.Presentation.store(this, bundle);
    }
    @Override public void restoreFromBundle(Bundle bundle) {
        super.restoreFromBundle(bundle);
        content.restore(this, bundle, ItemSpriteSheet.SCROLL_HOLDER);
        room = ConsumableUse.Presentation.restore(this, bundle);
    }
}
