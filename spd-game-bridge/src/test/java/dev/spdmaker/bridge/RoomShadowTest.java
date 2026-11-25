package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.mechanics.ShadowCaster;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RoomShadowTest {
    private static final int WIDTH = 23, X = 9, Y = 11, RADIUS = 8;
    private static final int ORIGIN = Y * WIDTH + X;

    @Test public void restoresRawSightAfterTheCallerAddsMagicVision() {
        boolean[] blocking = corridor();
        boolean[] result = new boolean[blocking.length];
        RoomShadow sight = new RoomShadow();
        assertFalse(sight.cast(X, Y, WIDTH, result, blocking, RADIUS));
        assertTrue(result[ORIGIN + 3]);
        assertFalse(result[ORIGIN + 2 * WIDTH]);
        // Neither later casts nor the caller's postprocessing may corrupt the saved cast.
        Arrays.fill(result, true);
        sight.cast(X + 1, Y, WIDTH, new boolean[blocking.length], blocking, RADIUS);
        assertTrue(sight.cast(X, Y, WIDTH, result, blocking, RADIUS));
        assertArrayEquals(nativeSight(blocking, RADIUS), result);
    }

    @Test public void doesNotReuseSightAcrossBlockerOrRadiusChanges() {
        boolean[] blocking = corridor();
        boolean[] result = new boolean[blocking.length];
        RoomShadow sight = new RoomShadow();
        sight.cast(X, Y, WIDTH, result, blocking, RADIUS);

        blocking[ORIGIN + 1] = true; // Close a door without replacing the level's array.
        assertFalse(sight.cast(X, Y, WIDTH, result, blocking, RADIUS));
        assertFalse(result[ORIGIN + 3]);
        assertArrayEquals(nativeSight(blocking, RADIUS), result);
        blocking[ORIGIN + 1] = false;
        assertArrayEquals(nativeSight(blocking, RADIUS), cast(sight, result, blocking, RADIUS));
        assertTrue(result[ORIGIN + 3]);

        assertArrayEquals(nativeSight(blocking, 2), cast(sight, result, blocking, 2));
        assertFalse(result[ORIGIN + 3]);
        assertArrayEquals(nativeSight(blocking, RADIUS), cast(sight, result, blocking, RADIUS));
    }

    private static boolean[] corridor() {
        boolean[] cells = new boolean[WIDTH * WIDTH];
        Arrays.fill(cells, true);
        Arrays.fill(cells, Y * WIDTH + 1, (Y + 1) * WIDTH - 1, false);
        return cells;
    }

    private static boolean[] nativeSight(boolean[] blocking, int radius) {
        boolean[] result = new boolean[blocking.length];
        ShadowCaster.castShadow(X, Y, WIDTH, result, blocking, radius);
        return result;
    }

    private static boolean[] cast(RoomShadow sight, boolean[] result, boolean[] blocking, int radius) {
        sight.cast(X, Y, WIDTH, result, blocking, radius);
        return result;
    }
}
