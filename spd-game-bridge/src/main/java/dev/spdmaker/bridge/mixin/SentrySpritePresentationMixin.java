package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.sprites.SentrySprite;
import com.watabou.noosa.MovieClip.Animation;
import dev.spdmaker.bridge.SentryPresentation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = SentrySprite.class, remap = false)
abstract class SentrySpritePresentationMixin implements SentryPresentation {
    @Shadow @Final private Animation charging;
    @Shadow public abstract void play(Animation anim);

    @Override public void spdBridge$roomCharge(boolean active) {
        if (active) play(charging);
        else ((SentrySprite) (Object) this).idle();
    }
}
