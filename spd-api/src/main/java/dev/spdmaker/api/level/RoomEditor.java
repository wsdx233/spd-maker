package dev.spdmaker.api.level;

import dev.spdmaker.api.world.ItemOptions;
import dev.spdmaker.api.world.MobOptions;
import java.util.List;

/**
 * A callback-scoped brush using zero-based local coordinates, including the native wall perimeter.
 * Painting never changes the perimeter, level transitions or native doors. Door approaches
 * remain walkable; if necessary an interior path is cleared to connect the entrances.
 * Feature placement accepts qualified IDs or IDs local to the room's owning mod.
 */
public interface RoomEditor {
    final class Point {
        public final int x, y;
        public Point(int x, int y) { this.x = x; this.y = y; }
        public int x() { return x; }
        public int y() { return y; }
    }

    int w();
    int h();
    Point center();
    /** Immutable snapshot of native door positions on the perimeter, in local coordinates. */
    List<Point> doors();

    /** Paints the interior; accepts vanilla terrain IDs. Use {@link #trap} for trap tiles. */
    void fill(String terrainId);
    /** Clips to the interior; width and height are tile counts. */
    void rect(int x, int y, int width, int height, String terrainId);
    /** A write outside the editable area is ignored. */
    void set(int x, int y, String terrainId);

    /** Feature methods return false for unavailable IDs or blocked cells, including door approaches. */
    boolean drop(int x, int y, String itemId, ItemOptions options);
    default boolean drop(int x, int y, String itemId) { return drop(x, y, itemId, ItemOptions.DEFAULT); }
    boolean spawn(int x, int y, String mobId, MobOptions options);
    default boolean spawn(int x, int y, String mobId) { return spawn(x, y, mobId, MobOptions.DEFAULT); }
    boolean trap(int x, int y, String trapId, boolean visible);
    boolean plant(int x, int y, String plantId);
}
