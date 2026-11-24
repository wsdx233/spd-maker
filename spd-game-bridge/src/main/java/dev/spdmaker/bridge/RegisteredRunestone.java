package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Invisibility;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.InventoryStone;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.Runestone;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.watabou.noosa.audio.Sample;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.item.RunestoneSpec;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.Targeting;

import java.util.ArrayList;

public final class RegisteredRunestone extends Runestone implements ContentBundles.Content {
    private static final String AC_USE = InventoryStone.AC_USE;
    private final ItemContent content = new ItemContent("runestone");
    private ConsumableUse.Presentation room;

    public RegisteredRunestone() { this(null); }
    public RegisteredRunestone(String id) { content.bind(this, id, ItemSpriteSheet.STONE_HOLDER); }
    private RunestoneSpec spec() { return content.spec(RunestoneSpec.class); }
    @Override public String contentId() { return content.id(); }
    @Override public ModState state() { return content.state(); }
    @Override public boolean isSimilar(Item item) { return content.similar(item); }
    @Override public String name() { return content.name(Messages.get(Runestone.PlaceHolder.class, "name")); }
    @Override public String desc() { return content.desc(""); }
    @Override public String actionName(String action, Hero hero) {
        return AC_USE.equals(action) ? Messages.get(InventoryStone.class, "ac_use") : super.actionName(action, hero);
    }
    @Override public String defaultAction() {
        if (room != null) return room.defaultAction;
        RunestoneSpec spec = spec();
        return spec == null ? null : spec.targeting == Targeting.CELL ? AC_THROW : AC_USE;
    }
    @Override public ArrayList<String> actions(Hero hero) {
        if (room != null) return room.actions();
        ArrayList<String> actions = super.actions(hero);
        if (AC_USE.equals(defaultAction())) actions.add(AC_USE);
        return actions;
    }
    @Override public boolean collect(Bag bag) {
        boolean collected = super.collect(bag);
        if (collected && !anonymous && spec() != null) ConsumableUse.discover("runestone", contentId());
        return collected;
    }
    @Override public void execute(Hero hero, String action) {
        if (ConsumableUse.forward(content, this, hero, action) || !ConsumableUse.held(hero, this)) return;
        if (AC_USE.equals(action)) {
            if (!AC_USE.equals(defaultAction()) || hero.buff(MagicImmune.class) != null) return;
            GameScene.cancel();
            selectUse(hero);
        } else super.execute(hero, action);
    }
    @Override public void doThrow(Hero hero) {
        if (!ConsumableUse.held(hero, this)) return;
        if (spec() == null) super.doThrow(hero);
        else content.target(hero, Targeting.CELL, null, Messages.get(Item.class, "prompt"), (ctx, target) -> {
            if (ConsumableUse.held(hero, this)) cast(hero, (Integer) target);
        });
    }
    private void selectUse(Hero hero) {
        content.target(hero, Messages.get(Item.class, "prompt"), (ctx, target) -> {
            if ((!anonymous && !ConsumableUse.held(hero, this)) || hero.buff(MagicImmune.class) != null) return;
            RegisteredRunestone stone = anonymous ? this : (RegisteredRunestone) detach(hero.belongings.backpack);
            if (stone == null) return;
            stone.useEffect(hero, target);
            hero.spend(1f);
            hero.busy();
            hero.sprite.operate(hero.pos);
            Sample.INSTANCE.play(Assets.Sounds.READ);
            Invisibility.dispel();
        });
    }
    @Override protected void onThrow(int cell) {
        RunestoneSpec spec = spec();
        Hero hero = curUser;
        if (spec == null || spec.targeting != Targeting.CELL || hero.buff(MagicImmune.class) != null
                || Dungeon.level.pit[cell] && Actor.findChar(cell) == null) {
            if (!anonymous) {
                Heap heap = Dungeon.level.drop(this, cell);
                if (!heap.isEmpty()) heap.sprite.drop(cell);
            }
            return;
        }
        activate(cell);
        if (Actor.findChar(cell) == null) Dungeon.level.pressCell(cell);
        Invisibility.dispel();
    }
    @Override protected void activate(int cell) { useEffect(curUser, cell); }
    private void useEffect(Hero hero, Object target) {
        RunestoneSpec spec = spec();
        ActionContext ctx = content.context(hero);
        if (spec == null || ctx == null) return;
        if (!anonymous) {
            ConsumableUse.discover("runestone", contentId());
            RegisteredInscription.used(hero, this);
        }
        if (spec.onActivate != null) ConsumableUse.run(() -> spec.onActivate.run(ctx, ctx.hero(), target, GameWorld.item(this)));
    }
    void recall(Hero hero) {
        RunestoneSpec spec = spec();
        if (spec == null || hero.buff(MagicImmune.class) != null) return;
        anonymize();
        if (spec.targeting != Targeting.CELL) selectUse(hero);
        else content.target(hero, Messages.get(Item.class, "prompt"), (ctx, target) -> {
            int cell = throwPos(hero, (Integer) target);
            hero.sprite.zap(cell);
            setCurrent(hero);
            onThrow(cell);
        });
    }
    @Override public int value() {
        RunestoneSpec spec = spec();
        return spec == null || spec.price < 0 ? super.value() : ConsumableUse.total(spec.price, quantity());
    }
    @Override public int energyVal() {
        RunestoneSpec spec = spec();
        return spec == null || spec.alchemyEnergy < 0 ? super.energyVal() : ConsumableUse.total(spec.alchemyEnergy, quantity());
    }
    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        content.store(this, bundle);
        ConsumableUse.Presentation.store(this, bundle);
    }
    @Override public void restoreFromBundle(Bundle bundle) {
        super.restoreFromBundle(bundle);
        content.restore(this, bundle, ItemSpriteSheet.STONE_HOLDER);
        room = ConsumableUse.Presentation.restore(this, bundle);
    }
}
