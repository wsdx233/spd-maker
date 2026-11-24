package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.trinkets.Trinket;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.item.TrinketSpec;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ItemHandle;

/** Native trinket with a durable registered content ID. */
public class RegisteredTrinket extends Trinket implements ContentBundles.Content {
    private static final int FALLBACK = ItemSpriteSheet.TRINKET_HOLDER;
    private final ItemContent content = new ItemContent("trinket");

    public RegisteredTrinket() { image = FALLBACK; }
    public RegisteredTrinket(String id) {
        this();
        content.bind(this, id, FALLBACK);
    }

    private boolean restoring;

    private TrinketSpec spec() { return content == null ? null : content.spec(TrinketSpec.class); }
    @Override public String contentId() { return content.id(); }
    @Override public ModState state() { return content.state(); }
    @Override public boolean isSimilar(Item item) {
        return item instanceof RegisteredTrinket && java.util.Objects.equals(contentId(), ((RegisteredTrinket) item).contentId());
    }
    @Override public String name() { return content.name("Missing trinket"); }
    @Override public String desc() { return content.desc("This trinket's mod is not installed."); }
    @Override public int value() {
        TrinketSpec s = spec();
        return s != null && s.price >= 0 ? s.price * quantity() : super.value();
    }
    @Override public int energyVal() {
        TrinketSpec s = spec();
        return s != null && s.alchemyEnergy >= 0 ? s.alchemyEnergy * quantity() : super.energyVal();
    }
    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        content.store(this, bundle);
    }
    @Override public void restoreFromBundle(Bundle bundle) {
        content.restore(this, bundle, FALLBACK);
        restoring = true;
        try { super.restoreFromBundle(bundle); }
        finally { restoring = false; }
    }

    public boolean canUpgrade() {
        TrinketSpec s = spec();
        return s != null && level() < s.levelCap;
    }

    @Override protected int upgradeEnergyCost() {
        TrinketSpec s = spec();
        if (s == null || level() >= s.levelCap) return Integer.MAX_VALUE;
        return (int) Math.min(Integer.MAX_VALUE, (long) s.upgradeEnergy + (long) s.upgradeEnergyPerLvl * Math.max(0, level()));
    }

    @Override public Item upgrade() {
        TrinketSpec s = spec();
        return !restoring && (s == null || level() >= s.levelCap) ? this : super.upgrade();
    }

    @Override public Item level(int level) {
        TrinketSpec s = spec();
        return super.level(s == null ? level : Math.min(level, s.levelCap));
    }

    @Override public String statsDesc() {
        TrinketSpec s = spec();
        String text = s == null ? null : EquipmentActions.text(this, content::context, s.descExtra, s.onDescExtra);
        return text == null ? "" : text;
    }

    void onTurn(Hero hero) {
        TrinketSpec s = spec();
        if (s != null) EquipmentActions.effect(this, content::context, hero, s.onPassiveTurn);
    }

    Item onLoot(Hero hero, Item loot, String category, int tier) {
        TrinketSpec s = spec();
        if (s == null || s.onLootRolled == null) return loot;
        ActionContext ctx = content.context(hero);
        if (ctx == null) return loot;
        ItemHandle replacement = s.onLootRolled.roll(ctx, ctx.hero(), GameWorld.item(loot), category, tier, GameWorld.item(this));
        return replacement == null ? loot : GameItem.unwrap(replacement);
    }

    void onSpawn(Hero hero, Mob mob) {
        TrinketSpec s = spec();
        if (s == null || s.onMobSpawned == null) return;
        ActionContext ctx = content.context(hero);
        if (ctx != null) s.onMobSpawned.run(ctx, ctx.hero(), GameWorld.actor(mob), GameWorld.item(this));
    }

}
