package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndChooseAbility;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndChooseSubclass;
import com.watabou.noosa.Gizmo;
import dev.spdmaker.bridge.NativeClassPrompt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = {WndChooseSubclass.class, WndChooseAbility.class}, remap = false)
abstract class NativeClassChoiceWindowMixin extends Window implements NativeClassPrompt.Chooser {
    @Unique private NativeClassPrompt spdBridge$classPrompt;

    @Override public NativeClassPrompt roomClassPrompt() { return spdBridge$classPrompt; }
    @Override public void roomClassPrompt(NativeClassPrompt prompt) { spdBridge$classPrompt = prompt; }

    @Override public int roomChoiceTarget(Gizmo button) {
        int count = 0;
        for (int i = 0; i < length; i++) {
            Gizmo member = members.get(i);
            if (member instanceof NativeClassPrompt.ChoiceButton) {
                if (member == button) return count + 1;
                count++;
            }
        }
        // The shuffle button follows the manual choices on the wire.
        return button instanceof NativeClassPrompt.ChoiceButton ? 0 : count + 1;
    }

    @Override public void hide() {
        if (spdBridge$classPrompt != null) spdBridge$classPrompt.dismissed();
        super.hide();
    }
}

/** The $1 shuffle and $3 info buttons both open a native child in the scene, not in the chooser. */
@Mixin(targets = {
        "com.shatteredpixel.shatteredpixeldungeon.windows.WndChooseSubclass$1",
        "com.shatteredpixel.shatteredpixeldungeon.windows.WndChooseSubclass$3",
        "com.shatteredpixel.shatteredpixeldungeon.windows.WndChooseAbility$1",
        "com.shatteredpixel.shatteredpixeldungeon.windows.WndChooseAbility$3"
}, remap = false)
abstract class NativeClassChoiceChildMixin {
    @Redirect(method = "onClick()V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/scenes/GameScene;show(Lcom/shatteredpixel/shatteredpixeldungeon/ui/Window;)V"), allow = 1)
    private void spdBridge$showChild(Window child) {
        NativeClassPrompt.showChild((Gizmo) (Object) this, child);
    }
}

@Mixin(targets = {
        "com.shatteredpixel.shatteredpixeldungeon.windows.WndChooseSubclass$2",
        "com.shatteredpixel.shatteredpixeldungeon.windows.WndChooseAbility$2"
}, remap = false)
abstract class NativeClassChoiceButtonMixin implements NativeClassPrompt.ChoiceButton {

    @Redirect(method = "onClick()V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/scenes/GameScene;show(Lcom/shatteredpixel/shatteredpixeldungeon/ui/Window;)V"), allow = 1)
    private void spdBridge$showConfirmation(Window child) {
        NativeClassPrompt.showChild((Gizmo) (Object) this, child);
    }
}

/** Intercept either native confirmation before it can draw RNG, use an item, or change any hero state. */
@Mixin(targets = {
        "com.shatteredpixel.shatteredpixeldungeon.windows.WndChooseSubclass$1$1",
        "com.shatteredpixel.shatteredpixeldungeon.windows.WndChooseSubclass$2$1",
        "com.shatteredpixel.shatteredpixeldungeon.windows.WndChooseAbility$1$1",
        "com.shatteredpixel.shatteredpixeldungeon.windows.WndChooseAbility$2$1"
}, remap = false)
abstract class NativeClassChoiceConfirmMixin implements NativeClassPrompt.Confirmation {
    @Unique private NativeClassPrompt spdBridge$classPrompt;
    @Unique private int spdBridge$target;
    @Unique private boolean spdBridge$random;

    @Override public void roomConfirmation(NativeClassPrompt prompt, int target, boolean random) {
        spdBridge$classPrompt = prompt;
        spdBridge$target = target;
        spdBridge$random = random;
    }

    @Inject(method = "onSelect(I)V", at = @At("HEAD"), cancellable = true, allow = 1)
    private void spdBridge$confirm(int index, CallbackInfo ci) {
        if (spdBridge$classPrompt == null) return;
        if (index == 0) spdBridge$classPrompt.confirmed((Window) (Object) this, spdBridge$target, spdBridge$random);
        ci.cancel();
    }
}
