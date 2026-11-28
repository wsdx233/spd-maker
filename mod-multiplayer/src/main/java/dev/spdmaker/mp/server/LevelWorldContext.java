package dev.spdmaker.mp.server;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Goo;
import com.shatteredpixel.shatteredpixeldungeon.effects.TargetedCell;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.VaultLevel;
import com.watabou.utils.SparseArray;
import dev.spdmaker.bridge.Authority;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/** One resident vanilla level and scheduler. Only the room owner may mount a context. */
final class LevelWorldContext {
    private static final long FORCED_TURN_INTERVAL = TimeUnit.MILLISECONDS.toNanos(135);

    final int depth;
    final int branch;
    // Rendering variance must stay stable across seats and revisits without exposing the generation RNG.
    final long cosmeticSeed;
    final List<DungeonWorld.Player> members = new ArrayList<>();
    final Authority.Floor roster = new Authority.Floor(members);
    final Authority.ActorState actors;
    final DungeonWorld.SightInputs sightInputs = new DungeonWorld.SightInputs();
    private final Authority.RandomState random;
    private final Authority.PathState pathfinder = new Authority.PathState();
    private final SparseArray<TargetedCell> targetedCells = new SparseArray<>();
    Level level;
    boolean[] sharedVision;
    Goo goo;
    boolean rosterChanged;
    boolean ascentPrepared;
    private long nextForcedTurnAt;
    private boolean forcedClockRunning;
    private int gold, energy;
    private float mobsToChampion = 1;

    LevelWorldContext(int depth, int branch, long seed) {
        this(depth, branch, seed, ThreadLocalRandom.current().nextLong());
    }

    LevelWorldContext(int depth, int branch, long seed, long cosmeticSeed) {
        this.depth = depth;
        this.branch = branch;
        this.cosmeticSeed = cosmeticSeed;
        actors = new Authority.ActorState(1);
        random = new Authority.RandomState(seed ^ ((long) branch << 32) ^ (depth * 0x9e3779b97f4a7c15L));
    }

    int gold() { return gold; }
    int energy() { return energy; }
    float mobsToChampion() { return mobsToChampion; }

    void restoreFloorScalars(int gold, int energy, float mobsToChampion, boolean ascentPrepared) {
        this.gold = gold;
        this.energy = energy;
        this.mobsToChampion = mobsToChampion;
        this.ascentPrepared = ascentPrepared;
    }

    boolean forcedTurnDue(long now, boolean waitingForForcedTurns) {
        if (!waitingForForcedTurns) {
            forcedClockRunning = false;
            return false;
        }
        if (!forcedClockRunning) forcedTurnSettled(now);
        return now - nextForcedTurnAt >= 0;
    }

    void forcedTurnSettled(long now) {
        forcedClockRunning = true;
        nextForcedTurnAt = now + FORCED_TURN_INTERVAL;
    }

    void resetForcedTurnClock() { forcedClockRunning = false; }

    Authority.Scope mount(Authority authority, Authority.ActorAccess scheduler, boolean split) {
        Authority.Scope members = authority.floor(roster);
        Level previous = Dungeon.level;
        int previousDepth = Dungeon.depth, previousBranch = Dungeon.branch;
        int previousGold = Dungeon.gold, previousEnergy = Dungeon.energy;
        float previousChampions = Dungeon.mobsToChampion;
        SparseArray<TargetedCell> previousCells = TargetedCell.cells;
        boolean localCurrency = split || level instanceof VaultLevel;
        // Actor registries and clocks are floor-local; allocation is room-wide. Migrating
        // heroes and buffs retain their IDs, even between floors at the same depth.
        actors.nextId = scheduler.authorityNextId();
        scheduler.authoritySwapActors(actors);
        authority.swapRandom(random);
        authority.swapPathfinder(pathfinder);
        Dungeon.level = level;
        Dungeon.depth = depth;
        Dungeon.branch = branch;
        if (localCurrency) {
            Dungeon.gold = gold;
            Dungeon.energy = energy;
        }
        Dungeon.mobsToChampion = mobsToChampion;
        TargetedCell.cells = targetedCells;
        return () -> {
            if (localCurrency) {
                gold = Dungeon.gold;
                energy = Dungeon.energy;
                Dungeon.gold = previousGold;
                Dungeon.energy = previousEnergy;
            }
            mobsToChampion = Dungeon.mobsToChampion;
            TargetedCell.cells = previousCells;
            Dungeon.level = previous;
            Dungeon.depth = previousDepth;
            Dungeon.branch = previousBranch;
            Dungeon.mobsToChampion = previousChampions;
            actors.nextId = scheduler.authorityNextId();
            scheduler.authoritySwapActors(actors);
            authority.swapRandom(random);
            authority.swapPathfinder(pathfinder);
            members.close();
        };
    }
}
