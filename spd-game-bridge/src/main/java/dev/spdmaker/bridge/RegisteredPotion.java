package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.watabou.noosa.audio.Sample;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.item.PotionSpec;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.Targeting;

import java.util.ArrayList;

public final class RegisteredPotion extends Potion implements ContentBundles.Content, ItemArtVisibility {
    private final ItemContent content = new ItemContent("potion");
    private ConsumableUse.Presentation room;
    private boolean maskedAnonymous;

    public RegisteredPotion() { this(null); }
    public RegisteredPotion(String id) { content.bind(this, id, ItemSpriteSheet.POTION_HOLDER); }
    private PotionSpec spec() { return content.spec(PotionSpec.class); }
    @Override public String contentId() { return content.id(); }
    @Override public ModState state() { return content.state(); }
    @Override public boolean isSimilar(Item item) { return content.similar(item); }

    @Override public boolean isKnown() {
        if (room != null) return room.known;
        PotionSpec spec = spec();
        return anonymous || spec != null && ModIdentification.known(contentId(), spec.identifiedByDefault);
    }
    @Override public void reset() {
        super.reset();
        if (content != null) content.bind(this, contentId(), ItemSpriteSheet.POTION_HOLDER);
    }
    @Override public void setKnown() { identify(true); }
    @Override public Item identify(boolean byHero) {
        if (!anonymous && !content.mirrored() && spec() != null) {
            boolean newlyKnown = !isKnown();
            ModIdentification.identify(contentId());
            if (byHero) ConsumableUse.discover("potion", contentId());
            if (newlyKnown) {
                Item.updateQuickslot();
                if (byHero) GameEvents.identify(this);
            }
        }
        return this;
    }
    @Override public boolean collect(Bag bag) {
        boolean collected = super.collect(bag);
        if (collected && !anonymous && isKnown() && spec() != null) ConsumableUse.discover("potion", contentId());
        return collected;
    }
    @Override public void anonymize() { maskedAnonymous = !isKnown(); super.anonymize(); }
    @Override public boolean showRegisteredArt() { return isKnown() && !maskedAnonymous; }
    @Override public int image() { return showRegisteredArt() ? super.image() : ItemSpriteSheet.POTION_HOLDER; }
    @Override protected int splashColor() { return 0x00AAFF; } // custom image IDs may not be in the native atlas
    @Override public String name() {
        String fallback = Messages.get(Potion.PlaceHolder.class, "name");
        return room != null || isKnown() || spec() == null ? content.name(fallback) : fallback;
    }
    @Override public String desc() {
        String fallback = Messages.get(Potion.class, "unknown_desc");
        return room != null || isKnown() || spec() == null ? content.desc(fallback) : fallback;
    }

    @Override public String defaultAction() {
        if (room != null) return room.defaultAction;
        PotionSpec spec = spec();
        if (spec == null) return null;
        if (spec.style == PotionSpec.Style.BREW) return AC_THROW;
        if (isKnown()) {
            if (spec.style == PotionSpec.Style.THROWABLE) return AC_THROW;
            if (spec.style == PotionSpec.Style.BOTH) return AC_CHOOSE;
        }
        return AC_DRINK;
    }
    @Override public ArrayList<String> actions(Hero hero) {
        if (room != null) return room.actions();
        ArrayList<String> actions = super.actions(hero);
        PotionSpec spec = spec();
        if (spec == null || spec.style == PotionSpec.Style.BREW) actions.remove(AC_DRINK);
        return actions;
    }
    @Override public void execute(Hero hero, String action) {
        if (ConsumableUse.forward(content, this, hero, action) || !ConsumableUse.held(hero, this)) return;
        PotionSpec spec = spec();
        if (AC_DRINK.equals(action)) {
            if (spec == null || spec.style == PotionSpec.Style.BREW) return;
            GameScene.cancel();
            setCurrent(hero);
            if (isKnown() && (spec.harmful || spec.style == PotionSpec.Style.THROWABLE)) {
                confirm(hero, "harmful", "sure_drink", () -> drink(hero));
            } else drink(hero);
        } else if (AC_CHOOSE.equals(action) && spec != null && AC_CHOOSE.equals(defaultAction()) && Authority.active()) {
            ConsumableUse.options(hero, this, Messages.titleCase(title()), "",
                    new String[]{actionName(AC_DRINK, hero), actionName(AC_THROW, hero)}, choice -> {
                        String selected = choice == 0 ? AC_DRINK : AC_THROW;
                        if (GameEvents.use(this, hero, selected)) execute(hero, selected);
                    });
        } else if (!AC_CHOOSE.equals(action) || AC_CHOOSE.equals(defaultAction())) {
            super.execute(hero, action);
        }
    }
    @Override public void doThrow(Hero hero) {
        if (!ConsumableUse.held(hero, this)) return;
        PotionSpec spec = spec();
        if (spec != null && isKnown() && !spec.harmful
                && (spec.style == PotionSpec.Style.DRINKABLE || spec.style == PotionSpec.Style.ELIXIR)) {
            confirm(hero, "beneficial", "sure_throw", () -> selectThrow(hero));
        } else selectThrow(hero);
    }
    private void selectThrow(Hero hero) {
        if (spec() == null) {
            // Unbound potions can still be thrown as ordinary inventory items.
            GameScene.selectCell(thrower);
        } else {
            content.target(hero, Targeting.CELL, null, Messages.get(Item.class, "prompt"), (ctx, target) -> {
                if (ConsumableUse.held(hero, this)) cast(hero, (Integer) target);
            });
        }
    }
    private void confirm(Hero hero, String title, String message, Runnable use) {
        ConsumableUse.options(hero, this, Messages.get(Potion.class, title), Messages.get(Potion.class, message),
                new String[]{Messages.get(Potion.class, "yes"), Messages.get(Potion.class, "no")},
                choice -> { if (choice == 0) use.run(); });
    }
    @Override protected void drink(Hero hero) {
        if (!ConsumableUse.held(hero, this) || spec() == null) return;
        RegisteredPotion dose = (RegisteredPotion) detach(hero.belongings.backpack);
        if (dose == null) return;
        hero.spend(1f);
        hero.busy();
        dose.apply(hero);
        Sample.INSTANCE.play(Assets.Sounds.DRINK);
        hero.sprite.operate(hero.pos);
        dose.potionTalent(hero, hero.pos);
    }
    @Override public void apply(Hero hero) {
        PotionSpec spec = spec();
        if (spec == null || content.context(hero) == null) return;
        identify(true);
        if (spec.onDrink == null) shatter(hero.pos);
        else ConsumableUse.effect(content, hero, this, spec.onDrink);
    }
    @Override protected void onThrow(int cell) {
        PotionSpec spec = spec();
        if (spec == null) {
            // Native Potion.onThrow would shatter even when the definition is absent.
            if (Dungeon.level != null) {
                Heap heap = Dungeon.level.drop(this, cell);
                if (!heap.isEmpty()) heap.sprite.drop(cell);
            }
            return;
        }
        boolean impact = Dungeon.level.map[cell] != Terrain.WELL && !Dungeon.level.pit[cell];
        Hero hero = curUser;
        super.onThrow(cell);
        if (impact && (spec.harmful || spec.style == PotionSpec.Style.THROWABLE
                || spec.style == PotionSpec.Style.BOTH || spec.style == PotionSpec.Style.BREW)) potionTalent(hero, cell);
    }
    @Override public void shatter(int cell) {
        PotionSpec spec = spec();
        ActionContext ctx = content.context(Dungeon.hero);
        if (spec == null || ctx == null) return;
        super.shatter(cell);
        identify(true);
        if (spec.onShatter != null) ConsumableUse.run(() -> spec.onShatter.run(ctx, cell, GameWorld.item(this)));
    }
    private void potionTalent(Hero hero, int cell) {
        PotionSpec spec = spec();
        if (!anonymous && spec != null) HeroActions.item(hero, this, HeroActions.ItemUse.POTION);
        if (!anonymous && spec != null && hero != null && Random.Float() < talentChance) {
            Talent.onPotionUsed(hero, cell, spec.talentFactor);
        }
    }
    @Override public int value() {
        PotionSpec spec = spec();
        if (spec == null) return super.value();
        return ConsumableUse.total(spec.price < 0 ? nativeUnitValue(spec, 30, 60) : spec.price, quantity());
    }
    @Override public int energyVal() {
        PotionSpec spec = spec();
        if (spec == null) return super.energyVal();
        return ConsumableUse.total(spec.alchemyEnergy < 0 ? nativeUnitValue(spec, 6, 12) : spec.alchemyEnergy, quantity());
    }
    private static int nativeUnitValue(PotionSpec spec, int standard, int enhanced) {
        return spec.style == PotionSpec.Style.BREW || spec.style == PotionSpec.Style.ELIXIR ? enhanced : standard;
    }
    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        content.store(this, bundle);
        ConsumableUse.Presentation.store(this, bundle);
    }
    @Override public void restoreFromBundle(Bundle bundle) {
        super.restoreFromBundle(bundle);
        content.restore(this, bundle, ItemSpriteSheet.POTION_HOLDER);
        room = ConsumableUse.Presentation.restore(this, bundle);
    }
}
