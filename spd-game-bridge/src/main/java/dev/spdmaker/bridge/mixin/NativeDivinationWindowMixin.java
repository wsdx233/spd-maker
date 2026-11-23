package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import dev.spdmaker.bridge.NativeDivination;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfDivination$WndDivination", remap = false)
abstract class NativeDivinationWindowMixin extends Window implements NativeDivination {
    @Unique private Runnable spdBridge$dismiss;

    @Override public void roomDivinationDismiss(Runnable dismiss) { spdBridge$dismiss = dismiss; }

    @Override public void onBackPressed() {
        Runnable dismiss = spdBridge$dismiss;
        if (dismiss != null) dismiss.run();
        super.onBackPressed();
    }

    @Override public void destroy() {
        spdBridge$dismiss = null;
        super.destroy();
    }
}
