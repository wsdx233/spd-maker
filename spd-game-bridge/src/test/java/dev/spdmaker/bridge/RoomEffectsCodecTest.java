package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import dev.spdmaker.bridge.RoomEffects.Event;
import dev.spdmaker.bridge.RoomEffects.Kind;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;

import static dev.spdmaker.bridge.RoomEffects.*;
import static org.junit.Assert.*;

public final class RoomEffectsCodecTest {
    private static final int CELLS = 36, VERSION = 4, ITEM = ItemSpriteSheet.SOMETHING;

    @Test public void dropAndChasmUseBoundedCellArt() throws IOException {
        assertEquals(32, Kind.DROP.ordinal());
        assertEquals(33, Kind.ITEM_FALL.ordinal());
        Event drop = decode(section(Kind.DROP, 0, 6, 7, ITEM, DROP_STACKED, 0x993322, 10, "test:blade", null), CELLS).get(0);
        assertEquals("test:blade", drop.itemId());
        assertEquals(0x993322, new RoomItemArt(drop).glowing().color);
        assertEquals(6, drop.from);
        assertEquals(7, drop.to);
        decode(section(Kind.DROP, 0, 6, 6, ItemSpriteSheet.GOLD, DROP_GOLD, 0, 0, "", null), CELLS);
        decode(section(Kind.ITEM_FALL, 0, 6, 6, ITEM, FALL_REMOVE_HEAP, 0, 0, "", null), CELLS);
        rejects(section(Kind.DROP, 1, 6, 7, ITEM, 0, 0, 0, "", null));
        rejects(section(Kind.DROP, 0, 6, CELLS, ITEM, 0, 0, 0, "", null));
        rejects(section(Kind.DROP, 0, 6, 6, ITEM, DROP_GOLD, 0, 0, "", null));
        rejects(section(Kind.DROP, 0, 6, 6, ITEM, 8, 0, 0, "", null));
        rejects(section(Kind.ITEM_FALL, 0, 6, 7, ITEM, 0, 0, 0, "", null));
        rejects(section(Kind.ITEM_FALL, 0, 6, 6, ITEM, 2, 0, 0, "", null));
        rejects(section(Kind.ITEM_FALL, 0, 6, 6, ITEM, 0, 1.5f, .2f, "", null));
        rejects(section(Kind.ITEM_FALL, 0, 6, 6, ITEM, 0, 1, Float.NaN, "", null));
        rejects(section(Kind.ITEM_FALL, 0, 6, 6, ITEM, 0, 0, Float.POSITIVE_INFINITY, "", null));
        rejects(section(Kind.ITEM_FALL, 0, 6, 6, ITEM, 0, 0, 0, "test:../item", null));
    }

    @Test public void onlyConfirmedHeapPickupsCanRevealTheNextTop() throws IOException {
        byte[] reveal = appearance(ITEM, 0x334455, .3f, "a:" + "b".repeat(191));
        byte[] section = section(Kind.PICKUP, 1, 6, 6, ITEM, PICKUP_HEAP | PICKUP_REVEAL | PICKUP_HIDDEN, 0, 0, "", reveal);
        Event pickup = decode(section, CELLS).get(0);
        assertEquals(193, pickup.reveal.id.length());
        assertEquals(0x334455, new RoomItemArt(pickup.reveal).glowing().color);
        assertNull(decode(section(Kind.PICKUP, 1, 6, 6, ITEM, PICKUP_JOURNAL, 0, 0, "", null), CELLS).get(0).reveal);
        rejects(Arrays.copyOf(section, section.length - 1));
        rejects(section(Kind.PICKUP, 1, 6, 6, ITEM, PICKUP_REVEAL, 0, 0, "", reveal));
        rejects(section(Kind.PICKUP, 1, 6, 6, ITEM, PICKUP_HEAP | PICKUP_HIDDEN, 0, 0, "", null));
        rejects(section(Kind.PICKUP, 1, 6, 6, ITEM, PICKUP_HEAP | PICKUP_JOURNAL, 0, 0, "", null));
        rejects(section(Kind.PICKUP, 1, 6, 6, ITEM, PICKUP_HEAP | PICKUP_REVEAL, 0, 0, "",
                appearance(ITEM, 0, 0, "a:" + "b".repeat(192))));
        rejects(section(Kind.PICKUP, 1, 6, 6, ITEM, PICKUP_HEAP | PICKUP_REVEAL, 0, 0, "",
                appearance(65535, 0, 0, "")));
        rejects(section(Kind.PICKUP, 1, 6, 6, ITEM, PICKUP_HEAP | PICKUP_REVEAL, 0, 0, "",
                appearance(ITEM, -1, .3f, "")));
    }

    @Test public void fallHasTheSameShapeAsDeathAndKeepsOldCodes() throws IOException {
        assertEquals(15, Kind.DEATH.ordinal());
        assertEquals(31, Kind.SCENE_FLASH.ordinal());
        assertEquals(34, Kind.MOB_FALL.ordinal());
        for (Kind kind : new Kind[]{Kind.DEATH, Kind.MOB_FALL}) {
            assertEquals(kind, decode(section(kind, 1, 6, 6, 0, 0, 0, 0, "", null), CELLS).get(0).kind);
            rejects(section(kind, 0, 6, 6, 0, 0, 0, 0, "", null));
            rejects(section(kind, 1, 6, 7, 0, 0, 0, 0, "", null));
            rejects(section(kind, 1, 6, 6, 1, 0, 0, 0, "", null));
            rejects(section(kind, 1, 6, 6, 0, 0, 0, .1f, "", null));
        }
    }

    @Test public void cellSplashAndMobBoltStylesDecodeCleanly() throws IOException {
        Event cellSplash = decode(section(Kind.SPLASH, 0, 10, 10, 0xFF3399FF, 8, 0, 0, "", null), CELLS).get(0);
        assertEquals(0, cellSplash.actor);
        assertEquals(10, cellSplash.from);
        assertEquals(8, cellSplash.icon);
        rejects(section(Kind.SPLASH, -1, 10, 10, 0xFF3399FF, 8, 0, 0, "", null));
        rejects(section(Kind.SPLASH, 0, 10, 11, 0xFF3399FF, 8, 0, 0, "", null));
        rejects(section(Kind.SPLASH, 0, 10, 10, 0xFF3399FF, 0, 0, 0, "", null));

        for (int style : new int[]{
                com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile.FIRE,
                com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile.ELMO,
                com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile.SHAMAN_RED,
                com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile.SHAMAN_BLUE,
                com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile.SHAMAN_PURPLE,
                com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile.SHAMAN_ELMO
        }) {
            Event bolt = decode(section(Kind.WAND_MISSILE, 1, 6, 12, style, 0, 0, 0, "", null), CELLS).get(0);
            assertEquals(style, bolt.value);
        }
        Event scorpio = decode(section(Kind.PROJECTILE, 1, 6, 12, ItemSpriteSheet.FISHING_SPEAR,
                RoomProjectile.SCORPIO, 0, 0, "", null), CELLS).get(0);
        assertEquals(RoomProjectile.SCORPIO, scorpio.icon);
    }

    private static void rejects(byte[] section) {
        assertThrows(IOException.class, () -> decode(section, CELLS));
    }

    private static byte[] section(Kind kind, int actor, int from, int to, int image, int icon, float color, float period,
                                  String key, byte[] reveal) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeByte(VERSION);
            out.writeByte(1);
            out.writeByte(kind.ordinal());
            out.writeInt(actor);
            out.writeInt(from);
            out.writeInt(to);
            out.writeInt(image);
            out.writeShort(icon);
            out.writeFloat(color);
            out.writeFloat(period);
            out.writeUTF(key);
            if (reveal != null) out.write(reveal);
        }
        return bytes.toByteArray();
    }

    private static byte[] appearance(int image, int color, float period, String key) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeShort(image);
            out.writeInt(color);
            out.writeFloat(period);
            out.writeUTF(key);
        }
        return bytes.toByteArray();
    }
}
