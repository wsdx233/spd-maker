package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Hunger;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.items.EquipableItem;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import dev.spdmaker.api.ModData;
import dev.spdmaker.api.world.HeroHandle;
import dev.spdmaker.api.world.ItemHandle;
import dev.spdmaker.api.world.ItemOptions;

import java.util.ArrayList;
import java.util.List;

final class GameHero extends GameActor implements HeroHandle {
    GameHero(GameWorld world, Hero hero) { super(world, hero); }

    private Hero hero() { return (Hero) actor(); }

    /** Native inventory and combat hooks consult Dungeon.hero and its quickslots. */
    private Hero contextualHero() {
        Hero hero = hero();
        if (hero != world.hero) throw new IllegalStateException("This operation requires the contextual hero");
        return hero;
    }

    @Override public String heroId() {
        Hero hero = hero();
        String id = HeroArchetypes.id(hero);
        if (id != null) return id;
        return GameWorld.id(hero.heroClass);
    }
    @Override public String contentId() { return heroId(); }
    @Override public String subClassId() {
        String id = HeroArchetypes.subclassId(hero());
        if (id != null) return id;
        HeroSubClass subclass = hero().subClass;
        return subclass == HeroSubClass.NONE ? null : GameWorld.id(subclass);
    }
    @Override public String armorAbilityId() {
        String id = HeroProgression.armorAbilityId(hero());
        return id == null ? GameWorld.id(hero().armorAbility) : id;
    }
    @Override public int level() { return hero().lvl; }
    @Override public int exp() { return hero().exp; }
    @Override public void gainExp(int amount) {
        Hero hero = contextualHero();
        if (GameWorld.nonnegative(amount, "Experience") > 0) hero.earnExp(amount, GameHero.class);
    }
    @Override public int strength() { return hero().STR; }
    @Override public int effectiveStrength() { return contextualHero().STR(); }
    @Override public void bonusStrength(int delta) {
        Hero hero = hero();
        hero.STR = Math.max(1, Math.addExact(hero.STR, delta));
    }
    @Override public int gold() { contextualHero(); return Dungeon.gold; }
    @Override public void addGold(int amount) { contextualHero(); Dungeon.gold = resource(Dungeon.gold, amount); }
    @Override public int energy() { contextualHero(); return Dungeon.energy; }
    @Override public void addEnergy(int amount) { contextualHero(); Dungeon.energy = resource(Dungeon.energy, amount); }
    static int resource(int current, int amount) { return (int) Math.max(0, Math.min(Integer.MAX_VALUE, (long) current + amount)); }
    @Override public float hunger() {
        Hunger hunger = hero().buff(Hunger.class);
        return hunger == null ? 0 : hunger.hunger();
    }
    @Override public void satisfyHunger(float amount) {
        Hunger hunger = contextualHero().buff(Hunger.class);
        if (GameWorld.nonnegative(amount, "Food energy") > 0 && hunger != null) hunger.satisfy(amount);
    }
    @Override public ItemHandle weapon() { return world.viewItem(hero().belongings.weapon()); }
    @Override public ItemHandle armor() { return world.viewItem(hero().belongings.armor()); }
    @Override public ItemHandle artifact() { return world.viewItem(hero().belongings.artifact()); }
    @Override public ItemHandle misc() { return world.viewItem(hero().belongings.misc()); }
    @Override public ItemHandle ring() { return world.viewItem(hero().belongings.ring()); }
    @Override public List<ItemHandle> items() {
        List<ItemHandle> items = new ArrayList<>();
        for (Item item : hero().belongings) items.add(world.viewItem(item));
        return List.copyOf(items);
    }
    @Override public ItemHandle findItem(String contentId) {
        String id = world.resolve(contentId);
        for (Item item : hero().belongings) if (id.equals(GameWorld.id(item))) return world.viewItem(item);
        return null;
    }
    @Override public ItemHandle giveItem(String itemId, ItemOptions options) {
        Hero hero = contextualHero();
        Item item = GameItem.create(world, itemId, options);
        return item == null ? null : world.viewItem(StartingInventory.collect(hero.belongings.backpack, item, options.quickslot));
    }
    @Override public boolean removeItem(ItemHandle handle, int count) {
        Hero hero = contextualHero();
        Item item = GameItem.unwrap(handle);
        if (count < 1 || count > item.quantity() || !hero.belongings.contains(item)) return false;
        if (item.isEquipped(hero)) {
            if (count == item.quantity()) return ((EquipableItem) item).doUnequip(hero, false, false);
            return item.split(count) != null;
        }
        if (count == item.quantity()) return item.detachAll(hero.belongings.backpack) != null;
        if (item.split(count) == null) return false;
        Item.updateQuickslot();
        return true;
    }
    @Override public boolean identify(ItemHandle handle) {
        Hero hero = contextualHero();
        Item item = GameItem.unwrap(handle);
        if (!hero.belongings.contains(item)) return false;
        item.identify();
        return true;
    }
    @Override public int talentPoints(String talentId) {
        return HeroTalents.points(hero(), world.resolve(talentId));
    }
    @Override public void spendAndNext(float time) { contextualHero().spendAndNext(GameWorld.nonnegative(time, "Time")); }
    @Override public void interrupt() { contextualHero().interrupt(); }
    @Override public ModData data() { return world.scoped(((ModDataComponent.Holder) hero()).spdBridge$modData()); }
}
