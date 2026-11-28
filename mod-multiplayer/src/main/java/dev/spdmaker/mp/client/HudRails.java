package dev.spdmaker.mp.client;

import com.watabou.utils.RectF;
import java.util.List;

/** Places top-anchored rail contents in the first uninterrupted lane below the native header. */
final class HudRails {
    static final int GAP = 2, HEADER = 14, ROW = 32, ROSTER_WIDTH = 108;

    private HudRails() { }

    static void lane(RectF safe, List<RectF> occupied, int used, float left, float width, float minimum, RectF result) {
        float top = (float) Math.ceil(safe.top + GAP);
        float bottom = (float) Math.floor(safe.bottom - GAP);
        boolean shifted;
        do {
            shifted = false;
            for (int i = 0; i < used; i++) {
                RectF box = occupied.get(i);
                if (left + width + GAP <= box.left || left - GAP >= box.right) continue;
                if (box.top - GAP < top + minimum && box.bottom + GAP > top) {
                    top = (float) Math.ceil(box.bottom + GAP);
                    shifted = true;
                }
            }
        } while (shifted && top + minimum <= bottom);
        for (int i = 0; i < used; i++) {
            RectF box = occupied.get(i);
            if (left + width + GAP > box.left && left - GAP < box.right && box.top >= top + minimum) {
                bottom = Math.min(bottom, (float) Math.floor(box.top - GAP));
            }
        }
        result.set(left, top, left + width, Math.max(top, bottom));
        if (result.height() < minimum) result.bottom = result.top;
    }

    static int rosterWidth(float usableWidth) {
        return (int) Math.min(ROSTER_WIDTH, usableWidth * .57f);
    }

    static int rows(float available, int teammates) {
        return Math.min(teammates, Math.max(0, (int) ((available - HEADER - GAP) / ROW)));
    }
}
