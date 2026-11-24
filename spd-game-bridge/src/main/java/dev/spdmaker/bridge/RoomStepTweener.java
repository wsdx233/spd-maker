package dev.spdmaker.bridge;

import com.watabou.noosa.Game;
import com.watabou.noosa.Visual;
import com.watabou.noosa.tweeners.PosTweener;
import com.watabou.utils.PointF;

/** Only a replayed walk: the time spent waiting for its packet didn't elapse inside the new step. */
public final class RoomStepTweener extends PosTweener {
    public RoomStepTweener(Visual sprite, PointF to, float interval) {
        super(sprite, to, interval);
    }

    @Override public void update() {
        if (elapsed == 0 && interval > 0 && Game.elapsed > interval / 3f) {
            elapsed = interval / 3f;
            updateValues(elapsed / interval);
        } else {
            super.update();
        }
    }
}
