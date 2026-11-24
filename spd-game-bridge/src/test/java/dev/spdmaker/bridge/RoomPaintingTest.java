package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.Room;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.secret.SecretGardenRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.GardenRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.standard.EmptyRoom;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import com.watabou.utils.SparseArray;
import dev.spdmaker.api.level.RoomEditor;
import dev.spdmaker.api.level.RoomSpec;
import org.junit.Test;

import java.util.HashSet;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

public final class RoomPaintingTest {
    private static final class TestLevel extends Level {
        @Override protected boolean build() { return true; }
        @Override protected void createMobs() { }
        @Override protected void createItems() { }
    }

    @Test public void paintKeepsDoorsAndRepairsDisconnectedApproaches() {
        TestLevel level = level();
        AtomicReference<RoomEditor> retained = new AtomicReference<>();
        RoomSpec spec = RoomSpec.builder().dimensions(8, 8, 6, 6).onPaint((ctx, room) -> {
            retained.set(room);
            assertEquals("room_test", ctx.modId());
            assertEquals(8, room.w());
            assertEquals(6, room.h());
            assertEquals(2, room.doors().size());
            assertEquals(0, room.doors().get(0).x);
            assertEquals(7, room.doors().get(1).x);
            room.rect(Integer.MIN_VALUE + 20, Integer.MIN_VALUE + 20,
                    Integer.MAX_VALUE, Integer.MAX_VALUE, "vanilla:chasm");
            room.set(0, 3, "vanilla:wall");
            assertFalse(room.trap(1, 3, "vanilla:worn_dart_trap", true));
        }).build();
        RoomGeneration.Candidate content = new RoomGeneration.Candidate("room_test:passage", spec);
        RegisteredStandardRoom room = room(content);
        room.connected.put(new RegisteredStandardRoom(), new Room.Door(1, 4));
        room.connected.put(new RegisteredStandardRoom(), new Room.Door(8, 4));
        room.paint(level);
        level.map[4 * 11 + 1] = Terrain.DOOR;
        level.map[4 * 11 + 8] = Terrain.SECRET_DOOR;

        RoomPainting.paint(level, room, content);

        assertEquals(Terrain.DOOR, level.map[4 * 11 + 1]);
        assertEquals(Terrain.SECRET_DOOR, level.map[4 * 11 + 8]);
        for (int x = 2; x <= 7; x++) assertEquals(Terrain.EMPTY, level.map[4 * 11 + x]);
        assertEquals(Terrain.CHASM, level.map[2 * 11 + 4]);
        assertEquals(Terrain.WALL, level.map[2 * 11 + 8]);
        assertThrows(IllegalStateException.class, retained.get()::w);
    }

    @Test public void featurePlacementWorksBeforeFlagMaps() {
        TestLevel level = level();
        int challenges = Dungeon.challenges;
        Level mounted = Dungeon.level;
        Dungeon.challenges = 0;
        Dungeon.level = null;
        try {
            RoomSpec spec = RoomSpec.builder().dimensions(8, 8, 6, 6).onPaint((ctx, room) -> {
                assertTrue(room.trap(2, 2, "vanilla:worn_dart_trap", true));
                assertTrue(room.plant(3, 2, "vanilla:sungrass"));
            }).build();
            RoomGeneration.Candidate content = new RoomGeneration.Candidate("room_test:features", spec);
            RegisteredStandardRoom room = room(content);
            room.paint(level);
            RoomPainting.paint(level, room, content);
            assertNotNull(level.traps.get(3 * 11 + 3));
            assertEquals(Terrain.TRAP, level.map[3 * 11 + 3]);
            assertNotNull(level.plants.get(3 * 11 + 4));
        } finally {
            Dungeon.challenges = challenges;
            Dungeon.level = mounted;
        }
    }

    @Test public void runLedgerPersistsQualifiedIdsAndResetsForNewRuns() {
        ModDataComponent ledger = new ModDataComponent();
        ledger.markRoomGenerated("first_mod:hall");
        Bundle save = new Bundle();
        ledger.store(save);
        ModDataComponent loaded = new ModDataComponent();
        loaded.restore(save);
        assertTrue(loaded.roomGenerated("first_mod:hall"));
        assertFalse(loaded.roomGenerated("second_mod:hall"));
        assertFalse(new ModDataComponent().roomGenerated("first_mod:hall"));
    }

    @Test public void missingRoomModStillRestoresNativeBoundsAndContentId() {
        RoomSpec spec = RoomSpec.builder().kind(RoomSpec.Kind.SECRET).dimensions(8, 8, 6, 6).build();
        RegisteredSecretRoom source = new RegisteredSecretRoom(new RoomGeneration.Candidate("absent:secret", spec));
        assertTrue(source.setSize());
        source.shift(2, 3);
        Bundle bundle = new Bundle();
        source.storeInBundle(bundle);
        assertEquals(RegisteredSecretRoom.class, ContentBundles.resolve(bundle, ""));
        RegisteredSecretRoom restored = new RegisteredSecretRoom();
        restored.restoreFromBundle(bundle);
        assertEquals("absent:secret", restored.contentId());
        assertEquals(source.left, restored.left);
        assertEquals(source.top, restored.top);
        assertEquals(8, restored.width());
        assertEquals(6, restored.height());
    }

    @Test public void weightedSlotsHonorDepthKindAndRunReservations() {
        RoomSpec.Builder prototype = RoomSpec.builder().depths(3, 4).weight(Float.MAX_VALUE).uniquePerRun(true);
        Map<String, RoomSpec> registry = Map.of(
                "room_test:standard", prototype.kind(RoomSpec.Kind.STANDARD).build(),
                "room_test:special", prototype.kind(RoomSpec.Kind.SPECIAL).build(),
                "room_test:secret", prototype.kind(RoomSpec.Kind.SECRET).build(),
                "room_test:disabled", prototype.weight(0).build());
        ModDataComponent run = new ModDataComponent();
        run.markRoomGenerated("room_test:special");
        Random.pushGenerator(31415L);
        try {
            RoomGeneration.selectRooms(registry, run, 3, () -> {
                assertTrue(RoomGeneration.standard(EmptyRoom::new) instanceof RegisteredStandardRoom);
                assertTrue(RoomGeneration.standard(EmptyRoom::new) instanceof EmptyRoom);
                assertTrue(RoomGeneration.special(GardenRoom::new) instanceof GardenRoom);
                assertTrue(RoomGeneration.secret(SecretGardenRoom::new) instanceof RegisteredSecretRoom);
                assertTrue(RoomGeneration.secret(SecretGardenRoom::new) instanceof SecretGardenRoom);
                return null;
            });
            RoomGeneration.selectRooms(registry, run, 5, () -> {
                assertTrue(RoomGeneration.standard(EmptyRoom::new) instanceof EmptyRoom);
                assertTrue(RoomGeneration.secret(SecretGardenRoom::new) instanceof SecretGardenRoom);
                return null;
            });
            assertFalse(run.roomGenerated("room_test:standard"));
            assertFalse(run.roomGenerated("room_test:secret"));
        } finally {
            Random.popGenerator();
        }
    }

    private static TestLevel level() {
        TestLevel level = new TestLevel();
        level.mobs = new HashSet<>();
        level.heaps = new SparseArray<>();
        level.traps = new SparseArray<>();
        level.plants = new SparseArray<>();
        level.setSize(11, 9);
        return level;
    }

    private static RegisteredStandardRoom room(RoomGeneration.Candidate content) {
        RegisteredStandardRoom room = new RegisteredStandardRoom(content);
        assertTrue(room.setSize());
        room.shift(1 - room.left, 1 - room.top);
        return room;
    }
}
