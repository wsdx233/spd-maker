package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import dev.spdmaker.bridge.HeroActions;
import dev.spdmaker.bridge.RegisteredPotion;
import dev.spdmaker.bridge.RegisteredScroll;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Talent.class, remap = false)
abstract class HeroTalentItemEffectMixin {
    @Inject(method = "onFoodEaten", at = @At("RETURN"))
    private static void spdBridge$food(Hero hero, float energy, Item food, CallbackInfo ci) {
        HeroActions.item(hero, food, HeroActions.ItemUse.FOOD);
    }

    @Inject(method = "onPotionUsed", at = @At("RETURN"))
    private static void spdBridge$potion(Hero hero, int cell, float factor, CallbackInfo ci) {
        Item item = HeroActions.currentItem();
        if (!(item instanceof RegisteredPotion)) HeroActions.item(hero, item instanceof Potion ? item : null, HeroActions.ItemUse.POTION);
    }

    @Inject(method = "onScrollUsed", at = @At("RETURN"))
    private static void spdBridge$scroll(Hero hero, int cell, float factor, Class<? extends Item> type, CallbackInfo ci) {
        Item item = HeroActions.currentItem();
        if (!(item instanceof RegisteredScroll)) HeroActions.item(hero, item instanceof Scroll && type.isInstance(item) ? item : null,
                HeroActions.ItemUse.SCROLL);
    }

    @Inject(method = "onArtifactUsed", at = @At("RETURN"))
    private static void spdBridge$artifact(Hero hero, CallbackInfo ci) {
        Item item = HeroActions.currentItem();
        HeroActions.item(hero, item instanceof Artifact ? item : null, HeroActions.ItemUse.ARTIFACT);
    }
}

@Mixin(value = Wand.class, remap = false)
abstract class HeroWandEffectMixin {
    @Inject(method = "wandUsed", at = @At("HEAD"))
    private void spdBridge$wand(CallbackInfo ci) {
        HeroActions.item(Dungeon.hero, (Wand) (Object) this, HeroActions.ItemUse.WAND);
    }
}

@Mixin(value = Mob.class, remap = false)
abstract class HeroKillEffectMixin {
    @Inject(method = "die", at = @At("RETURN"))
    private void spdBridge$kill(Object source, CallbackInfo ci) {
        if (source instanceof Hero) HeroActions.kill((Hero) source, (Mob) (Object) this);
        else if (source instanceof Wand) HeroActions.kill(Dungeon.hero, (Mob) (Object) this);
    }
}
