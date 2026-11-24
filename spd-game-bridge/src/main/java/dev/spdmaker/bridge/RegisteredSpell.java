package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Invisibility;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.Spell;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.ui.QuickSlotButton;
import com.watabou.noosa.audio.Sample;
import com.watabou.utils.Bundle;
import com.watabou.utils.Callback;
import com.watabou.utils.Random;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.item.SpellSpec;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.Targeting;

import java.util.ArrayList;

public final class RegisteredSpell extends Spell implements ContentBundles.Content {
    private final ItemContent content = new ItemContent("spell");
    private ConsumableUse.Presentation room;

    public RegisteredSpell() { this(null); }
    public RegisteredSpell(String id) {
        content.bind(this, id, ItemSpriteSheet.SPELL_HOLDER);
        refreshTargeting();
    }
    private SpellSpec spec() { return content.spec(SpellSpec.class); }
    private void refreshTargeting() { usesTargeting = spec() != null && spec().targeting == Targeting.CELL; }
    @Override public String contentId() { return content.id(); }
    @Override public ModState state() { return content.state(); }
    @Override public boolean isSimilar(Item item) { return content.similar(item); }
    @Override public String name() { return content.name("Spell"); }
    @Override public String desc() { return content.desc(""); }
    @Override public String defaultAction() { return room != null ? room.defaultAction : spec() == null ? null : AC_CAST; }
    @Override public ArrayList<String> actions(Hero hero) {
        if (room != null) return room.actions();
        ArrayList<String> actions = super.actions(hero);
        if (spec() == null) actions.remove(AC_CAST);
        return actions;
    }
    @Override public boolean collect(Bag bag) {
        boolean collected = super.collect(bag);
        if (collected && spec() != null) ConsumableUse.discover("spell", contentId());
        return collected;
    }
    @Override public void execute(Hero hero, String action) {
        if (ConsumableUse.forward(content, this, hero, action) || !ConsumableUse.held(hero, this)) return;
        if (!AC_CAST.equals(action) || spec() != null) super.execute(hero, action);
    }
    @Override protected void onCast(Hero hero) {
        content.target(hero, Messages.get(Item.class, "prompt"), (ctx, target) -> {
            if (!canCast(hero)) return;
            if (target instanceof Integer) launch(hero, (Integer) target);
            else finish(hero, target, false);
        });
    }
    private boolean canCast(Hero hero) {
        return spec() != null && ConsumableUse.held(hero, this) && hero.buff(MagicImmune.class) == null;
    }
    private void launch(Hero hero, int target) {
        int cell = new Ballistica(hero.pos, target, Ballistica.PROJECTILE).collisionPos;
        hero.sprite.zap(cell);
        Char aimed = Actor.findChar(target);
        QuickSlotButton.target(aimed == null ? Actor.findChar(cell) : aimed);
        hero.busy();
        Callback impact = () -> {
            if (canCast(hero)) finish(hero, cell, true);
            else hero.next();
        };
        if (Authority.active()) {
            RoomEffects.wandMissile(hero, hero.pos, cell, MagicMissile.MAGIC_MISSILE);
            impact.call();
        } else {
            MagicMissile.boltFromChar(hero.sprite.parent, MagicMissile.MAGIC_MISSILE, hero.sprite, cell, impact);
        }
        Sample.INSTANCE.play(Assets.Sounds.ZAP);
    }
    private void finish(Hero hero, Object target, boolean missile) {
        RegisteredSpell spell = (RegisteredSpell) detach(hero.belongings.backpack);
        SpellSpec spec = spec();
        if (spell == null || spec == null) {
            if (missile) hero.next();
            return;
        }
        ActionContext ctx = spell.content.context(hero);
        if (spec.onActivate != null && ctx != null) {
            ConsumableUse.run(() -> spec.onActivate.run(ctx, ctx.hero(), target, GameWorld.item(spell)));
        }
        if (!missile) {
            hero.spend(Actor.TICK);
            hero.busy();
            hero.sprite.operate(hero.pos);
            Sample.INSTANCE.play(Assets.Sounds.READ);
        }
        Invisibility.dispel();
        Item.updateQuickslot();
        ConsumableUse.discover("spell", contentId());
        if (Random.Float() < talentChance) Talent.onScrollUsed(hero, hero.pos, talentFactor, getClass());
        if (missile) hero.spendAndNext(Actor.TICK);
    }
    @Override public int value() {
        SpellSpec spec = spec();
        return spec == null || spec.price < 0 ? super.value() : ConsumableUse.total(spec.price, quantity());
    }
    @Override public int energyVal() {
        SpellSpec spec = spec();
        return spec == null || spec.alchemyEnergy < 0 ? super.energyVal() : ConsumableUse.total(spec.alchemyEnergy, quantity());
    }
    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        content.store(this, bundle);
        ConsumableUse.Presentation.store(this, bundle);
    }
    @Override public void restoreFromBundle(Bundle bundle) {
        super.restoreFromBundle(bundle);
        content.restore(this, bundle, ItemSpriteSheet.SPELL_HOLDER);
        room = ConsumableUse.Presentation.restore(this, bundle);
        if (room == null) refreshTargeting();
    }
}
