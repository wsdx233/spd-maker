package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.mechanics.ShadowCaster;
import java.util.Arrays;

/** Reuse only the raw raycast, never the actor's postprocessed FOV or exploration state. */
final class RoomShadow {
    // Full-grid equality and copying can cost more than casting on larger floors.
    private static final int MAX_CACHED_CELLS = 64 * 64;
    private final Cast[] casts = new Cast[32];
    private boolean[] geometry;
    private int width;
    private long generation;

    boolean cast(int x, int y, int width, boolean[] visible, boolean[] blocking, int distance) {
        int radius = Math.min(distance, ShadowCaster.MAX_DISTANCE);
        int[][] table = ShadowCaster.rounding;
        int[] rounding = table != null && radius > 0 && radius < table.length ? table[radius] : null;
        if (blocking.length > MAX_CACHED_CELLS || rounding == null || rounding.length <= radius || visible == blocking
                || visible.length != blocking.length || width <= 0 || x < 0 || x >= width
                || y < 0 || y >= visible.length / width) {
            ShadowCaster.castShadow(x, y, width, visible, blocking, distance);
            return false;
        }
        // Compare contents: doors, grass and callbacks can mutate the same array in place.
        if (this.width != width || !Arrays.equals(geometry, blocking)) {
            if (geometry == null || geometry.length != blocking.length) geometry = new boolean[blocking.length];
            System.arraycopy(blocking, 0, geometry, 0, blocking.length);
            this.width = width;
            generation++;
        }
        int origin = y * width + x;
        int hash = origin * 31 + radius;
        int slot = (hash ^ (hash >>> 5)) & (casts.length - 1);
        Cast cast = casts[slot];
        if (cast != null && cast.generation == generation && cast.origin == origin
                && cast.radius == radius && Arrays.equals(cast.rounding, rounding)) {
            System.arraycopy(cast.visible, 0, visible, 0, visible.length);
            return true;
        }

        ShadowCaster.castShadow(x, y, width, visible, blocking, distance);
        if (!visible[origin]) return false; // Vanilla cleared the result after a cast error.
        if (cast == null) casts[slot] = cast = new Cast();
        if (cast.visible == null || cast.visible.length != visible.length) cast.visible = new boolean[visible.length];
        if (cast.rounding == null || cast.rounding.length != rounding.length) cast.rounding = new int[rounding.length];
        System.arraycopy(visible, 0, cast.visible, 0, visible.length);
        System.arraycopy(rounding, 0, cast.rounding, 0, rounding.length);
        cast.origin = origin;
        cast.radius = radius;
        cast.generation = generation;
        return false;
    }

    private static final class Cast {
        long generation;
        int origin, radius;
        boolean[] visible;
        int[] rounding;
    }
}
