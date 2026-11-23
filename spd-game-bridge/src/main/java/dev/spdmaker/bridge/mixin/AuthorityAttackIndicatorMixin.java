package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.ui.AttackIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.QuickSlotButton;
import dev.spdmaker.bridge.Authority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = AttackIndicator.class, remap = false)
abstract class AuthorityAttackIndicatorMixin {
    @Inject(method = "target", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$targetLogicalSlot(Char target, CallbackInfo ci) {
        if (!Authority.active()) return;
        QuickSlotButton.target(target);
        ci.cancel();
    }

    @Inject(method = "updateState", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$skipAttackTag(CallbackInfo ci) {
        if (Authority.active()) ci.cancel();
    }
}
