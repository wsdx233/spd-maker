package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.painters.Painter;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.Room;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.secret.SecretRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.SpecialRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.standard.StandardRoom;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.level.RoomSpec;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/** Selects qualified room IDs while vanilla is filling its ordinary room slots. */
public final class RoomGeneration {
    private static final ThreadLocal<Selection> SELECTING = new ThreadLocal<>();

    private RoomGeneration() { }

    public static <T> T selectRooms(Supplier<T> vanilla) {
        Map<String, RoomSpec> rooms = ModRuntime.rooms();
        if (rooms.isEmpty() || Dungeon.bossLevel()) return vanilla.get();
        return selectRooms(rooms, ModDataComponent.dungeon(), Dungeon.depth, vanilla);
    }

    static <T> T selectRooms(Map<String, RoomSpec> rooms, ModDataComponent run, int depth, Supplier<T> vanilla) {
        Selection previous = SELECTING.get();
        SELECTING.set(new Selection(rooms, run, depth));
        try {
            return vanilla.get();
        } finally {
            if (previous == null) SELECTING.remove();
            else SELECTING.set(previous);
        }
    }

    public static StandardRoom standard(Supplier<StandardRoom> fallback) {
        Candidate chosen = select(RoomSpec.Kind.STANDARD);
        return chosen == null ? fallback.get() : new RegisteredStandardRoom(chosen);
    }

    public static SpecialRoom special(Supplier<SpecialRoom> fallback) {
        SpecialRoom room = customSpecial();
        return room == null ? fallback.get() : room;
    }

    public static SpecialRoom customSpecial() {
        Candidate chosen = select(RoomSpec.Kind.SPECIAL);
        return chosen == null ? null : new RegisteredSpecialRoom(chosen);
    }

    public static SecretRoom secret(Supplier<SecretRoom> fallback) {
        Candidate chosen = select(RoomSpec.Kind.SECRET);
        return chosen == null ? fallback.get() : new RegisteredSecretRoom(chosen);
    }

    private static Candidate select(RoomSpec.Kind kind) {
        Selection selection = SELECTING.get();
        if (selection == null) return null;
        // One unit for the native fallback; skip the draw if no custom room is eligible.
        double total = 1;
        for (Map.Entry<String, RoomSpec> entry : selection.rooms.entrySet()) {
            if (selection.eligible(entry, kind)) total += entry.getValue().weight;
        }
        if (total == 1) return null;
        double roll = Random.Float() * total;
        if (roll < 1) return null;
        roll -= 1;
        for (Map.Entry<String, RoomSpec> entry : selection.rooms.entrySet()) {
            if (!selection.eligible(entry, kind)) continue;
            RoomSpec spec = entry.getValue();
            roll -= spec.weight;
            if (roll < 0) {
                String id = entry.getKey();
                if (spec.uniquePerRun) selection.reserved.add(id);
                return new Candidate(id, spec);
            }
        }
        return null;
    }

    public static void paintSelected(Level level, List<Room> rooms) {
        for (Room room : rooms) {
            if (!(room instanceof Proxy)) continue;
            Candidate content = ((Proxy) room).roomContent();
            if (content == null || content.spec == null) continue;
            if (content.spec.onPaint != null) RoomPainting.paint(level, room, content);
        }
    }

    /** Invoked only once the entire build has succeeded, including any floor-level edits. */
    public static void commit(Level level) {
        if (!(level instanceof RoomList)) return;
        List<Room> rooms = ((RoomList) level).spdBridge$generatedRooms();
        ModDataComponent run = ModDataComponent.dungeon();
        if (rooms == null || run == null) return;
        for (Room room : rooms) {
            if (!(room instanceof Proxy)) continue;
            Candidate content = ((Proxy) room).roomContent();
            if (content != null && content.spec != null && content.spec.uniquePerRun) run.markRoomGenerated(content.id);
        }
    }

    public interface RoomList {
        List<Room> spdBridge$generatedRooms();
    }

    private static final class Selection {
        final Map<String, RoomSpec> rooms;
        final ModDataComponent run;
        final int depth;
        final Set<String> reserved = new HashSet<>();

        Selection(Map<String, RoomSpec> rooms, ModDataComponent run, int depth) {
            this.rooms = rooms;
            this.run = run;
            this.depth = depth;
        }

        boolean eligible(Map.Entry<String, RoomSpec> entry, RoomSpec.Kind kind) {
            RoomSpec spec = entry.getValue();
            return spec.kind == kind && spec.weight > 0 && depth >= spec.firstDepth && depth <= spec.lastDepth
                    && (!spec.uniquePerRun || (!reserved.contains(entry.getKey())
                        && (run == null || !run.roomGenerated(entry.getKey()))));
        }
    }

    interface Proxy extends ContentBundles.Content {
        Candidate roomContent();
        @Override default String contentId() { return roomContent() == null ? null : roomContent().id; }
    }

    static final class Candidate {
        final String id;
        final RoomSpec spec;

        Candidate(String id, RoomSpec spec) {
            this.id = id;
            this.spec = spec;
        }

        static Candidate restore(Bundle bundle, RoomSpec.Kind kind) {
            String id = ContentBundles.readId(bundle);
            if (id == null) return null;
            RoomSpec spec = ModRuntime.room(id);
            return new Candidate(id, spec != null && spec.kind == kind ? spec : null);
        }

        int minWidth(int fallback) { return spec == null ? fallback : spec.minWidth; }
        int maxWidth(int fallback) { return spec == null ? fallback : spec.maxWidth; }
        int minHeight(int fallback) { return spec == null ? fallback : spec.minHeight; }
        int maxHeight(int fallback) { return spec == null ? fallback : spec.maxHeight; }
    }

    static void paintBase(Level level, Room room, Room.Door.Type doorType) {
        Painter.fill(level, room, Terrain.WALL);
        Painter.fill(level, room, 1, Terrain.EMPTY);
        for (Room.Door door : room.connected.values()) {
            if (door != null) door.set(doorType);
        }
    }
}
