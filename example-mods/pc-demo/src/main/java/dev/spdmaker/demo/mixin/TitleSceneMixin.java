package dev.spdmaker.demo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.shatteredpixel.shatteredpixeldungeon.scenes.TitleScene;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = TitleScene.class, remap = false)
abstract class TitleSceneMixin {
    // Decorate just the value passed into the title label, before vanilla measures it.
    @ModifyExpressionValue(method = "create()V", at = @At(value = "FIELD",
            target = "Lcom/watabou/noosa/Game;version:Ljava/lang/String;"), remap = false)
    private String spdDemo$labelVersion(String version) {
        return version + " [spd_demo]";
    }
}
