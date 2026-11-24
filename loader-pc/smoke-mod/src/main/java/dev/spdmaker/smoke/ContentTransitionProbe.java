package dev.spdmaker.smoke;

import com.shatteredpixel.shatteredpixeldungeon.scenes.InterlevelScene;
import com.watabou.utils.DeviceCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = InterlevelScene.class, remap = false)
abstract class ContentTransitionProbe {
    @Redirect(method = "create()V", at = @At(value = "INVOKE",
            target = "Lcom/watabou/utils/DeviceCompat;isDebug()Z", ordinal = 1))
    private boolean spdSmoke$skipStoryPrompt() {
        // The fixture drives gameplay without a user to dismiss the region introduction.
        return "start".equals(System.getProperty("spd.smoke.content")) || DeviceCompat.isDebug();
    }
}
