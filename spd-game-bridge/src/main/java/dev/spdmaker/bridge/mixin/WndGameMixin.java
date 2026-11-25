package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.ui.RedButton;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndGame;
import com.watabou.noosa.NinePatch;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.ui.FrameTraceWindow;
import dev.spdmaker.bridge.ui.MenuAccess;
import dev.spdmaker.bridge.ui.ModsScene;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = WndGame.class, remap = false)
abstract class WndGameMixin {
    @Inject(method = "addButton", at = @At("HEAD"))
    private void spdBridge$skinRoomButton(RedButton button, CallbackInfo ci) {
        if (!NativePlay.active()) return;
        // Keep vanilla callbacks, icons and disabled logic; change only the chrome.
        MenuAccess.Background access = (MenuAccess.Background) button;
        NinePatch old = access.spdBridge$getBackground();
        NinePatch gray = Chrome.get(Chrome.Type.GREY_BUTTON_TR);
        button.replace(old, gray);
        access.spdBridge$setBackground(gray);
        old.destroy();
    }

    @Redirect(method = "<init>()V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/windows/WndGame;resize(II)V"))
    private void spdBridge$pauseGroup(WndGame window, int width, int height) {
        NativePlay.Controller controller = NativePlay.controller();
        if (controller != null) height = controller.addPauseControls(window, width, height);
        height = ModsScene.addDevPauseControl(window, width, height);
        height = FrameTraceWindow.addPauseControl(window, width, height);
        window.resize(width, height);
    }
}
