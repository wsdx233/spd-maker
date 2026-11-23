package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.ui.RedButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndUpgrade;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.watabou.noosa.Gizmo;
import dev.spdmaker.bridge.NativeUpgradePrompt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Objects;
import java.util.function.IntConsumer;

@Mixin(value = WndUpgrade.class, remap = false)
abstract class NativeUpgradeWindowMixin extends Window implements NativeUpgradePrompt {
    @Shadow private RedButton btnUpgrade;
    @Unique private IntConsumer spdBridge$upgradeAnswer;
    @Unique private boolean spdBridge$remoteUpgrade;

    @Override public void roomUpgradeAnswer(IntConsumer answer) {
        if (spdBridge$remoteUpgrade) throw new IllegalStateException("Upgrade prompt already bound");
        spdBridge$upgradeAnswer = Objects.requireNonNull(answer);
        spdBridge$remoteUpgrade = true;
        // The room decision gate, not the mirrored hero's solo turn state, owns input.
        btnUpgrade.enable(true);
    }

    @Override public boolean roomUpgradeChoose(int target) {
        if (!spdBridge$remoteUpgrade) return false;
        IntConsumer answer = spdBridge$upgradeAnswer;
        if (answer != null) {
            spdBridge$upgradeAnswer = null;
            hide();
            answer.accept(target);
        }
        return true;
    }

    @Inject(method = "onBackPressed()V", at = @At("HEAD"), cancellable = true, allow = 1)
    private void spdBridge$back(CallbackInfo ci) {
        if (roomUpgradeChoose(0)) ci.cancel();
    }

    @Inject(method = "getItemSelector", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
    private void spdBridge$skipSoloRestore(CallbackInfoReturnable<WndBag.ItemSelector> cir) {
        if (spdBridge$remoteUpgrade) cir.setReturnValue(null);
    }

    @Override public void destroy() {
        // Prompt replacement and scene teardown are not user input.
        spdBridge$upgradeAnswer = null;
        super.destroy();
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.windows.WndUpgrade$1", remap = false)
abstract class NativeUpgradeConfirmButtonMixin {
    @Inject(method = "onClick()V", at = @At("HEAD"), cancellable = true, allow = 1)
    private void spdBridge$confirm(CallbackInfo ci) {
        if (((Gizmo) (Object) this).parent instanceof NativeUpgradePrompt
                && ((NativeUpgradePrompt) ((Gizmo) (Object) this).parent).roomUpgradeChoose(1)) ci.cancel();
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.windows.WndUpgrade$2", remap = false)
abstract class NativeUpgradeBackButtonMixin {
    @Inject(method = "onClick()V", at = @At("HEAD"), cancellable = true, allow = 1)
    private void spdBridge$back(CallbackInfo ci) {
        if (((Gizmo) (Object) this).parent instanceof NativeUpgradePrompt
                && ((NativeUpgradePrompt) ((Gizmo) (Object) this).parent).roomUpgradeChoose(2)) ci.cancel();
    }
}
