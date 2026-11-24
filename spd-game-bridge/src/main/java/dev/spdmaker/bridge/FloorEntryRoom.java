package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition.Type;
import com.shatteredpixel.shatteredpixeldungeon.levels.painters.Painter;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.SpecialRoom;
import com.watabou.utils.Point;

/** A dedicated, unlocked portal chamber for a registered branch. The stair stores the route. */
public final class FloorEntryRoom extends SpecialRoom {
    private int targetDepth, targetBranch;

    public FloorEntryRoom() { }

    FloorEntryRoom(int targetDepth, int targetBranch) {
        this.targetDepth = targetDepth;
        this.targetBranch = targetBranch;
    }

    @Override public void paint(Level level) {
        Painter.fill(level, this, Terrain.WALL);
        Painter.fill(level, this, 1, Terrain.EMPTY);
        entrance().set(Door.Type.REGULAR);
        int cell = level.pointToCell(center());
        Painter.set(level, cell, Terrain.EXIT);
        level.transitions.add(new FloorTransition(level, cell, Type.BRANCH_EXIT, targetDepth, targetBranch, Type.BRANCH_ENTRANCE));
    }

    @Override public boolean canPlaceTrap(Point p) { return false; }
    @Override public boolean canPlaceCharacter(Point p, Level level) { return false; }
}
