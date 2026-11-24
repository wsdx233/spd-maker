package dev.spdmaker.bridge.mixin;

import com.watabou.noosa.Game;
import com.watabou.noosa.Scene;
import dev.spdmaker.bridge.GameEvents;
import dev.spdmaker.bridge.LuaDevelopment;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Game.class, remap = false)
abstract class GameMixin {
    @Redirect(method = "switchScene()V", at = @At(value = "INVOKE", target = "Lcom/watabou/noosa/Scene;create()V"))
    private void spdBridge$sceneCreated(Scene scene) {
        NativePlay.beforeSceneCreate(scene);
        GameEvents.gameInit();
        scene.create();
        LuaDevelopment.sceneCreated(scene);
        GameEvents.sceneCreated(scene);
    }
}
