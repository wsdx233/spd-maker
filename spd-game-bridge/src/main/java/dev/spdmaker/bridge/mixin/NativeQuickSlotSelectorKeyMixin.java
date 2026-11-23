package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.ui.QuickSlotButton;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.ui.Toolbar$1", remap = false)
abstract class NativeQuickSlotSelectorKeyMixin {
    @Inject(method = "onClick()V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$answerArmedRoomSlot(CallbackInfo ci) {
        if (NativePlay.active() && QuickSlotButton.targetingSlot >= 0) {
            NativePlay.quickslot(QuickSlotButton.targetingSlot);
            ci.cancel();
        }
    }
}
