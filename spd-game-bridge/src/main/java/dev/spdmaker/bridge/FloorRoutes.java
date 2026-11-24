package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.levels.LastLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition.Type;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.Room;
import com.shatteredpixel.shatteredpixeldungeon.scenes.InterlevelScene;
import com.watabou.noosa.Game;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.level.FloorSpec;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Routes built from declared coordinates and the dungeon seed, never from generation history. */
public final class FloorRoutes {
    private FloorRoutes() { }

    public static Map.Entry<String, FloorSpec> at(int depth, int branch) {
        Map.Entry<String, FloorSpec> result = null;
        for (Map.Entry<String, FloorSpec> entry : ModRuntime.floors().entrySet()) {
            FloorSpec floor = entry.getValue();
            if (floor.branch != branch || !floor.depths.contains(depth)) continue;
            if (vanilla(depth, branch) && !floor.replace && floor.chance == 1) continue;
            if (result != null && result.getKey().compareTo(entry.getKey()) < 0) continue;
            if (floor.chance == 0 || floor.chance < 1 && roll(entry.getKey(), depth, branch) >= floor.chance) continue;
            result = entry;
        }
        return result;
    }

    static FloorSpec specAt(int depth, int branch) {
        Map.Entry<String, FloorSpec> match = at(depth, branch);
        return match == null ? null : match.getValue();
    }

    public static boolean isBoss(FloorSpec floor, int depth) {
        return floor.boss != null && floor.boss.enabledDepths.contains(depth);
    }

    public static Level generate(Map.Entry<String, FloorSpec> floor) {
        Dungeon.level = null;
        Actor.clear();
        int key = Dungeon.depth + 1000 * Dungeon.branch;
        if (!Dungeon.generatedLevels.contains(key)) Dungeon.generatedLevels.add(key);
        if (Dungeon.branch == 0 && Dungeon.depth > Statistics.deepestFloor) {
            Statistics.deepestFloor = Dungeon.depth;
            Statistics.completedWithNoKilling = Statistics.qualifiedForNoKilling;
        }
        Statistics.qualifiedForBossRemainsBadge = false;
        RegisteredLevel level = new RegisteredLevel(floor.getKey());
        level.create();
        if (Dungeon.branch == 0) Statistics.qualifiedForNoKilling = !Dungeon.bossLevel();
        Statistics.qualifiedForBossChallengeBadge = false;
        return level;
    }

    /** Vanilla sequences remain unchanged; custom coordinates occupy a disjoint part of the hash domain. */
    public static long customSeed(long runSeed, int depth, int branch) {
        long coordinate = (long) branch << 32 | Integer.toUnsignedLong(depth);
        // For a fixed run seed this is a permutation of 64-bit coordinates.
        return mix(runSeed + (coordinate ^ 0xd1b54a32d192ed03L));
    }

    private static double roll(String id, int depth, int branch) {
        long salt = 0xcbf29ce484222325L;
        for (int i = 0; i < id.length(); i++) salt = (salt ^ id.charAt(i)) * 0x100000001b3L;
        return (mix(customSeed(Dungeon.seed, depth, branch) ^ salt) >>> 11) * 0x1.0p-53;
    }

    private static long mix(long n) {
        n = (n ^ (n >>> 30)) * 0xbf58476d1ce4e5b9L;
        n = (n ^ (n >>> 27)) * 0x94d049bb133111ebL;
        return n ^ (n >>> 31);
    }

    private static boolean vanilla(int depth, int branch) {
        return branch == 0 && depth >= 1 && depth <= 26
                || branch == 1 && (depth >= 11 && depth <= 14 || depth >= 16 && depth <= 19);
    }

    private static boolean available(int depth, int branch) {
        return vanilla(depth, branch) || at(depth, branch) != null;
    }

    public static boolean canTravel(int depth, int branch) {
        return depth >= 1 && depth <= FloorSpec.MAX_DEPTH && branch >= 0 && branch <= FloorSpec.MAX_BRANCH
                && (available(depth, branch) || Dungeon.levelHasBeenGenerated(depth, branch));
    }

    private static int firstActive(FloorSpec floor) {
        for (int depth : floor.depths) if (specAt(depth, floor.branch) == floor) return depth;
        return -1;
    }

    static int adjacent(int depth, int branch, int direction) {
        if (branch < 2 && available(depth + direction, branch)) return depth + direction;
        if (branch >= 2) {
            for (int candidate = depth + direction; candidate >= 1 && candidate <= FloorSpec.MAX_DEPTH; candidate += direction) {
                if (available(candidate, branch)) return candidate;
            }
        }
        return -1;
    }

    public static int fallDepth(int depth, int branch) {
        if (branch >= 2 || depth >= 26 && branch == 0 && (Dungeon.level instanceof RegisteredLevel || available(depth + 1, branch))) {
            int next = adjacent(depth, branch, 1);
            return next == -1 ? depth : next;
        }
        return depth + 1;
    }

    /** Adds dedicated portal chambers at regular floors; others use a route stair. */
    public static void addEntryRooms(List<Room> rooms) {
        Map<String, FloorSpec> floors = ModRuntime.floors();
        if (floors.isEmpty()) return;
        for (FloorSpec floor : new TreeMap<>(floors).values()) {
            FloorSpec.Entry entry = floor.entry;
            if (entry == null || !entry.room.equals("special") || entry.fromDepth != Dungeon.depth || entry.fromBranch != Dungeon.branch)
                continue;
            int target = firstActive(floor);
            if (target != -1) rooms.add(new FloorEntryRoom(target, floor.branch));
        }
    }

    /** Called after native generation (and when loading old maps to install missing links). */
    public static void decorate(Level level) {
        Map<String, FloorSpec> floors = ModRuntime.floors();
        if (level == null || floors.isEmpty() || level.transitions.isEmpty()) return;
        int depth = Dungeon.depth, branch = Dungeon.branch;
        // Native generation RNG is not used for link placement, including when decorating restored floors.
        for (FloorSpec floor : new TreeMap<>(floors).values()) {
            boolean branchEntry = floor.entry != null && floor.entry.fromBranch == branch && floor.entry.fromDepth == depth;
            boolean continuation = branch == 0 && floor.connectAfterDepth == depth;
            if (!branchEntry && !continuation) continue;
            int target = firstActive(floor);
            if (target <= 0 || hasLink(level, target, floor.branch)) continue;
            int anchor = level instanceof LastLevel && continuation ? LastLevel.AMULET_POS
                    : branchEntry && floor.entry.room.equals("special") ? level.exit() : level.entrance();
            if (anchor <= 0) anchor = level.entrance();
            int cell = portalCell(level, anchor);
            if (cell == -1) continue;
            addLink(level, cell, continuation ? Type.REGULAR_EXIT : Type.BRANCH_EXIT,
                    target, floor.branch, continuation ? Type.REGULAR_ENTRANCE : Type.BRANCH_ENTRANCE);
        }
    }

    private static boolean hasLink(Level level, int targetDepth, int targetBranch) {
        for (LevelTransition transition : level.transitions) {
            if (transition.destDepth == targetDepth && transition.destBranch == targetBranch) return true;
        }
        return false;
    }

    static void normalize(RegisteredLevel level, FloorSpec floor) {
        int depth = Dungeon.depth, branch = Dungeon.branch;
        int previous = adjacent(depth, branch, -1);
        int next = adjacent(depth, branch, 1);
        int first = firstActive(floor);
        LevelTransition entrance = find(level, Type.REGULAR_ENTRANCE, Type.SURFACE);
        if (entrance == null) entrance = find(level, Type.BRANCH_ENTRANCE, Type.BRANCH_ENTRANCE);
        if (entrance != null && !(entrance instanceof FloorTransition)) {
            if (branch >= 2 && floor.entry != null && depth == first) {
                replaceLink(level, entrance, Type.BRANCH_ENTRANCE, floor.entry.fromDepth, floor.entry.fromBranch, Type.BRANCH_EXIT);
            } else if (branch == 0 && floor.connectAfterDepth != -1 && depth == first) {
                replaceLink(level, entrance, Type.REGULAR_ENTRANCE, floor.connectAfterDepth, 0, Type.REGULAR_EXIT);
            } else if (previous != -1) {
                replaceLink(level, entrance, Type.REGULAR_ENTRANCE, previous, branch, Type.REGULAR_EXIT);
            } else if (branch != 0 || depth != 1) {
                // The floor still needs an arrival marker for its first visit and resurrection.
                replaceLink(level, entrance, Type.REGULAR_ENTRANCE, depth, branch, Type.REGULAR_ENTRANCE);
            }
        }
        LevelTransition exit = find(level, Type.REGULAR_EXIT, Type.REGULAR_EXIT);
        if (exit != null && !(exit instanceof FloorTransition)) {
            if (next != -1) replaceLink(level, exit, Type.REGULAR_EXIT, next, branch, Type.REGULAR_ENTRANCE);
            else {
                level.transitions.remove(exit);
                Level.set(exit.cell(), Terrain.EMPTY, level);
            }
        }
    }

    private static LevelTransition find(Level level, Type first, Type second) {
        for (LevelTransition t : level.transitions) if (t.type == first || t.type == second) return t;
        return null;
    }

    private static void replaceLink(Level level, LevelTransition old, Type type, int depth, int branch, Type arrival) {
        FloorTransition link = new FloorTransition(level, old.cell(), type, depth, branch, arrival);
        link.set(old.left, old.top, old.right, old.bottom);
        level.transitions.set(level.transitions.indexOf(old), link);
    }

    static void addLink(Level level, int cell, Type type, int depth, int branch, Type arrival) {
        Level.set(cell, type == Type.BRANCH_EXIT || type == Type.REGULAR_EXIT ? Terrain.EXIT : Terrain.ENTRANCE, level);
        level.transitions.add(new FloorTransition(level, cell, type, depth, branch, arrival));
    }

    private static int portalCell(Level level, int anchor) {
        boolean[] reachable = reachable(level, level.entrance(), false);
        int best = -1, distance = Integer.MAX_VALUE;
        for (int cell = 0; cell < level.length(); ++cell) {
            int tile = level.map[cell];
            if (tile != Terrain.EMPTY && tile != Terrain.EMPTY_DECO && tile != Terrain.GRASS && tile != Terrain.EMBERS) continue;
            if (!reachable[cell] || !level.passable[cell] || !FloorEditor.vacant(level, cell)) continue;
            int candidate = level.distance(cell, anchor);
            if (candidate < distance) { distance = candidate; best = cell; }
        }
        return best;
    }

    static boolean[] reachable(Level level, int origin, boolean includeLocked) {
        boolean[] seen = new boolean[level.length()];
        if (!FloorEditor.passable(level, origin)) return seen;
        int[] queue = new int[seen.length];
        int head = 0, tail = 0, width = level.width();
        seen[origin] = true;
        queue[tail++] = origin;
        while (head < tail) {
            int cell = queue[head++];
            for (int i = -1; i <= 1; ++i) for (int j = -1; j <= 1; ++j) {
                int neighbor = cell + i + j * width;
                if (!level.insideMap(neighbor) || seen[neighbor]) continue;
                int tile = level.map[neighbor];
                if (FloorEditor.passable(level, neighbor) || tile == Terrain.DOOR || tile == Terrain.SECRET_DOOR
                        || includeLocked && (tile == Terrain.LOCKED_DOOR || tile == Terrain.BARRICADE || tile == Terrain.CRYSTAL_DOOR)) {
                    seen[neighbor] = true;
                    queue[tail++] = neighbor;
                }
            }
        }
        return seen;
    }

    public static LevelTransition arrival(Level level, Type type, LevelTransition source) {
        if (source instanceof FloorTransition) {
            FloorTransition from = (FloorTransition) source;
            for (LevelTransition candidate : level.transitions) {
                if (candidate.type == type && candidate.destDepth == from.sourceDepth && candidate.destBranch == from.sourceBranch) {
                    return candidate;
                }
            }
        }
        return level.getTransition(type);
    }

    public static boolean activate(Level level, Hero hero, FloorTransition transition) {
        if (level.locked || transition.destDepth == Dungeon.depth && transition.destBranch == Dungeon.branch) return false;
        LevelTransition destination = GameEvents.transition(hero, level, transition);
        if (destination == null || !canTravel(destination.destDepth, destination.destBranch)) return false;
        Level.beforeTransition();
        InterlevelScene.curTransition = destination;
        InterlevelScene.mode = transition.type == Type.REGULAR_EXIT || transition.type == Type.BRANCH_EXIT
                ? InterlevelScene.Mode.DESCEND : InterlevelScene.Mode.ASCEND;
        Game.switchScene(InterlevelScene.class);
        return true;
    }
}
