package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.scenes.TitleScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.WelcomeScene;
import dev.spdmaker.bridge.ui.PlatformHostBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = WelcomeScene.class, remap = false)
abstract class WelcomeSceneMixin {
    @Inject(method = "create", at = @At(value = "INVOKE",
            target = "Lcom/watabou/noosa/audio/Music;playTracks([Ljava/lang/String;[FZ)V"), cancellable = true)
    private void spdBridge$titleFirst(CallbackInfo ci) {
        if (!PlatformHostBridge.Host.current().managesInstances()) return;
        int version = SPDSettings.version();
        // Preserve native temporary-save recovery and the upgrade flow for existing versions.
        if (version != 0 && version != ShatteredPixelDungeon.versionCode) return;
        if (version == 0) SPDSettings.version(ShatteredPixelDungeon.versionCode);
        // Leave intro enabled: Play still leads into the vanilla tutorial.
        ShatteredPixelDungeon.switchNoFade(TitleScene.class);
        ci.cancel();
    }
}
