package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Badges;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.HeroProgression;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Badges.class, remap = false)
abstract class AuthorityBadgesMixin {
    @Inject(method = {"loadGlobal()V", "saveGlobal(Z)V", "displayBadge(Lcom/shatteredpixel/shatteredpixeldungeon/Badges$Badge;)V",
            "unlock(Lcom/shatteredpixel/shatteredpixeldungeon/Badges$Badge;)V", "disown(Lcom/shatteredpixel/shatteredpixeldungeon/Badges$Badge;)V"},
            at = @At("HEAD"), cancellable = true)
    private static void spdBridge$skipGlobalBadges(CallbackInfo ci) {
        if (Authority.active()) ci.cancel();
    }

    @Inject(method = "isUnlocked", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$skipProfileBadges(CallbackInfoReturnable<Boolean> cir) {
        if (Authority.active()) cir.setReturnValue(false);
    }

    @Redirect(method = "showCompletionProgress", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroSubClass;values()[Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroSubClass;"))
    private static HeroSubClass[] spdBridge$vanillaSubclassBadges() {
        return java.util.Arrays.stream(HeroSubClass.values()).filter(subclass -> !HeroProgression.isSlot(subclass))
                .toArray(HeroSubClass[]::new);
    }
}
