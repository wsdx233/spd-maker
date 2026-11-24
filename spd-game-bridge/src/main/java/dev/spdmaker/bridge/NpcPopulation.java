package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.RegularLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.Room;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.secret.SecretRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.SpecialRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.standard.StandardRoom;
import com.watabou.utils.Random;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.NpcSpec;
import dev.spdmaker.api.level.RoomSpec;
import java.util.Map;

/** Places at most one instance of each declared character, using the native floor seed. */
public final class NpcPopulation {
    private NpcPopulation() { }

    public static void populate(Level floor) {
        for (Map.Entry<String, NpcSpec> entry : ModRuntime.npcs().entrySet()) {
            NpcSpec.Spawn spawn = entry.getValue().spawn;
            if (spawn == null || spawn.branch != Dungeon.branch || spawn.depth != Dungeon.depth) continue;
            String id = entry.getKey();
            if (present(floor, id)) continue;
            int cell = select(floor, spawn.roomKind);
            if (cell == -1) continue;
            RegisteredNpc npc = new RegisteredNpc(id);
            npc.pos = cell;
            floor.mobs.add(npc);
        }
    }

    private static boolean present(Level floor, String id) {
        for (Mob mob : floor.mobs) if (mob instanceof RegisteredNpc && id.equals(ContentBundles.id(mob))) return true;
        return false;
    }

    private static int select(Level floor, RoomSpec.Kind kind) {
        int entrance = floor.entrance();
        boolean[] reachable = entrance >= 0 && entrance < floor.length() ? FloorRoutes.reachable(floor, entrance, false) : null;
        int chosen = -1, count = 0;
        for (int cell = 0; cell < floor.length(); cell++) {
            if (reachable != null && !reachable[cell] || !FloorEditor.passable(floor, cell)
                    || !FloorEditor.vacant(floor, cell) || !matches(floor, cell, kind)) continue;
            if (Random.Int(++count) == 0) chosen = cell;
        }
        return chosen;
    }

    private static boolean matches(Level floor, int cell, RoomSpec.Kind kind) {
        if (kind == null) return true;
        if (!(floor instanceof RegularLevel)) return false;
        Room room = ((RegularLevel) floor).room(cell);
        switch (kind) {
            case STANDARD: return room instanceof StandardRoom;
            case SPECIAL: return room instanceof SpecialRoom && !(room instanceof SecretRoom);
            case SECRET: return room instanceof SecretRoom;
            default: return false;
        }
    }
}
