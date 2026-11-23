package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.sprites.GooSprite;
import dev.spdmaker.bridge.Authority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GooSprite.class, remap = false)
abstract class AuthorityGooSpriteMixin {
    @Inject(method = {"pumpUp", "spray", "triggerEmitters"}, at = @At("HEAD"), cancellable = true)
    private void spdBridge$skipGooVisuals(CallbackInfo ci) {
        if (Authority.active()) ci.cancel();
    }

    @Inject(method = "pumpAttack", at = @At("HEAD"), cancellable = true)
    private void spdBridge$finishPumpAttack(CallbackInfo ci) {
        if (!Authority.active()) return;
        ((GooSprite) (Object) this).ch.onAttackComplete();
        ci.cancel();
    }
}
