package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;

/** A room mirror's render map distinguishes unexplored space from a known wall. */
public final class MirrorTerrain {
    public static final int UNKNOWN = 255;

    public interface Access {
        int[] roomRenderMap();
        void roomRenderMap(int[] map);
    }

    private MirrorTerrain() { }

    public static int[] get(Level level) {
        return level instanceof Access ? ((Access) level).roomRenderMap() : null;
    }

    public static void install(Level level, int[] map) {
        ((Access) level).roomRenderMap(map);
    }

    public static boolean unknown(int cell) {
        int[] map = get(Dungeon.level);
        return map != null && cell >= 0 && cell < map.length && map[cell] == UNKNOWN;
    }
}
