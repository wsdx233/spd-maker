package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.watabou.noosa.Gizmo;
import dev.spdmaker.bridge.NativeGhostOutfit;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Objects;
import java.util.function.IntConsumer;

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose$WndGhostHero", remap = false)
abstract class NativeGhostOutfitWindowMixin extends Window implements NativeGhostOutfit {
    @Unique private boolean spdBridge$roomOutfit;
    @Unique private IntConsumer spdBridge$answer;

    @Override public void roomOutfitAnswer(IntConsumer answer) {
        if (spdBridge$roomOutfit) throw new IllegalStateException("Outfit prompt already bound");
        spdBridge$answer = Objects.requireNonNull(answer);
        spdBridge$roomOutfit = true;
    }

    @Override public boolean roomOutfitChoose(int target) {
        if (!spdBridge$roomOutfit) return false;
        IntConsumer answer = spdBridge$answer;
        if (answer != null) {
            spdBridge$answer = null;
            hide();
            answer.accept(target);
        }
        return true;
    }

    @Override public void onBackPressed() {
        if (!roomOutfitChoose(0)) super.onBackPressed();
    }

    @Override public void destroy() {
        spdBridge$answer = null;
        super.destroy();
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose$WndGhostHero$1", remap = false)
abstract class NativeGhostWeaponButtonMixin {
    @Inject(method = "onClick()V", at = @At("HEAD"), cancellable = true, allow = 1)
    private void spdBridge$selectWeapon(CallbackInfo ci) {
        Gizmo parent = ((Gizmo) (Object) this).parent;
        if (parent instanceof NativeGhostOutfit && ((NativeGhostOutfit) parent).roomOutfitChoose(1)) ci.cancel();
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose$WndGhostHero$2", remap = false)
abstract class NativeGhostArmorButtonMixin {
    @Inject(method = "onClick()V", at = @At("HEAD"), cancellable = true, allow = 1)
    private void spdBridge$selectArmor(CallbackInfo ci) {
        Gizmo parent = ((Gizmo) (Object) this).parent;
        if (parent instanceof NativeGhostOutfit && ((NativeGhostOutfit) parent).roomOutfitChoose(2)) ci.cancel();
    }
}
