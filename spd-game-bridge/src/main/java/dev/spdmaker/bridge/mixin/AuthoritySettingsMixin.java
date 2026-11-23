package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SPDSettings.class, remap = false)
abstract class AuthoritySettingsMixin {
    @Inject(method = "intro()Z", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$noTutorialDoors(CallbackInfoReturnable<Boolean> cir) {
        // The introductory floor relies on GameScene scripts to open its hidden doors.
        if (Authority.active() || NativePlay.active()) cir.setReturnValue(false);
    }
}
