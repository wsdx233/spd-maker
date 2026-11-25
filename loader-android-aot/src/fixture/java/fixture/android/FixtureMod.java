package fixture.android;

import com.shatteredpixel.shatteredpixeldungeon.scenes.TitleScene;
import dev.spdmaker.api.ModContext;
import dev.spdmaker.api.SpdMod;
import fixture.android.mixin.BridgeAccess;
import fixture.android.mixin.TitleAccess;
import java.io.IOException;
import java.io.UncheckedIOException;

public final class FixtureMod implements SpdMod {
    @Override public void register(ModContext context) {
        if (!TitleAccess.class.isAssignableFrom(TitleScene.class)) {
            throw new IllegalStateException("Mixed API entrypoint cannot see the woven title scene");
        }
        BridgeAccess.fixture$modsBadge();
        try {
            if (!context.resources().readText("fixture/tier3-caption.txt").trim().equals("Tier 3 loaded")) {
                throw new IllegalStateException("Mixed API entrypoint got the wrong resource");
            }
        } catch (IOException e) { throw new UncheckedIOException(e); }
        System.out.println("SPD Tier 3 fixture reached API entrypoint");
    }
}
