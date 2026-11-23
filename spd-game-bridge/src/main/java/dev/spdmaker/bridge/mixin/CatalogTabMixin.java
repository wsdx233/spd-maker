package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.ui.ScrollingGridPane;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndJournal;
import dev.spdmaker.bridge.ModJournal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = WndJournal.CatalogTab.class, remap = false)
abstract class CatalogTabMixin {
    @Shadow public static int currentItemIdx;
    @Redirect(method = "updateList()V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/ui/ScrollingGridPane;setRect(FFFF)Lcom/watabou/noosa/ui/Component;"))
    private com.watabou.noosa.ui.Component spdBridge$append(ScrollingGridPane grid, float x, float y, float width, float height) {
        ModJournal.append(grid, currentItemIdx);
        return grid.setRect(x, y, width, height);
    }
}
