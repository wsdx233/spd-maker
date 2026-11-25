package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.watabou.noosa.Group;
import com.watabou.noosa.MovieClip;
import com.watabou.noosa.tweeners.Tweener;

/** Owns the completion listener and exactly one sibling tweener for a terminal room visual. */
public final class RoomDeathVisual extends Tweener implements MovieClip.Listener {
    public static final float FADE_TIME = 3f;
    public static final float FALL_TIME = 1f;

    private final CharSprite sprite;
    private final Group owner;
    private final MovieClip.Animation death;
    private final MovieClip.Listener priorListener;
    private final float startAm, startAa;
    private final float startScaleX, startScaleY, startOriginX, startOriginY, startY, startAngle, startSpin;
    private boolean fading;
    private float fadeFrom;

    public RoomDeathVisual(CharSprite sprite, MovieClip.Animation death, int cell) {
        super(sprite, death == null ? FALL_TIME : FADE_TIME);
        this.sprite = sprite;
        this.death = death;
        owner = sprite.parent;
        priorListener = sprite.listener;
        startAm = sprite.am;
        startAa = sprite.aa;
        startScaleX = sprite.scale.x;
        startScaleY = sprite.scale.y;
        startOriginX = sprite.origin.x;
        startOriginY = sprite.origin.y;
        startY = sprite.y;
        startAngle = sprite.angle;
        startSpin = sprite.angularSpeed;
        sprite.listener = this;
        if (death == null) {
            // MobSprite.fall is art only: spin about the feet, shrink, drift down and fade.
            // Choose the direction without consuming the native gameplay RNG.
            sprite.origin.set(sprite.width / 2, sprite.height - DungeonTilemap.SIZE / 2f);
            sprite.angularSpeed = (cell & 1) == 0 ? -720 : 720;
            sprite.alpha(1);
        }
        owner.add(this);
    }

    @Override public void onComplete(MovieClip.Animation animation) {
        if (alive && animation == death && death != null && !fading) {
            fadeFrom = sprite.alpha();
            fading = true;
        }
    }

    @Override public void update() {
        if (!alive) return;
        if (sprite.parent != owner || parent != owner || !sprite.alive || !sprite.isVisible()) {
            ((RoomEffects.SpritePresentation) sprite).spdBridge$roomClearDeath();
        } else if (death == null || fading) {
            super.update();
        }
    }

    @Override protected void updateValues(float progress) {
        if (death == null) {
            sprite.scale.set(startScaleX * (1 - progress), startScaleY * (1 - progress));
            sprite.y = startY + 12 * progress;
            sprite.alpha(1 - progress);
        } else {
            sprite.alpha(fadeFrom * (1 - progress));
        }
    }

    @Override protected void onComplete() {
        sprite.killAndErase(); // CharSprite.kill clears this listener and erases this exact tween.
    }

    public boolean playsDeathAnimation() { return death != null; }

    public void cancel() {
        killAndErase();
        if (sprite.listener == this) sprite.listener = priorListener;
        if (sprite.alive) {
            sprite.am = startAm;
            sprite.aa = startAa;
            if (death == null) {
                sprite.scale.set(startScaleX, startScaleY);
                sprite.origin.set(startOriginX, startOriginY);
                sprite.y = startY;
                sprite.angle = startAngle;
                sprite.angularSpeed = startSpin;
            }
        }
    }
}
