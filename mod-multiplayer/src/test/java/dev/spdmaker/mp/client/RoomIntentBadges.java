package dev.spdmaker.mp.client;

import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.watabou.noosa.Image;
import com.watabou.utils.RectF;
import dev.spdmaker.mp.protocol.Wire;
import java.lang.reflect.Method;
import java.util.List;
import static org.junit.Assert.*;

/** Exercises the HUD badge cache across different intents from the same seat, without a GL draw. */
final class RoomIntentBadges {
    static void verify(RoomClient client) throws Exception {
        var marks = new NativePartyOverlay.MapMarks(client, null, null);
        try {
            verify(marks, Wire.IntentKind.ATTACK, null, Terrain.EMPTY, ItemSpriteSheet.film.get(ItemSpriteSheet.SHORTSWORD));
            verify(marks, Wire.IntentKind.INTERACT, "HEAP", Terrain.EMPTY, ItemSpriteSheet.film.get(ItemSpriteSheet.BACKPACK));
            verify(marks, Wire.IntentKind.INTERACT, "CHEST", Terrain.EMPTY, ItemSpriteSheet.film.get(ItemSpriteSheet.CHEST));
            verify(marks, Wire.IntentKind.INTERACT, null, Terrain.LOCKED_DOOR, ItemSpriteSheet.film.get(ItemSpriteSheet.IRON_KEY));
            verify(marks, Wire.IntentKind.INTERACT, null, Terrain.ALCHEMY, Icons.ALCHEMY.get().frame());
            verify(marks, Wire.IntentKind.INTERACT, null, Terrain.EMPTY, Icons.PREFS.get().frame());
        } finally { marks.destroy(); }
    }

    private static void verify(NativePartyOverlay.MapMarks marks, Wire.IntentKind kind, String heap,
                               int terrain, RectF expected) throws Exception {
        Wire.Intent intent = new Wire.Intent(kind, 1, "", 1, List.of());
        Wire.Member member = new Wire.Member(1, "Scout", 1, 0, 0, 20, 20, 1, 0, 1,
                List.of(), Wire.Decision.READY, 0, 0, intent);
        List<Wire.Entity> entities = heap == null ? List.of() : List.of(new Wire.Entity(2, Wire.Kind.HEAP, "loot",
                1, 0, 0, heap, 0));
        Wire.Snapshot view = new Wire.Snapshot(1, 1, 1, 0, Wire.Mode.GROUP, Wire.Stair.NONE, 2, 1, false, 0,
                new byte[]{Terrain.EMPTY, (byte)terrain}, entities, List.of(), 0, new byte[]{1, 1}, List.of(member));
        Method render = marks.getClass().getDeclaredMethod("renderPartyActions", Wire.Snapshot.class);
        render.setAccessible(true);
        render.invoke(marks, view);
        var cache = marks.getClass().getDeclaredField("icons");
        cache.setAccessible(true);
        int visible = 0;
        for (Image badge : ((Image[][]) cache.get(marks))[0]) if (badge != null && badge.visible) {
            visible++;
            RectF actual = badge.frame();
            assertArrayEquals(new float[]{expected.left, expected.top, expected.right, expected.bottom},
                    new float[]{actual.left, actual.top, actual.right, actual.bottom}, 0);
        }
        assertEquals("Only the current action badge should remain visible", 1, visible);
    }
}
