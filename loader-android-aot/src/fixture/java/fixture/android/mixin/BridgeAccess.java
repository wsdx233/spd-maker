package fixture.android.mixin;

import dev.spdmaker.api.TitleMenuItemSpec;
import dev.spdmaker.bridge.ui.TitleMenuView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(TitleMenuView.class)
public interface BridgeAccess {
    @Invoker(value = "modsBadge", remap = false)
    static TitleMenuItemSpec.Badge fixture$modsBadge() {
        throw new AssertionError("Static Tier 3 invoker did not weave");
    }
}
