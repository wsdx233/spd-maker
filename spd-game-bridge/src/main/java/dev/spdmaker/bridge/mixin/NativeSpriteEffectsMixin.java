package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.MobSprite;
import com.shatteredpixel.shatteredpixeldungeon.ui.CharHealthIndicator;
import com.watabou.noosa.MovieClip;
import com.watabou.noosa.Visual;
import com.watabou.noosa.tweeners.PosTweener;
import com.watabou.noosa.tweeners.Tweener;
import com.watabou.utils.Callback;
import com.watabou.utils.PointF;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RoomDeathVisual;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.bridge.RoomStepTweener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CharSprite.class, remap = false)
abstract class NativeSpriteEffectsMixin extends MovieClip implements RoomEffects.SpritePresentation {
    @Shadow protected PosTweener motion;
    @Shadow protected boolean sleeping;
    @Shadow private Tweener jumpTweener;
    @Shadow private Callback jumpCallback;
    @Shadow public boolean isMoving;
    @Shadow public Char ch;
    @Shadow protected float shadowOffset;
    @Shadow protected Animation attack;
    @Shadow protected Animation operate;
    @Shadow protected Animation zap;
    @Shadow protected Animation die;
    @Shadow protected CharHealthIndicator health;
    @Shadow public abstract void hideEmo();
    @Shadow public abstract void idle();
    @Shadow public abstract void play(Animation art);
    @Shadow public abstract void place(int cell);
    @Shadow public abstract void move(int from, int to);
    @Shadow public abstract void jump(int from, int to, float height, float duration, Callback done);
    @Shadow public abstract void linkVisuals(Char replacement);
    @Shadow public abstract void turnTo(int from, int to);

    @Unique private Animation spdBridge$roomAnimation;
    @Unique private RoomDeathVisual spdBridge$deathVisual;
    @Unique private RoomEffects.Event spdBridge$motionCue;
    @Unique private Callback spdBridge$motionDone;
    @Unique private float spdBridge$motionRate;
    @Unique private int spdBridge$visualCell = -1;
    @Unique private float spdBridge$lastMoveOverrun;
    @Unique private float spdBridge$lastMoveFinishedAt = -1f;

    @Override public float spdBridge$roomGesture(RoomEffects.Kind kind, int target, float rate) {
        if (!NativePlay.active() || ch == null) return 0;
        if (kind == RoomEffects.Kind.ATTACK) return spdBridge$gesture(attack, target, rate);
        if (kind == RoomEffects.Kind.OPERATE) return spdBridge$gesture(operate, target, rate);
        if (kind == RoomEffects.Kind.ZAP) return spdBridge$gesture(zap, target, rate);
        return 0;
    }

    @Override public void spdBridge$roomRead(Animation art) {
        if (NativePlay.active() && ch != null) spdBridge$gesture(art, ch.pos, 1f);
    }

    @Unique private float spdBridge$gesture(Animation art, int target, float rate) {
        if (!spdBridge$validArt(art) || paused) return 0;
        spdBridge$roomAnimation = spdBridge$visualCopy(art);
        spdBridge$roomAnimation.delay /= rate;
        turnTo(ch.pos, target);
        play(spdBridge$roomAnimation);
        return spdBridge$roomAnimation.frames.length * spdBridge$roomAnimation.delay;
    }

    @Unique private static boolean spdBridge$validArt(Animation art) {
        return art != null && art.frames != null && art.frames.length != 0 && Float.isFinite(art.delay) && art.delay > 0;
    }

    @Unique private static Animation spdBridge$visualCopy(Animation art) {
        // Subclasses use animation identity to trigger gameplay callbacks.
        Animation visual = art.clone();
        visual.looped = false;
        visual.delay = art.delay;
        return visual;
    }

    @Override public float spdBridge$roomDeath(int cell) {
        if (!spdBridge$validArt(die) || !spdBridge$beginDeathVisual(cell)) return 0;
        CharSprite sprite = (CharSprite) (Object) this;
        boolean fade = sprite instanceof MobSprite;
        if (fade) spdBridge$deathVisual = new RoomDeathVisual(sprite, die, cell);
        else listener = null;
        // Keep native animation identity for subclass rendering, but do not dispatch
        // completion to the sprite (including subclass death/gameplay callbacks).
        super.play(die, true);
        float duration = die.frames.length * die.delay;
        return fade ? duration + RoomDeathVisual.FADE_TIME : Math.min(2f, duration);
    }

    @Override public float spdBridge$roomFall(int cell) {
        if (!spdBridge$beginDeathVisual(cell)) return 0;
        spdBridge$deathVisual = new RoomDeathVisual((CharSprite) (Object) this, null, cell);
        return RoomDeathVisual.FALL_TIME;
    }

    @Unique private boolean spdBridge$beginDeathVisual(int cell) {
        if (!NativePlay.active() || parent == null || !alive || spdBridge$deathVisual != null) return false;
        place(cell);
        hideEmo();
        if (health != null) health.killAndErase();
        paused = false;
        sleeping = false;
        return true;
    }

    @Override public void spdBridge$roomClearDeath() {
        RoomDeathVisual visual = spdBridge$deathVisual;
        if (visual == null) return;
        spdBridge$deathVisual = null;
        visual.cancel();
        if (visual.playsDeathAnimation() && curAnim == die) super.play(null, true);
    }

    @Inject(method = {"kill()V", "destroy()V"}, at = @At("HEAD"))
    private void spdBridge$clearDeathOnRemoval(CallbackInfo ci) {
        spdBridge$roomClearDeath();
    }

    @Inject(method = "update()V", at = @At("HEAD"))
    private void spdBridge$updateDeathVisual(CallbackInfo ci) {
        if (spdBridge$deathVisual != null) {
            // Pending pre-death states must not fast-forward the animation or its fade.
            paused = false;
            sleeping = false;
        }
    }

    @Override public void spdBridge$roomRelink(Char replacement, boolean keepPosition) {
        // Specialised link() is an initializer: some implementations unconditionally add emitters.
        // Rebind the existing sprite and its health UI without reinitializing any of that art.
        int prior = ch.pos;
        ch.sprite = null;
        ch = replacement;
        replacement.sprite = (CharSprite) (Object) this;
        linkVisuals(replacement);
        if (health != null) health.target(replacement);
        if (!keepPosition && prior != replacement.pos) {
            turnTo(prior, replacement.pos);
            place(replacement.pos);
        }
        replacement.updateSpriteState();
    }

    @Override public void spdBridge$roomMotion(RoomEffects.Event cue, float rate, Callback done) {
        if (spdBridge$visualCell != cue.from) place(cue.from);
        // Starting movement overrides any in-flight gesture animation (e.g. operate after unlocking a door);
        // clear the tracked gesture so its never-firing completion cannot block spdBridge$roomIdle() later.
        spdBridge$roomAnimation = null;
        spdBridge$motionRate = rate;
        spdBridge$motionCue = cue;
        spdBridge$motionDone = done;
        if (cue.kind == RoomEffects.Kind.MOVE) {
            if ((Object) this instanceof com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite) {
                ((com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite) (Object) this).sprint(cue.first * rate);
            }
            move(cue.from, cue.to);
        } else jump(cue.from, cue.to, cue.first, cue.second / rate, null);
        // Some vanilla sprites deliberately teleport instead of constructing a tweener.
        if (motion == null && jumpTweener == null) {
            spdBridge$visualCell = cue.to;
            spdBridge$motionCue = null;
            spdBridge$motionDone = null;
            done.call();
        }
    }

    @Redirect(method = "move(II)V", at = @At(value = "NEW", target = "com/watabou/noosa/tweeners/PosTweener"),
            require = 1, allow = 1)
    private PosTweener spdBridge$walk(Visual sprite, PointF to, float vanilla) {
        if (spdBridge$motionCue == null || !NativePlay.active()) return new PosTweener(sprite, to, vanilla);
        RoomStepTweener step = new RoomStepTweener(sprite, to, vanilla / (spdBridge$motionCue.first * spdBridge$motionRate));
        float sinceLast = com.watabou.noosa.Game.timeTotal - spdBridge$lastMoveFinishedAt;
        if (spdBridge$lastMoveOverrun > 0f && sinceLast >= 0f && sinceLast <= 0.035f) {
            step.seedElapsed(spdBridge$lastMoveOverrun);
        }
        spdBridge$lastMoveOverrun = 0f;
        return step;
    }

    @Override public float spdBridge$roomMotionRemaining() {
        RoomEffects.Event cue = spdBridge$motionCue;
        if (cue == null) return 0f;
        if (cue.kind != RoomEffects.Kind.MOVE) return Float.POSITIVE_INFINITY;
        if (motion instanceof RoomStepTweener) return ((RoomStepTweener) motion).remaining();
        return motion != null ? Math.max(0f, motion.interval - motion.elapsed) : 0f;
    }

    @Override public boolean spdBridge$roomCheckMotion(boolean[] fov) {
        RoomEffects.Event cue = spdBridge$motionCue;
        if (cue == null) return false;
        if (ch != null && Dungeon.level != null && (ch == Dungeon.hero
                || RoomEffects.areaVisible(cue.kind, fov, Dungeon.level, cue.from, cue.to))) return true;
        Callback done = spdBridge$motionDone;
        if (ch != null && Dungeon.level != null) place(cue.to);
        else spdBridge$stopVisuals();
        if (done != null) done.call();
        return false;
    }

    @Override public void spdBridge$roomIdle() {
        if (spdBridge$motionCue == null && (spdBridge$roomAnimation == null || curAnim != spdBridge$roomAnimation)) {
            spdBridge$roomAnimation = null;
            idle();
        }
    }

    @Inject(method = "onComplete(Lcom/watabou/noosa/MovieClip$Animation;)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$visualOnlyGestureFinished(Animation animation, CallbackInfo ci) {
        if (NativePlay.active() && animation == spdBridge$roomAnimation) {
            spdBridge$roomAnimation = null;
            idle();
            ci.cancel();
        }
    }

    @Inject(method = "place(I)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$beforePlace(int cell, CallbackInfo ci) {
        if (!NativePlay.active()) return;
        spdBridge$visualCell = cell;
        spdBridge$stopVisuals();
    }

    @Inject(method = {"die()V", "kill()V"}, at = @At("HEAD"))
    private void spdBridge$onRemoval(CallbackInfo ci) {
        if (NativePlay.active()) spdBridge$stopVisuals();
    }

    @Unique private void spdBridge$stopVisuals() {
        boolean wasPlaying = spdBridge$motionCue != null || spdBridge$roomAnimation != null && curAnim == spdBridge$roomAnimation;
        spdBridge$motionCue = null;
        spdBridge$roomAnimation = null;
        spdBridge$motionDone = null;
        if (motion != null) {
            motion.killAndErase();
            motion = null;
            isMoving = false;
        }
        if (jumpTweener != null) {
            jumpTweener.killAndErase();
            jumpTweener = null;
            jumpCallback = null;
            shadowOffset = 0.25f;
        }
        if (wasPlaying) idle();
    }

    @Inject(method = "onComplete(Lcom/watabou/noosa/tweeners/Tweener;)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$roomMotionFinished(Tweener tween, CallbackInfo ci) {
        if (!NativePlay.active() || spdBridge$motionCue == null || tween != motion && tween != jumpTweener) return;
        ci.cancel();
        RoomEffects.Event finished = spdBridge$motionCue;
        Callback done = spdBridge$motionDone;
        if (finished.kind == RoomEffects.Kind.MOVE && tween instanceof RoomStepTweener) {
            spdBridge$lastMoveOverrun = ((RoomStepTweener) tween).overrun();
            spdBridge$lastMoveFinishedAt = com.watabou.noosa.Game.timeTotal;
        } else {
            spdBridge$lastMoveOverrun = 0f;
        }
        spdBridge$visualCell = finished.to;
        spdBridge$motionCue = null;
        spdBridge$motionDone = null;
        tween.killAndErase();
        motion = null;
        jumpTweener = null;
        jumpCallback = null;
        shadowOffset = .25f;
        isMoving = false;
        GameScene.sortMobSprites();
        if (done != null) done.call();
    }
}
