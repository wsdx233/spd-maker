package fixture.android.mixin;

import com.shatteredpixel.shatteredpixeldungeon.scenes.TitleScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.RedButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TitleScene.class)
public abstract class TitleMarker {
    @Inject(method = "create()V", at = @At("RETURN"), require = 1, remap = false)
    private void tier3Fixture$markTitle(CallbackInfo ci) {
        TitleScene title = (TitleScene) (Object) this;
        TitleAccess access = (TitleAccess) title;
        if (access.fixture$getTitle() == null) throw new AssertionError("Tier 3 accessor returned no title");
        access.fixture$updateFade();
        RedButton marker = Caption.button();
        marker.setRect(4, 22, 74, 16);
        title.add(marker);
        System.out.println("SPD Tier 3 fixture reached TitleScene.create");
    }

    @Inject(method = "notOnThisKernel()V", at = @At("HEAD"), require = 0, remap = false)
    private void tier3Fixture$optional(CallbackInfo ci) {
        throw new AssertionError("Optional fixture method should be absent");
    }

    public static final class Caption {
        public static RedButton button() { return new RedButton(FixtureText.caption()); }
    }
}
