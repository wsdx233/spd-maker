package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.ui.RedButton;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndJournal;
import com.watabou.noosa.ui.Component;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.bridge.ui.ProgressUi;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WndJournal.BadgesTab.class)
abstract class ProgressBadgesTabMixin extends Component {
    @Shadow private Component badgesGlobal;
    @Unique private RedButton spdBridge$gallery;

    @Inject(method = "createChildren()V", at = @At("RETURN"))
    private void spdBridge$addGallery(CallbackInfo ci) {
        if (ModRuntime.badges().isEmpty()) return;
        spdBridge$gallery = ProgressUi.galleryButton();
        add(spdBridge$gallery);
    }

    @Inject(method = "layout()V", at = @At("RETURN"))
    private void spdBridge$layoutGallery(CallbackInfo ci) {
        if (spdBridge$gallery == null) return;
        spdBridge$gallery.setRect(x, bottom() - 16, width, 16);
        badgesGlobal.setSize(width, badgesGlobal.height() - 17);
    }

    @Inject(method = "updateList()V", at = @At("RETURN"))
    private void spdBridge$toggleGallery(CallbackInfo ci) {
        if (spdBridge$gallery != null) spdBridge$gallery.visible = spdBridge$gallery.active = badgesGlobal.visible;
    }
}
