package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.ActionIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.AttackIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.LootIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.ResumeIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.StatusPane;
import com.shatteredpixel.shatteredpixeldungeon.ui.Tag;
import com.shatteredpixel.shatteredpixeldungeon.ui.Toolbar;
import com.watabou.noosa.Game;
import com.watabou.utils.PlatformSupport;
import dev.spdmaker.bridge.HeroSkillTag;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GameScene.class, remap = false)
abstract class HeroSkillSceneMixin extends PixelScene {
    @Shadow static GameScene scene;
    @Shadow private AttackIndicator attack;
    @Shadow private LootIndicator loot;
    @Shadow private ActionIndicator action;
    @Shadow private ResumeIndicator resume;
    @Shadow private Toolbar toolbar;
    @Shadow private StatusPane status;
    @Unique private HeroSkillTag spdBridge$skills;

    @Inject(method = "create", at = @At("RETURN"))
    private void spdBridge$skillTag(CallbackInfo ci) {
        if (NativePlay.active()) return;
        spdBridge$skills = new HeroSkillTag();
        spdBridge$skills.camera = uiCamera;
        add(spdBridge$skills);
    }

    @Inject(method = "layoutTags", at = @At("TAIL"))
    private static void spdBridge$layoutSkills(CallbackInfo ci) {
        if (scene != null) ((HeroSkillSceneMixin) (Object) scene).spdBridge$placeSkills();
    }

    @Unique private void spdBridge$placeSkills() {
        if (spdBridge$skills == null || !spdBridge$skills.visible) return;
        boolean left = SPDSettings.flipTags();
        var insets = Game.platform.getSafeInsets(PlatformSupport.INSET_ALL);
        float width = Tag.SIZE + (left ? insets.left : insets.right) / uiCamera.zoom;
        float top = left && SPDSettings.interfaceSize() > 0 ? status.top() : toolbar.top();
        if (attack.active) top = Math.min(top, attack.top());
        if (loot.visible) top = Math.min(top, loot.top());
        if (action.visible) top = Math.min(top, action.top());
        if (resume.visible) top = Math.min(top, resume.top());
        spdBridge$skills.setRect(left ? 0 : uiCamera.width - width, top - Tag.SIZE, width, Tag.SIZE);
        spdBridge$skills.flip(left);
    }
}
