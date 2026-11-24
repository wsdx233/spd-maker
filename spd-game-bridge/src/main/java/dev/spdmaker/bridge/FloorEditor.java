package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.GoldenKey;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition.Type;
import com.watabou.utils.Random;
import dev.spdmaker.api.level.FloorSpec;
import dev.spdmaker.api.world.ActorHandle;
import dev.spdmaker.api.world.ItemHandle;
import dev.spdmaker.api.world.ItemOptions;
import dev.spdmaker.api.world.LevelEditor;
import dev.spdmaker.api.world.MobOptions;
import dev.spdmaker.api.world.World;

import java.util.Locale;

/** Native editor, scoped to one floor generation callback. */
final class FloorEditor implements LevelEditor, AutoCloseable {
    private final RegisteredLevel level;
    private final World world;
    private final String modId;
    private final boolean building;
    private final Thread thread = Thread.currentThread();
    private boolean open = true;

    FloorEditor(RegisteredLevel level, World world, String modId, boolean building) {
        this.level = level;
        this.world = world;
        this.modId = modId;
        this.building = building;
    }

    @Override public void close() { open = false; }
    private void check() {
        if (!open || Thread.currentThread() != thread) throw new IllegalStateException("Floor editor is no longer active");
    }
    private void map() { check(); level.ensureGeometry(); }
    @Override public int width() { map(); return level.width(); }
    @Override public int height() { map(); return level.height(); }
    @Override public int length() { map(); return level.length(); }

    @Override public int cell(int x, int y) {
        map();
        if (x < 0 || y < 0 || x >= level.width() || y >= level.height()) throw new IndexOutOfBoundsException("Cell " + x + "," + y);
        return x + level.width() * y;
    }
    private void validate(int cell) {
        if (cell < 0 || cell >= length()) throw new IndexOutOfBoundsException("Cell " + cell);
    }
    private void interior(int cell) {
        validate(cell);
        if (!level.insideMap(cell)) throw new IllegalArgumentException("Cannot place a feature on the perimeter");
    }

    @Override public void resize(int w, int h) {
        check();
        if (!building) throw new IllegalStateException("Resize is only available in onBuildMap");
        if (w < 5 || h < 5 || w > 128 || h > 128) throw new IllegalArgumentException("Map dimensions must be 5..128");
        level.resizeGeometry(w, h);
    }

    static int terrainValue(String id) {
        if (id == null) throw new IllegalArgumentException("Missing terrain ID");
        Integer value = VanillaIds.terrain(id);
        if (value == null) {
            String key = id.startsWith("vanilla:") ? id.substring(8) : id;
            value = VanillaIds.terrain("vanilla:" + (key.startsWith("terrain_") ? key : "terrain_" + key));
        }
        if (value == null) throw new IllegalArgumentException("Unknown terrain " + id);
        return value;
    }

    private static int paintValue(String id) {
        int terrain = terrainValue(id);
        if (terrain == Terrain.TRAP || terrain == Terrain.SECRET_TRAP || terrain == Terrain.INACTIVE_TRAP)
            throw new IllegalArgumentException("Use placeTrap to create traps");
        return terrain;
    }

    @Override public void fill(String id) {
        map();
        int terrain = paintValue(id);
        for (int i = 0; i < level.length(); ++i) paint(i, terrain);
    }
    @Override public void rect(int x, int y, int w, int h, String id) {
        box(x, y, w, h, paintValue(id), false);
    }
    @Override public void border(int x, int y, int w, int h, String id) {
        box(x, y, w, h, paintValue(id), true);
    }
    private void box(int x, int y, int w, int h, int terrain, boolean border) {
        if (w <= 0 || h <= 0) throw new IllegalArgumentException("Rectangle dimensions must be positive");
        cell(x, y);
        if (w > width() - x || h > height() - y) throw new IndexOutOfBoundsException("Rectangle exceeds the map");
        for (int row = y; row < y + h; row++) {
            for (int col = x; col < x + w; col++) {
                if (!border || row == y || row == y + h - 1 || col == x || col == x + w - 1)
                    paint(col + row * level.width(), terrain);
            }
        }
    }
    @Override public void circle(int x, int y, int radius, String id) {
        cell(x, y);
        if (radius < 0 || radius > Math.max(level.width(), level.height())) throw new IllegalArgumentException("Invalid radius");
        int terrain = paintValue(id);
        for (int row = Math.max(0, y - radius); row <= Math.min(y + radius, height() - 1); row++) {
            for (int col = Math.max(0, x - radius); col <= Math.min(x + radius, width() - 1); col++) {
                int dx = col - x, dy = row - y;
                if (dx * dx + dy * dy <= radius * radius) paint(col + row * level.width(), terrain);
            }
        }
    }
    @Override public void line(int x1, int y1, int x2, int y2, String id) {
        cell(x1, y1);
        cell(x2, y2);
        int terrain = paintValue(id), dx = Math.abs(x2 - x1), dy = -Math.abs(y2 - y1);
        int sx = Integer.compare(x2, x1), sy = Integer.compare(y2, y1), error = dx + dy;
        while (true) {
            paint(x1 + y1 * level.width(), terrain);
            if (x1 == x2 && y1 == y2) return;
            int twice = 2 * error;
            if (twice >= dy) { error += dy; x1 += sx; }
            if (twice <= dx) { error += dx; y1 += sy; }
        }
    }
    @Override public void setTerrain(int cell, String terrainId) {
        validate(cell);
        paint(cell, paintValue(terrainId));
    }
    private void paint(int cell, int value) {
        level.map[cell] = value;
        level.traps.remove(cell);
        level.flagsDirty();
    }
    @Override public String terrain(int cell) { validate(cell); return VanillaIds.terrainId(level.map[cell]); }
    @Override public int randomPassableCell() { map(); return select(level, false); }
    @Override public int randomEmptyCell() { map(); return select(level, true); }

    static LevelTransition transition(Level level, int cell) {
        int x = cell % level.width(), y = cell / level.width();
        for (LevelTransition t : level.transitions) if (x >= t.left && x <= t.right && y >= t.top && y <= t.bottom) return t;
        return null;
    }
    static boolean vacant(Level level, int cell) {
        return transition(level, cell) == null && level.findMob(cell) == null && level.heaps.get(cell) == null
                && level.traps.get(cell) == null && level.plants.get(cell) == null;
    }
    static boolean passable(Level level, int cell) {
        return level.insideMap(cell) && (Terrain.flags[level.map[cell]] & (Terrain.PASSABLE | Terrain.SOLID | Terrain.PIT)) == Terrain.PASSABLE;
    }
    static int select(Level level, boolean empty) {
        int selected = -1, count = 0;
        for (int cell = 0; cell < level.length(); ++cell) {
            if (passable(level, cell) && (!empty || vacant(level, cell)) && Random.Int(++count) == 0) selected = cell;
        }
        return selected;
    }

    @Override public void setEntrance(int cell) {
        interior(cell);
        Type type = Dungeon.branch == 0 && Dungeon.depth == 1 ? Type.SURFACE : Type.REGULAR_ENTRANCE;
        setStair(cell, type);
    }
    @Override public void setExit(int cell) { interior(cell); setStair(cell, Type.REGULAR_EXIT); }
    private void setStair(int cell, Type type) {
        var it = level.transitions.iterator();
        while (it.hasNext()) {
            LevelTransition old = it.next();
            if (old.type == type || type == Type.REGULAR_ENTRANCE && old.type == Type.SURFACE) {
                it.remove();
                if (old.cell() != cell) paint(old.cell(), Terrain.EMPTY);
            }
        }
        if (transition(level, cell) != null) throw new IllegalArgumentException("Cell already has a transition");
        level.transitions.add(new LevelTransition(level, cell, type));
        paint(cell, type == Type.REGULAR_EXIT ? Terrain.EXIT : Terrain.ENTRANCE);
    }
    @Override public void addTransition(int cell, int targetDepth, int targetBranch, String name) {
        interior(cell);
        Type type = Type.valueOf(name.toUpperCase(Locale.ROOT));
        if (targetDepth < (type == Type.SURFACE ? 0 : 1) || targetDepth > FloorSpec.MAX_DEPTH
                || targetBranch < 0 || targetBranch > FloorSpec.MAX_BRANCH || transition(level, cell) != null)
            throw new IllegalArgumentException("Invalid destination or occupied transition cell");
        Type arrival;
        switch (type) {
            case REGULAR_ENTRANCE: arrival = Type.REGULAR_EXIT; break;
            case REGULAR_EXIT: arrival = Type.REGULAR_ENTRANCE; break;
            case BRANCH_ENTRANCE: arrival = Type.BRANCH_EXIT; break;
            case BRANCH_EXIT: arrival = Type.BRANCH_ENTRANCE; break;
            default: arrival = null;
        }
        level.syncFlags();
        FloorRoutes.addLink(level, cell, type, targetDepth, targetBranch, arrival);
    }

    @Override public ActorHandle spawnMob(String id, int cell, MobOptions options) {
        interior(cell);
        level.syncFlags();
        return world.spawnMob(id, cell, options);
    }
    @Override public ItemHandle dropItem(String id, int cell, ItemOptions options) {
        interior(cell);
        level.syncFlags();
        return world.dropItem(id, cell, options);
    }
    @Override public ItemHandle placeChest(int cell, String id, boolean locked) {
        interior(cell);
        if (!passable(level, cell) || !vacant(level, cell)) return null;
        ItemHandle result = dropItem(id, cell, ItemOptions.DEFAULT);
        if (result != null) {
            level.heaps.get(cell).type = locked ? Heap.Type.LOCKED_CHEST : Heap.Type.CHEST;
            if (locked) {
                int keyCell = randomEmptyCell();
                if (keyCell < 0) keyCell = level.entrance();
                level.drop(new GoldenKey(Dungeon.depth), keyCell);
            }
        }
        return result;
    }
    @Override public boolean placeTrap(String id, int cell, boolean visible) {
        interior(cell);
        if (transition(level, cell) != null) return false;
        id = qualify(id);
        level.syncFlags();
        if (id.startsWith("vanilla:")) return world.placeTrap(id, cell, visible);
        if (LevelFeatures.placeTrap(level, id, cell, visible) == null) return false;
        level.flagsDirty();
        return true;
    }
    @Override public boolean placePlant(String id, int cell) {
        interior(cell);
        if (transition(level, cell) != null) return false;
        id = qualify(id);
        level.syncFlags();
        if (id.startsWith("vanilla:")) return world.placePlant(id, cell);
        if (LevelFeatures.placePlant(level, id, cell) == null) return false;
        level.flagsDirty();
        return true;
    }
    @Override public boolean seedBlob(String id, int cell, int amount) {
        interior(cell);
        id = qualify(id);
        level.syncFlags();
        return id.startsWith("vanilla:") ? world.seedBlob(id, cell, amount) : LevelFeatures.seedBlob(level, id, cell, amount) != null;
    }
    @Override public ActorHandle placeNpc(String id, int cell) {
        ActorHandle actor = spawnMob(id, cell, new MobOptions(null, ActorHandle.Alignment.NEUTRAL));
        if (actor != null) {
            var mob = level.findMob(cell);
            mob.state = mob.PASSIVE;
        }
        return actor;
    }
    private String qualify(String id) { return id.indexOf(':') < 0 ? modId + ":" + id : id; }
}
