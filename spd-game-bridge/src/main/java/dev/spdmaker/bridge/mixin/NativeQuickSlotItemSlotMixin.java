package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.ui.QuickSlotButton;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pointer, middle button and the bound quickslot key all use the same ItemSlot click. */
@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.ui.QuickSlotButton$1", remap = false)
abstract class NativeQuickSlotItemSlotMixin {
    @Shadow @Final private QuickSlotButton this$0;

    @Inject(method = "onClick()V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$roomQuickslot(CallbackInfo ci) {
        if (!NativePlay.active()) return;
        NativePlay.quickslot(((NativePlay.QuickslotAccess) this$0).roomSlot());
        ci.cancel();
    }
}
