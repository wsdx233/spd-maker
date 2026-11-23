package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.scenes.TitleScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.IconButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.StyledButton;
import com.watabou.noosa.Image;
import dev.spdmaker.bridge.ui.TitleMenuView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TitleScene.class, remap = false)
abstract class TitleSceneMixin {
    @Shadow private Image title;
    @Shadow private IconButton btnFade;
    @Shadow private StyledButton btnPlay, btnSupport, btnRankings, btnJournal, btnNews, btnChanges, btnSettings, btnAbout;
    @Shadow private float uiAlpha;
    @Unique private TitleMenuView spdBridge$titleMenu;

    @Inject(method = "create", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/Badges;loadGlobal()V"))
    private void spdBridge$buildTitleMenu(CallbackInfo ci) {
        TitleScene scene = (TitleScene) (Object) this;
        spdBridge$titleMenu = new TitleMenuView(scene, title, btnFade,
                btnPlay, btnSupport, btnRankings, btnJournal, btnNews, btnChanges, btnSettings, btnAbout);
        scene.add(spdBridge$titleMenu);
    }

    @Inject(method = "updateFade", at = @At("TAIL"))
    private void spdBridge$fadeTitleMenu(CallbackInfo ci) {
        if (spdBridge$titleMenu != null) spdBridge$titleMenu.fade(uiAlpha);
    }
}
