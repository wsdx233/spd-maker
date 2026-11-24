package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.item.CustomItemSpec;
import dev.spdmaker.api.world.Targeting;

import java.util.ArrayList;

public final class RegisteredItem extends Item implements ContentBundles.Content {
    private static final String STACKABLE = "spd_bridge.item_stackable", UNIQUE = "spd_bridge.item_unique";
    private final ItemContent content = new ItemContent("item");
    private ConsumableUse.Presentation room;

    public RegisteredItem() { this(null); }
    public RegisteredItem(String id) {
        content.bind(this, id, ItemSpriteSheet.SOMETHING);
        refresh();
    }
    private CustomItemSpec spec() { return content.spec(CustomItemSpec.class); }
    private void refresh() {
        CustomItemSpec spec = spec();
        if (spec != null) {
            stackable = spec.stackable;
            unique = spec.unique;
            usesTargeting = spec.defaultAction != null && spec.actions.contains(spec.defaultAction) && spec.targeting == Targeting.CELL;
        }
    }
    @Override public String contentId() { return content.id(); }
    @Override public ModState state() { return content.state(); }
    @Override public boolean isSimilar(Item item) { return content.similar(item); }
    @Override public String name() { return content.name("Item"); }
    @Override public String desc() { return content.desc(""); }
    @Override public String info() {
        String info = super.info();
        CustomItemSpec spec = spec();
        if (content.mirrored() || spec == null || spec.descExtra == null) return info;
        String extra = spec.descExtra.get(GameWorld.item(this));
        return extra == null || extra.isEmpty() ? info : info.isEmpty() ? extra : info + "\n\n" + extra;
    }
    @Override public String defaultAction() {
        if (room != null) return room.defaultAction;
        CustomItemSpec spec = spec();
        return spec == null ? null : spec.defaultAction;
    }
    @Override public ArrayList<String> actions(Hero hero) {
        if (room != null) return room.actions();
        ArrayList<String> actions = super.actions(hero);
        CustomItemSpec spec = spec();
        if (spec != null) actions.addAll(spec.actions);
        return actions;
    }
    @Override public String actionName(String action, Hero hero) {
        return AC_DROP.equals(action) || AC_THROW.equals(action) ? super.actionName(action, hero) : content.actionName(action);
    }
    @Override public boolean isIdentified() {
        return room != null ? room.known : spec() != null && !isUpgradable() && !cursed || super.isIdentified();
    }
    @Override public boolean isUpgradable() { return spec() != null && spec().upgradable; }
    @Override public Item identify(boolean byHero) {
        super.identify(byHero);
        if (byHero && spec() != null) ConsumableUse.discover("item", contentId());
        return this;
    }
    @Override public boolean collect(Bag bag) {
        boolean collected = super.collect(bag);
        if (collected && spec() != null && isIdentified()) ConsumableUse.discover("item", contentId());
        return collected;
    }
    @Override public void execute(Hero hero, String action) {
        if (ConsumableUse.forward(content, this, hero, action) || !ConsumableUse.held(hero, this)) return;
        if (AC_DROP.equals(action) || AC_THROW.equals(action)) {
            super.execute(hero, action);
            return;
        }
        CustomItemSpec spec = spec();
        if (spec == null || spec.onAction == null || !spec.actions.contains(action)) return;
        GameScene.cancel();
        setCurrent(hero);
        content.target(hero, Messages.get(Item.class, "prompt"), (ctx, target) -> {
            CustomItemSpec current = spec();
            if (ConsumableUse.held(hero, this) && current != null && current.onAction != null && current.actions.contains(action)) {
                ConsumableUse.run(() -> current.onAction.run(ctx, ctx.hero(), action, GameWorld.item(this), target));
            }
        });
    }
    @Override public boolean doPickUp(Hero hero, int pos) {
        if (content.mirrored() || !super.doPickUp(hero, pos)) return false;
        CustomItemSpec spec = spec();
        if (spec != null && spec.onPickup != null) {
            Item held = this;
            if (quantity() == 0) {
                // Vanilla may have merged this item into an existing stack during pickup.
                for (Item item : hero.belongings) if (isSimilar(item)) { held = item; break; }
            }
            ConsumableUse.effect(content, hero, held, spec.onPickup);
        }
        return true;
    }
    @Override public void doDrop(Hero hero) {
        if (content.mirrored() || !ConsumableUse.held(hero, this)) return;
        super.doDrop(hero);
        CustomItemSpec spec = spec();
        if (spec != null) ConsumableUse.effect(content, hero, this, spec.onDrop);
    }
    @Override public int value() {
        CustomItemSpec spec = spec();
        return spec == null || spec.price < 0 ? super.value() : ConsumableUse.total(spec.price, quantity());
    }
    @Override public int energyVal() {
        CustomItemSpec spec = spec();
        return spec == null || spec.alchemyEnergy < 0 ? super.energyVal() : ConsumableUse.total(spec.alchemyEnergy, quantity());
    }
    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        bundle.put(STACKABLE, stackable);
        bundle.put(UNIQUE, unique);
        content.store(this, bundle);
        ConsumableUse.Presentation.store(this, bundle);
    }
    @Override public void restoreFromBundle(Bundle bundle) {
        super.restoreFromBundle(bundle);
        content.restore(this, bundle, ItemSpriteSheet.SOMETHING);
        stackable = bundle.getBoolean(STACKABLE);
        unique = bundle.getBoolean(UNIQUE);
        room = ConsumableUse.Presentation.restore(this, bundle);
        refresh();
    }
}
