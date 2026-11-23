package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.ui.Button;
import dev.spdmaker.bridge.ui.MenuAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = Button.class, remap = false)
abstract class TitleMenuButtonAccess implements MenuAccess.Action {
    @Shadow protected abstract void onClick();
    @Shadow protected abstract boolean onLongClick();
    @Unique @Override public void spdBridge$titleClick() { onClick(); }
    @Unique @Override public boolean spdBridge$titleLongClick() { return onLongClick(); }
}
