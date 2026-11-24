package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Challenges;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.Room;
import com.watabou.noosa.Game;
import com.watabou.utils.Random;
import com.watabou.utils.Reflection;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.level.RoomContext;
import dev.spdmaker.api.level.RoomEditor;
import dev.spdmaker.api.world.GameRandom;
import dev.spdmaker.api.world.ItemOptions;
import dev.spdmaker.api.world.MobOptions;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Room-local editing after native doors and region decoration, before the floor builds its flags. */
final class RoomPainting implements RoomEditor, RoomContext, GameRandom {
    private final Level level;
    private final String modId;
    private final int width, height, stride, origin, depth, branch;
    private final List<Point> doors;
    private final int[] approaches;
    private final boolean[] doorAccess;
    private final Thread owner = Thread.currentThread();
    private boolean open = true;

    static void paint(Level level, Room nativeRoom, RoomGeneration.Candidate content) {
        RoomPainting brush = new RoomPainting(level, nativeRoom, content.id);
        Random.pushGenerator(Random.Long());
        try {
            content.spec.onPaint.paint(brush, brush);
        } catch (RuntimeException ex) {
            Game.reportException(new IllegalStateException("Cannot paint room " + content.id, ex));
        } finally {
            brush.open = false;
            Random.popGenerator();
        }
        brush.ensureDoorAccess();
    }

    RoomPainting(Level level, Room room, String id) {
        this.level = level;
        modId = id.substring(0, id.indexOf(':'));
        width = room.width();
        height = room.height();
        stride = level.width();
        origin = room.left + room.top * stride;
        depth = Dungeon.depth;
        branch = Dungeon.branch;
        doorAccess = new boolean[width * height];
        List<Point> points = new ArrayList<>();
        int[] incoming = new int[room.connected.size()];
        int count = 0;
        for (Room.Door door : room.connected.values()) {
            if (door == null) continue;
            Point local = new Point(door.x - room.left, door.y - room.top);
            com.watabou.utils.Point inward = room.pointInside(door, 1);
            int x = inward.x - room.left, y = inward.y - room.top;
            if (!inside(x, y)) continue;
            int index = localIndex(x, y);
            if (!doorAccess[index]) incoming[count++] = index;
            doorAccess[index] = true;
            points.add(local);
        }
        doors = List.copyOf(points);
        approaches = java.util.Arrays.copyOf(incoming, count);
    }

    private void check() {
        if (!open || Thread.currentThread() != owner) throw new IllegalStateException("The room paint callback has ended");
    }

    @Override public int w() { check(); return width; }
    @Override public int h() { check(); return height; }
    @Override public Point center() { check(); return new Point((width - 1) / 2, (height - 1) / 2); }
    @Override public List<Point> doors() { check(); return doors; }
    @Override public String modId() { check(); return modId; }
    @Override public int depth() { check(); return depth; }
    @Override public int branch() { check(); return branch; }
    @Override public GameRandom rng() { check(); return this; }

    @Override public int nextInt(int min, int max) {
        check();
        if (min > max) throw new IllegalArgumentException("Inverted random range");
        long range = (long) max - min + 1;
        if (range <= Integer.MAX_VALUE) return Random.IntRange(min, max);
        long limit = (1L << 32) - (1L << 32) % range;
        long sample;
        do { sample = (long) Random.Int(1 << 16) << 16 | Random.Int(1 << 16); } while (sample >= limit);
        return (int) (min + sample % range);
    }

    @Override public int normalInt(int min, int max) {
        check();
        if (min > max) throw new IllegalArgumentException("Inverted random range");
        if ((long) max - min + 1 <= Integer.MAX_VALUE) return Random.NormalIntRange(min, max);
        return (int) (((long) nextInt(min, max) + nextInt(min, max)) / 2);
    }

    @Override public float nextFloat() { check(); return Random.Float(); }
    @Override public boolean chance(float probability) {
        if (!(probability >= 0 && probability <= 1)) throw new IllegalArgumentException("Probability outside [0, 1]");
        return nextFloat() < probability;
    }

    @Override public void fill(String terrainId) { rect(1, 1, width - 2, height - 2, terrainId); }

    @Override public void rect(int x, int y, int w, int h, String terrainId) {
        check();
        if (w < 0 || h < 0) throw new IllegalArgumentException("Negative rectangle size");
        int terrain = roomTerrain(terrainId);
        int right = (int) Math.min(width - 1L, (long) x + w);
        int bottom = (int) Math.min(height - 1L, (long) y + h);
        for (int row = Math.max(1, y); row < bottom; row++) {
            for (int col = Math.max(1, x); col < right; col++) paintCell(col, row, terrain);
        }
    }

    @Override public void set(int x, int y, String terrainId) {
        check();
        if (inside(x, y)) paintCell(x, y, roomTerrain(terrainId));
    }

    private static int roomTerrain(String id) {
        int terrain = FloorEditor.terrainValue(id);
        switch (terrain) {
            case Terrain.ENTRANCE: case Terrain.ENTRANCE_SP: case Terrain.EXIT:
            case Terrain.LOCKED_EXIT: case Terrain.UNLOCKED_EXIT:
                throw new IllegalArgumentException("Transitions are owned by the floor generator");
            case Terrain.TRAP: case Terrain.SECRET_TRAP: case Terrain.INACTIVE_TRAP:
                throw new IllegalArgumentException("Use trap() to paint a trap");
            default: return terrain;
        }
    }

    private void paintCell(int x, int y, int terrain) {
        int cell = cell(x, y);
        if (doorAccess[localIndex(x, y)] && !walkable(terrain)) return;
        if (level.traps.get(cell) != null || level.plants.get(cell) != null) return;
        if (!walkable(terrain) && (level.heaps.get(cell) != null || level.findMob(cell) != null)) return;
        level.map[cell] = terrain;
    }

    @Override public boolean drop(int x, int y, String itemId, ItemOptions options) {
        check();
        Objects.requireNonNull(options, "options");
        if (!featureCell(x, y)) return false;
        int cell = cell(x, y);
        Heap heap = level.heaps.get(cell);
        if (heap != null && heap.type != Heap.Type.HEAP) return false;
        Item item = ContentBundles.newItem(resolve(itemId));
        if (item == null || Challenges.isItemBlocked(item)) return false;
        StartingInventory.configure(item, options);
        if (heap == null) {
            heap = new Heap();
            heap.pos = cell;
            level.heaps.put(cell, heap);
        }
        heap.drop(item);
        return true;
    }

    @Override public boolean spawn(int x, int y, String mobId, MobOptions options) {
        check();
        Objects.requireNonNull(options, "options");
        if (!featureCell(x, y)) return false;
        int cell = cell(x, y);
        if (level.findMob(cell) != null || level.traps.get(cell) != null || level.plants.get(cell) != null) return false;
        String id = resolve(mobId);
        Class<? extends Mob> type = VanillaIds.type(id, Mob.class);
        var spec = ModRuntime.mob(id);
        Mob mob = type != null ? Reflection.newInstance(type) : spec == null ? null : new RegisteredMob(spec);
        if (mob == null || (Char.hasProp(mob, Char.Property.LARGE) && !openCorner(x, y))) return false;
        if (options.hp != null) mob.HP = mob.HT = options.hp;
        if (options.alignment != null) mob.alignment = Char.Alignment.valueOf(options.alignment.name());
        mob.pos = cell;
        return level.mobs.add(mob);
    }

    @Override public boolean trap(int x, int y, String trapId, boolean visible) {
        check();
        if (!featureCell(x, y)) return false;
        int cell = cell(x, y);
        return level.traps.get(cell) == null && level.plants.get(cell) == null && level.findMob(cell) == null
                && LevelFeatures.placeTrap(level, resolve(trapId), cell, visible) != null;
    }

    @Override public boolean plant(int x, int y, String plantId) {
        check();
        if (!featureCell(x, y)) return false;
        int cell = cell(x, y);
        return level.plants.get(cell) == null && level.traps.get(cell) == null && level.findMob(cell) == null
                && LevelFeatures.placePlant(level, resolve(plantId), cell) != null;
    }

    private boolean openCorner(int x, int y) {
        for (int dy = -1; dy <= 1; dy += 2) {
            for (int dx = -1; dx <= 1; dx += 2) {
                if (inside(x + dx, y + dy)
                        && ((Terrain.flags[level.map[cell(x + dx, y)]]
                           | Terrain.flags[level.map[cell(x, y + dy)]]
                           | Terrain.flags[level.map[cell(x + dx, y + dy)]]) & Terrain.SOLID) == 0) return true;
            }
        }
        return false;
    }

    private String resolve(String id) { return Names.isQualifiedId(id) ? id : id(id); }
    private int cell(int x, int y) { return origin + x + y * stride; }
    private int mapCell(int index) { return cell(index % width, index / width); }
    private int localIndex(int x, int y) { return x + y * width; }
    private boolean inside(int x, int y) { return x > 0 && y > 0 && x < width - 1 && y < height - 1; }
    private boolean featureCell(int x, int y) {
        return inside(x, y) && !doorAccess[localIndex(x, y)] && walkable(level.map[cell(x, y)]);
    }
    private static boolean walkable(int terrain) {
        return (Terrain.flags[terrain] & (Terrain.SOLID | Terrain.PIT | Terrain.PASSABLE)) == Terrain.PASSABLE;
    }

    private boolean routeTile(int cell) { return walkable(level.map[cell]) && level.traps.get(cell) == null; }

    private void clearRouteTile(int cell) {
        if (!routeTile(cell)) {
            level.traps.remove(cell);
            level.map[cell] = Terrain.EMPTY;
        }
    }

    private void ensureDoorAccess() {
        for (int approach : approaches) clearRouteTile(mapCell(approach));
        if (approaches.length < 2) return;
        int start = approaches[0];
        boolean[] reached = new boolean[width * height];
        int[] queue = new int[width * height];
        for (int i = 1; i < approaches.length; i++) {
            int target = approaches[i];
            if (reached[target]) continue;
            flood(start, reached, queue);
            if (reached[target]) continue;
            int x = target % width, y = target / width;
            int startX = start % width, startY = start / width;
            // Keep a scripted route if it already works. Otherwise open an interior corridor to it.
            while (x != startX && !reached[localIndex(x, y)]) {
                clearRouteTile(cell(x, y));
                x += Integer.compare(startX, x);
            }
            while (y != startY && !reached[localIndex(x, y)]) {
                clearRouteTile(cell(x, y));
                y += Integer.compare(startY, y);
            }
        }
    }

    private void flood(int start, boolean[] reached, int[] queue) {
        // The reachable region can only grow while restoring routes.
        int tail = 1;
        queue[0] = start;
        java.util.Arrays.fill(reached, false);
        reached[start] = true;
        for (int head = 0; head < tail; head++) {
            int index = queue[head];
            int x = index % width, y = index / width;
            if (x > 1) tail = enqueue(index - 1, reached, queue, tail);
            if (x < width - 2) tail = enqueue(index + 1, reached, queue, tail);
            if (y > 1) tail = enqueue(index - width, reached, queue, tail);
            if (y < height - 2) tail = enqueue(index + width, reached, queue, tail);
        }
    }

    private int enqueue(int index, boolean[] reached, int[] queue, int tail) {
        if (!reached[index] && routeTile(mapCell(index))) {
            reached[index] = true;
            queue[tail++] = index;
        }
        return tail;
    }
}
