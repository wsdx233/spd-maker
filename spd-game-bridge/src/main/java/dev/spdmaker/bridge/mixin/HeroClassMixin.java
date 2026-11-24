package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.bridge.HeroActions;
import dev.spdmaker.bridge.StartingInventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = HeroClass.class, remap = false)
abstract class HeroClassMixin {
    @Inject(method = "initHero", at = @At("HEAD"))
    private void spdBridge$bindHero(Hero hero, CallbackInfo ci) {
        HeroArchetypes.bind(hero, (HeroClass) (Object) this);
    }

    @Redirect(method = "initHero", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroClass;ordinal()I"))
    private int spdBridge$baseLoadout(HeroClass cls, Hero hero) {
        return HeroArchetypes.kitOrdinal(cls, hero);
    }

    @Inject(method = "spritesheet", at = @At("HEAD"), cancellable = true)
    private void spdBridge$customSheet(CallbackInfoReturnable<String> cir) {
        HeroClass cls = (HeroClass) (Object) this;
        if (HeroArchetypes.isSlot(cls)) cir.setReturnValue(HeroArchetypes.spritesheet(HeroArchetypes.id(cls)));
    }

    @Inject(method = "splashArt", at = @At("HEAD"), cancellable = true)
    private void spdBridge$customSplash(CallbackInfoReturnable<String> cir) {
        HeroClass cls = (HeroClass) (Object) this;
        if (HeroArchetypes.isSlot(cls)) cir.setReturnValue(HeroArchetypes.splash(HeroArchetypes.id(cls)));
    }

    // This unconditional query follows all vanilla loadout branches.
    @Redirect(method = "initHero(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;)V",
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/SPDSettings;quickslotWaterskin()Z"), remap = false)
    private boolean spdBridge$finishLoadout(Hero hero) {
        if (HeroArchetypes.isSlot((HeroClass) (Object) this)) {
            HeroArchetypes.grantKit(hero);
            HeroArchetypes.applyStartingStats(hero);
            ((HeroActions.Initializable) hero).spdBridge$markInit();
        }
        StartingInventory.grantTo(hero);
        return SPDSettings.quickslotWaterskin();
    }

    @Redirect(method = "title()Ljava/lang/String;", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/messages/Messages;get(Ljava/lang/Class;Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"))
    private String spdBridge$heroTitle(Class<?> type, String key, Object[] args) {
        return HeroArchetypes.isSlot((HeroClass) (Object) this) ? HeroArchetypes.name() : Messages.get(type, key, args);
    }

    @Redirect(method = {"desc()Ljava/lang/String;", "shortDesc()Ljava/lang/String;"}, at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/messages/Messages;get(Ljava/lang/Class;Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"))
    private String spdBridge$heroDescription(Class<?> type, String key, Object[] args) {
        return HeroArchetypes.isSlot((HeroClass) (Object) this) ? HeroArchetypes.description() : Messages.get(type, key, args);
    }
}
