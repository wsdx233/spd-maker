package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.ui.QuickSlotButton;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = QuickSlotButton.class, remap = false)
abstract class AuthorityQuickSlotMixin {
    @Shadow public static Char lastTarget;

    @Inject(method = "set(ILcom/shatteredpixel/shatteredpixeldungeon/items/Item;)V",
            at = @At("HEAD"), cancellable = true)
    private static void spdBridge$sendBinding(int slot, Item item, CallbackInfo ci) {
        NativePlay.Controller room = NativePlay.controller();
        if (room != null) {
            room.bindQuickslot(slot, item);
            ci.cancel();
        }
    }

    @Redirect(method = "refresh", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/SPDSettings;quickslotWaterskin(Z)V"))
    private static void spdBridge$rememberSoloPreference(boolean value) {
        if (!NativePlay.active()) SPDSettings.quickslotWaterskin(value);
    }

    @Inject(method = {"refresh", "cancel"}, at = @At("HEAD"), cancellable = true)
    private static void spdBridge$skipSlotWidgets(CallbackInfo ci) {
        if (Authority.active()) ci.cancel();
    }

    @Inject(method = "target", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$logicalTarget(Char target, CallbackInfo ci) {
        if (!Authority.active()) return;
        if (target != null && target.alignment != Char.Alignment.ALLY && !Char.hasProp(target, Char.Property.OBJECT)) {
            lastTarget = target;
        }
        ci.cancel();
    }
}
