package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.ui.Toolbar$5", remap = false)
abstract class NativeSearchButtonMixin {
    @Redirect(method = "onClick()V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/scenes/CellSelector$Listener;onSelect(Ljava/lang/Integer;)V"))
    private void spdBridge$finishExamination(CellSelector.Listener informer, Integer cell) {
        // On the second click vanilla clears examining, then the solo actor eventually calls ready().
        // The room has no local actor turn. Restore the normal map listener in the same click.
        if (NativePlay.hasCellSelector(informer)) GameScene.ready();
        else informer.onSelect(cell);
    }
}
