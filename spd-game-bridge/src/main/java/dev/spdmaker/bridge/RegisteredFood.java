package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Badges;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.effects.SpellSprite;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.item.FoodSpec;

import java.util.ArrayList;

public final class RegisteredFood extends Food implements ContentBundles.Content {
    private final ItemContent content = new ItemContent("food");
    private ConsumableUse.Presentation room;

    public RegisteredFood() { this(null); }
    public RegisteredFood(String id) { content.bind(this, id, ItemSpriteSheet.RATION); }
    private FoodSpec spec() { return content.spec(FoodSpec.class); }
    @Override public String contentId() { return content.id(); }
    @Override public ModState state() { return content.state(); }
    @Override public boolean isSimilar(Item item) { return content.similar(item); }
    @Override public String name() { return content.name("Food"); }
    @Override public String desc() { return content.desc(Messages.get(Food.class, "desc")); }
    @Override public String defaultAction() { return room != null ? room.defaultAction : spec() == null ? null : AC_EAT; }
    @Override public ArrayList<String> actions(Hero hero) {
        if (room != null) return room.actions();
        ArrayList<String> actions = super.actions(hero);
        if (spec() == null) actions.remove(AC_EAT);
        return actions;
    }
    @Override public boolean collect(Bag bag) {
        boolean collected = super.collect(bag);
        if (collected && spec() != null) ConsumableUse.discover("food", contentId());
        return collected;
    }
    @Override public void execute(Hero hero, String action) {
        if (ConsumableUse.forward(content, this, hero, action) || !ConsumableUse.held(hero, this)) return;
        if (!AC_EAT.equals(action)) {
            super.execute(hero, action);
            return;
        }
        FoodSpec spec = spec();
        if (spec == null) return;
        GameScene.cancel();
        setCurrent(hero);
        RegisteredFood portion = (RegisteredFood) detach(hero.belongings.backpack);
        if (portion == null) return;
        portion.energy = spec.hungerValue;
        // Native satisfaction preserves challenge food reduction and cursed Horn of Plenty behavior.
        portion.satisfy(hero);
        GLog.i(Messages.get(Food.class, "eat_msg"));
        hero.sprite.operate(hero.pos);
        hero.busy();
        SpellSprite.show(hero, SpellSprite.FOOD);
        portion.eatSFX();
        hero.spend(Math.max(0, spec.eatTime - (TIME_TO_EAT - portion.eatingTime())));
        Talent.onFoodEaten(hero, portion.energy, portion);
        Statistics.foodEaten++;
        Badges.validateFoodEaten();
        ConsumableUse.discover("food", contentId());
        ConsumableUse.effect(portion.content, hero, portion, spec.onEat);
    }
    @Override public int value() {
        FoodSpec spec = spec();
        return spec == null || spec.price < 0 ? super.value() : ConsumableUse.total(spec.price, quantity());
    }
    @Override public int energyVal() {
        FoodSpec spec = spec();
        return spec == null || spec.alchemyEnergy < 0 ? super.energyVal() : ConsumableUse.total(spec.alchemyEnergy, quantity());
    }
    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        content.store(this, bundle);
        ConsumableUse.Presentation.store(this, bundle);
    }
    @Override public void restoreFromBundle(Bundle bundle) {
        super.restoreFromBundle(bundle);
        content.restore(this, bundle, ItemSpriteSheet.RATION);
        room = ConsumableUse.Presentation.restore(this, bundle);
    }
}
