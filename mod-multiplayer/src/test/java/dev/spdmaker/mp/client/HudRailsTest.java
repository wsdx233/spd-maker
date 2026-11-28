package dev.spdmaker.mp.client;

import com.watabou.utils.RectF;
import java.util.List;
import org.junit.Test;

/** Logical UI pixels, independent of desktop window size and mobile device pixel density. */
public final class HudRailsTest {

    @Test public void desktop() {
        RectF safe = box(0, 0, 320, 180);
        RectF menu = box(289, 0, 320, 21);
        RectF status = box(0, 141, 320, 180);
        RectF toolbar = box(0, 111, 320, 141);
        RectF attack = box(296, 87, 320, 111);
        RectF action = box(296, 63, 320, 87);
        RectF log = box(0, 90, 160, 109);
        List<RectF> nativeHud = List.of(menu, status, toolbar, attack, action, log);
        RectF room = lane(safe, nativeHud, 296, 24, 24);
        point(room, 296, 23);
        equals(61, room.bottom);
        RectF wait = lane(box(0, room.top + 24, 320, 180), nativeHud, 296, 24, 24);
        equals(0, wait.height()); // Not enough clearance: Wait Me remains available in the menu.
        RectF roster = lane(safe, nativeHud, 2, HudRails.ROSTER_WIDTH, 14);
        point(roster, 2, 2);
        equals(2, HudRails.rows(roster.height(), 3)); // The log leaves 86 px; two 32px rows need 80, three need 112.
        equals(2, HudRails.rows(lane(safe, List.of(menu, status, toolbar, attack, action), 2, HudRails.ROSTER_WIDTH, 14).height(), 3));
    }

    @Test public void portrait() {
        RectF safe = box(6, 10, 173, 286);
        RectF status = box(6, 10, 173, 48);
        RectF menu = box(142, 10, 173, 31);
        RectF bossBuffs = box(64, 40, 116, 62);
        RectF toolbar = box(6, 254, 173, 286);
        RectF log = box(6, 205, 149, 252);
        List<RectF> nativeHud = List.of(status, menu, bossBuffs, toolbar, log);
        RectF roster = lane(safe, nativeHud, 8, HudRails.rosterWidth(safe.width()), 14);
        point(roster, 8, 64);
        equals(3, HudRails.rows(roster.height(), 3));
        RectF room = lane(safe, nativeHud, 149, 24, 24);
        point(room, 149, 50);
        RectF wait = lane(box(6, room.top + 24, 173, 286), nativeHud, 149, 24, 24);
        point(wait, 149, 76);
        equals(0, HudRails.rows(roster.height(), 0));
    }

    @Test public void compactLandscape() {
        RectF safe = box(12, 3, 228, 126);
        RectF status = box(12, 3, 228, 41);
        RectF menu = box(197, 3, 228, 24);
        RectF toolbar = box(12, 100, 228, 126);
        RectF flippedTags = box(0, 52, 36, 100);
        RectF wrappedLog = box(36, 64, 204, 98);
        List<RectF> nativeHud = List.of(wrappedLog, flippedTags, menu, status, toolbar);
        RectF roster = lane(safe, nativeHud, 14, 94, 14);
        equals(0, roster.height());
        RectF room = lane(safe, nativeHud, 204, 24, 24);
        equals(0, room.height());
        // When the log and native tags disappear the available rails recover.
        room = lane(safe, List.of(menu, status, toolbar), 204, 24, 24);
        point(room, 204, 43);
        equals(98, room.bottom);
    }

    @Test public void constrainedLane() {
        RectF safe = box(0, 0, 180, 120);
        RectF roster = lane(safe, List.of(box(0, 0, 180, 38), box(0, 90, 180, 120)), 2, 94, 14);
        point(roster, 2, 40);
        equals(88, roster.bottom);
        equals(1, HudRails.rows(roster.height(), 3));
    }

    private static RectF lane(RectF safe, List<RectF> occupied, int x, int w, int minimum) {
        RectF result = new RectF();
        HudRails.lane(safe, occupied, occupied.size(), x, w, minimum, result);
        if (!result.isEmpty()) for (RectF box : occupied) {
            if (!result.intersect(box).isEmpty()) throw new AssertionError("Rail intersects native HUD");
        }
        return result;
    }

    private static RectF box(float l, float t, float r, float b) { return new RectF(l, t, r, b); }
    private static void point(RectF rect, int x, int y) { equals(x, rect.left); equals(y, rect.top); }
    private static void equals(float expected, float actual) {
        if (expected != actual) throw new AssertionError("Expected " + expected + ", got " + actual);
    }
}
