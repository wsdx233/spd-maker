package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GLog.class, remap = false)
abstract class RoomLogMixin {
    @Inject(method = "i(Ljava/lang/String;[Ljava/lang/Object;)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$log(String text, Object[] args, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomEffects.log(text, args);
        ci.cancel();
    }

    @Inject(method = "newLine()V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$line(CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomEffects.logLine();
        ci.cancel();
    }
}
