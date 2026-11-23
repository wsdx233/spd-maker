package dev.spdmaker.bridge.mixin;

import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import dev.spdmaker.bridge.NativeHeroSelect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.scenes.HeroSelectScene$2", remap = false)
abstract class NativeHeroSelectConfirmMixin {
    @Inject(method = "onClick()V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$roomClick(CallbackInfo ci) {
        if (NativeHeroSelect.active()) {
            NativeHeroSelect.finish(true);
            ci.cancel();
        }
    }
}
