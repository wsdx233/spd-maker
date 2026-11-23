package dev.spdmaker.bridge.mixin;

import com.watabou.noosa.Game;
import dev.spdmaker.bridge.Authority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.watabou.noosa.Scene;

@Mixin(value = Game.class, remap = false)
abstract class AuthorityGameMixin {
    @Inject(method = "render()V", at = @At("HEAD"))
    private void spdBridge$markRenderOwner(CallbackInfo ci) {
        Authority.markRenderThread((Game) (Object) this);
    }

    @Inject(method = "switchScene(Ljava/lang/Class;Lcom/watabou/noosa/Game$SceneChangeCallback;)V",
            at = @At("HEAD"), cancellable = true)
    private static void spdBridge$protectForegroundScene(CallbackInfo ci) {
        Authority.requirePresentation("This action needs a scene that is not available in rooms yet");
        if (Authority.active()) ci.cancel();
    }

    @Inject(method = {"runOnRenderThread", "vibrate"}, at = @At("HEAD"), cancellable = true)
    private static void spdBridge$skipRenderDispatch(CallbackInfo ci) {
        if (Authority.active()) ci.cancel();
    }

    @Inject(method = "scene", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$noScene(CallbackInfoReturnable<Scene> cir) {
        if (Authority.active()) cir.setReturnValue(null);
    }
}
