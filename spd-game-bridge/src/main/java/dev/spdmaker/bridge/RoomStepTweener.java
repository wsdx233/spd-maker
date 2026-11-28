package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.watabou.noosa.Game;
import com.watabou.noosa.Visual;
import com.watabou.noosa.tweeners.PosTweener;
import com.watabou.utils.PointF;

/** Room walk clock; never change the engine's delta for other visuals, input or timers. */
public final class RoomStepTweener extends PosTweener {
    private static final float MAX_VISUAL_DELTA = 1f / 30f;
    private static float cameraDelta = -1f;
    private static boolean blendGuestLanding;
    private boolean blendedLanding;
    private float completedOverrun;

    public static void beginFrame() {
        cameraDelta = -1f;
        blendGuestLanding = false;
    }

    public static void blendGuestLanding() { blendGuestLanding = true; }

    public static float cameraFollowAlpha(float intensity) {
        float delta = cameraDelta >= 0f ? cameraDelta : Math.min(MAX_VISUAL_DELTA, Game.elapsed);
        return (float) -Math.expm1(-intensity * Math.max(0f, delta));
    }

    public RoomStepTweener(Visual sprite, PointF to, float interval) {
        super(sprite, to, interval);
    }

    public float remaining() {
        return elapsed < 0f ? 0f : Math.max(0f, interval - elapsed);
    }

    public float overrun() {
        return completedOverrun;
    }

    public void seedElapsed(float carry) {
        if (elapsed == 0f && carry > 0f && interval > 0f) {
            elapsed = Math.min(carry, interval * 0.25f);
            updateValues(elapsed / interval);
        }
    }

    @Override protected void updateValues(float progress) {
        visual.x = start.x + (end.x - start.x) * progress;
        visual.y = start.y + (end.y - start.y) * progress;
    }

    @Override public void update() {
        if (elapsed < 0f) {
            super.update(); // Preserve the native stop(false) notification.
            return;
        }
        float remaining = interval - elapsed;
        float limit = elapsed == 0f ? Math.min(MAX_VISUAL_DELTA, interval / 3f) : MAX_VISUAL_DELTA;
        float delta = Math.max(0f, Math.min(Game.elapsed, limit));
        boolean localHero = Dungeon.hero != null && target == Dungeon.hero.sprite;
        if (localHero && blendGuestLanding && !blendedLanding && remaining > 0f && remaining <= delta + 0.00001f) {
            // One paint of runway for a late continuation. Stay within the confirmed tile;
            // even if the continuation never arrives, this stride lands on its next paint.
            blendedLanding = true;
            delta = remaining * .5f;
        }
        if (localHero) cameraDelta = Math.max(0f, Math.min(remaining, delta));
        if (remaining <= delta + 0.00001f) {
            completedOverrun = Math.max(0f, delta - remaining);
            elapsed = interval;
            updateValues(1f);
            onComplete();
            kill();
        } else {
            elapsed += delta;
            updateValues(elapsed / interval);
        }
    }
}
