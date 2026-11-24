package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.effects.BadgeBanner;
import com.watabou.noosa.Image;
import dev.spdmaker.bridge.ModProgress;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(BadgeBanner.class)
abstract class ProgressBadgeBannerMixin extends Image implements ModProgress.BadgeArt {
    @Override public void spdBridge$replaceArt(Image art) {
        texture(art.texture);
        frame(art.frame());
        width = height = BadgeBanner.SIZE;
        origin.set(width / 2f, height / 2f);
        updateVertices();
    }
}
