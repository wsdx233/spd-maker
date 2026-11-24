package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.watabou.utils.Bundle;

/** A persisted stair with an exact reverse route, even when a floor has multiple portals. */
public final class FloorTransition extends LevelTransition {
    public int sourceDepth, sourceBranch;

    public FloorTransition() { }

    FloorTransition(Level level, int cell, Type type, int depth, int branch, Type targetType) {
        super(level, cell, type, depth, branch, targetType);
        sourceDepth = Dungeon.depth;
        sourceBranch = Dungeon.branch;
    }

    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        bundle.put("source_depth", sourceDepth);
        bundle.put("source_branch", sourceBranch);
    }

    @Override public void restoreFromBundle(Bundle bundle) {
        super.restoreFromBundle(bundle);
        sourceDepth = bundle.getInt("source_depth");
        sourceBranch = bundle.getInt("source_branch");
    }
}
