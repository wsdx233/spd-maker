package dev.spdmaker.bridge.mixin;

import dev.spdmaker.bridge.RegisteredSprites;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.watabou.noosa.MovieClip.Animation;
import org.spongepowered.asm.mixin.Mixin;

/** Exposes only the reusable art, not the actor-specific sprite behavior. */
@Mixin(CharSprite.class)
abstract class CharSpriteAnimationsMixin implements RegisteredSprites.Animations {
    @org.spongepowered.asm.mixin.Shadow protected Animation idle, run, attack, operate, die;

    @Override public Animation spdBridge$getIdle() { return idle; }
    @Override public Animation spdBridge$getRun() { return run; }
    @Override public Animation spdBridge$getAttack() { return attack; }
    @Override public Animation spdBridge$getOperate() { return operate; }
    @Override public Animation spdBridge$getDie() { return die; }
}
