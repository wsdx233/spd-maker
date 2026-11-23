package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.ui.QuickSlotButton;
import com.watabou.noosa.Image;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = QuickSlotButton.class, remap = false)
abstract class NativeQuickSlotButtonMixin implements NativePlay.QuickslotAccess {
    @Shadow private int slotNum;
    @Shadow private Image crossB, crossM;
    @Shadow private static QuickSlotButton[] instance;
    @Shadow public static int targetingSlot;

    @Override public int roomSlot() { return slotNum; }

    @Inject(method = "cancel()V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$cancelCrosshairs(CallbackInfo ci) {
        if (!NativePlay.roomRender()) return;
        if (targetingSlot >= 0 && targetingSlot < instance.length) {
            QuickSlotButton button = instance[targetingSlot];
            if (button != null) {
                NativeQuickSlotButtonMixin slot = (NativeQuickSlotButtonMixin) (Object) button;
                slot.crossB.visible = false;
                slot.crossM.remove();
            }
        }
        targetingSlot = -1;
        ci.cancel();
    }

    @Inject(method = "useTargeting(I)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$guardMissingSlot(int slot, CallbackInfo ci) {
        if (NativePlay.roomRender() && (slot < 0 || slot >= instance.length || instance[slot] == null)) ci.cancel();
    }

    @Inject(method = "target", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$visibleTargetOnly(Char target, CallbackInfo ci) {
        if (NativePlay.roomRender() && !NativePlay.validTarget(target)) ci.cancel();
    }
}
