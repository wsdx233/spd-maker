package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.StyledButton;
import com.watabou.noosa.NinePatch;
import dev.spdmaker.bridge.ui.MenuAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = StyledButton.class, remap = false)
abstract class PauseButtonAccessor implements MenuAccess.Background, MenuAccess.Label {
    @Shadow protected NinePatch bg;
    @Shadow protected RenderedTextBlock text;
    @Unique @Override public RenderedTextBlock spdBridge$titleLabel() { return text; }
    @Unique @Override public NinePatch spdBridge$getBackground() { return bg; }
    @Unique @Override public void spdBridge$setBackground(NinePatch background) { bg = background; }
}
