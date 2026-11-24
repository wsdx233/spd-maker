package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.item.MissileSpec;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.watabou.utils.Random;
import dev.spdmaker.api.world.ActionContext;

/** Native missile with a durable registered content ID. */
public class RegisteredMissile extends MissileWeapon implements ContentBundles.Content {
    private static final int FALLBACK = ItemSpriteSheet.SOMETHING;
    private final ItemContent content = new ItemContent("missile");

    public RegisteredMissile() { image = FALLBACK; }
    public RegisteredMissile(String id) {
        this();
        content.bind(this, id, FALLBACK);
        configure(null);
        quantity(defaultQuantity());
    }

    private MissileSpec spec() { return content == null ? null : content.spec(MissileSpec.class); }
    @Override public String contentId() { return content.id(); }
    @Override public ModState state() { return content.state(); }
    @Override public boolean isSimilar(Item item) {
        return item instanceof RegisteredMissile && super.isSimilar(item)
                && java.util.Objects.equals(contentId(), ((RegisteredMissile) item).contentId());
    }
    @Override public String name() { return content.name("Missing missile"); }
    @Override public String desc() { return content.desc("This missile's mod is not installed."); }
    @Override public int value() {
        MissileSpec s = spec();
        return s != null && s.price >= 0 ? s.price * quantity() : super.value();
    }
    @Override public int energyVal() {
        MissileSpec s = spec();
        return s != null && s.alchemyEnergy >= 0 ? s.alchemyEnergy * quantity() : super.energyVal();
    }
    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        content.store(this, bundle);
        if (MirrorBundles.capturing()) bundle.put(ContentBundles.ROOM_TIER, tier);
    }
    @Override public void restoreFromBundle(Bundle bundle) {
        content.restore(this, bundle, FALLBACK);
        configure(bundle);
        super.restoreFromBundle(bundle);
    }

    private void configure(Bundle bundle) {
        MissileSpec s = spec();
        tier = s == null ? (bundle != null && content.mirrored() ? Math.max(1, bundle.getInt(ContentBundles.ROOM_TIER)) : 1) : s.tier;
        baseUses = s == null ? 8 : s.durability;
        sticky = s != null && s.stickToEnemy;
    }

    @Override public int min(int level) {
        MissileSpec s = spec();
        return s == null ? super.min(level) : Math.max(0, (s.minDmg < 0 ? super.min(0) : s.minDmg) + level * (s.perLvl < 0 ? 1 : s.perLvl));
    }

    @Override public int max(int level) {
        MissileSpec s = spec();
        return s == null ? super.max(level) : Math.max(min(level), (s.maxDmg < 0 ? super.max(0) : s.maxDmg) + level * (s.perLvl < 0 ? tier : s.perLvl));
    }

    @Override public int defaultQuantity() {
        MissileSpec s = spec();
        return s == null ? super.defaultQuantity() : s.minQuantity;
    }

    @Override public Item random() {
        super.random();
        MissileSpec s = spec();
        if (s != null) quantity(s.minQuantity == s.maxQuantity ? s.minQuantity : Random.IntRange(s.minQuantity, s.maxQuantity));
        return this;
    }

    @Override public Item virtual() {
        if (contentId() == null) return super.virtual();
        RegisteredMissile placeholder = new RegisteredMissile(contentId());
        placeholder.quantity(0);
        placeholder.setID = setID;
        return placeholder;
    }

    @Override protected void onThrow(int cell) {
        MissileSpec s = spec();
        if (s != null) EquipmentActions.cell(this, content::context, curUser, cell, s.onThrow);
        Char target = Actor.findChar(cell);
        super.onThrow(cell);
        if (s != null && (target == null || target == curUser)) EquipmentActions.cell(this, content::context, curUser, cell, s.onMiss);
    }

    @Override protected void rangedMiss(int cell) {
        super.rangedMiss(cell);
        MissileSpec s = spec();
        if (s != null) EquipmentActions.cell(this, content::context, curUser, cell, s.onMiss);
    }

    @Override protected void rangedHit(Char enemy, int cell) {
        float before = durabilityLeft();
        super.rangedHit(enemy, cell);
        MissileSpec s = spec();
        if (s == null) return;
        if (s.onHit != null) {
            ActionContext ctx = content.context(curUser);
            if (ctx != null) s.onHit.run(ctx, ctx.hero(), GameWorld.actor(enemy), cell, GameWorld.item(this));
        }
        if (before > 0 && durabilityLeft() <= 0) EquipmentActions.cell(this, content::context, curUser, cell, s.onBreak);
    }

    @Override public void execute(Hero hero, String action) {
        if (ConsumableUse.forward(content, this, hero, action)) return;
        if (spec() != null || !AC_THROW.equals(action)) super.execute(hero, action);
    }

}
