package dev.spdmaker.api;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static dev.spdmaker.api.SpriteRegistry.Animation.ATTACK;
import static dev.spdmaker.api.SpriteRegistry.Animation.IDLE;
import static dev.spdmaker.api.SpriteRegistry.Animation.RUN;
import static dev.spdmaker.api.SpriteRegistry.IconKind.BUFF;
import static dev.spdmaker.api.SpriteRegistry.IconKind.TALENT;
import static org.junit.Assert.*;

public class SpriteRegistryTest {
    @Test public void itemSlotsAndUiDomainsResolveOwnerPaths() throws Exception {
        ModContext alpha = ModRuntime.prepareMod("alpha", ctx -> {
            ctx.meleeWeapon("blade", 2, "blade.png");
            ctx.itemImage("shared", "items/first.png");
            ctx.uiIcon(BUFF, "shared", "icons/buff.png");
            ctx.uiIcon(TALENT, "shared", "icons/talent.png");
            ctx.spritesheet("shared", SpriteRegistry.Sheet.single("sprites/mob.png"));
        }, path -> bytes("alpha/" + path));
        ModContext zeta = ModRuntime.prepareMod("zeta", ctx -> {
            ctx.meleeWeapon("blade", 1, "blade.png");
            ctx.itemImage("shared", "items/first.png");
        }, path -> bytes("zeta/" + path));

        SpriteRegistry.Builder builder = new SpriteRegistry.Builder();
        int first = SpriteRegistry.FIRST_MOD_IMAGE;
        for (ModContext mod : List.of(alpha, zeta)) {
            for (WeaponSpec weapon : mod.weapons.values()) builder.item(weapon.id, weapon.texture);
        }
        builder.add(alpha);
        builder.add(zeta);
        SpriteRegistry sprites = builder.build();
        builder.item("alpha:later", "alpha:later.png");

        Vfs.Builder assets = new Vfs.Builder();
        for (ModContext mod : List.of(alpha, zeta)) {
            assets.addMod(mod.modId, mod.source, mod.overlays, mod.messageFiles, mod.messages);
        }
        Vfs.Snapshot vfs = assets.build();
        assertEquals("alpha:blade", sprites.item(first).id);
        assertEquals("zeta:blade", sprites.item(first + 1).id);
        assertSame(sprites.item("alpha:shared"), sprites.item(first + 2));
        assertSame(sprites.item("zeta:shared"), sprites.item(first + 3));
        assertNull(sprites.item(first - 1));
        assertNull(sprites.item(first + 4));
        assertNull(sprites.item(Integer.MAX_VALUE));
        assertNull(sprites.icon(BUFF, "zeta:shared"));
        assertAsset(vfs, sprites.item(first + 3).texture, "zeta/items/first.png");
        assertAsset(vfs, sprites.icon(BUFF, "alpha:shared"), "alpha/icons/buff.png");
        assertAsset(vfs, sprites.icon(TALENT, "alpha:shared"), "alpha/icons/talent.png");
        assertAsset(vfs, sprites.spritesheet("alpha:shared").texture, "alpha/sprites/mob.png");
    }

    @Test public void staticAndAnimatedSheetsValidateDimensionsAndOwnFrameSequences() {
        List<Integer> attack = new ArrayList<>(List.of(2, 3));
        SpriteRegistry.Sheet sheet = new SpriteRegistry.Sheet("sprites/mob.png", 8, 16, 6f, Map.of(ATTACK, attack));
        attack.set(1, 100);
        assertEquals(List.of(2, 3), sheet.frames(ATTACK));
        assertEquals(List.of(0), sheet.frames(IDLE));
        assertTrue(sheet.frames(RUN).isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> sheet.frames(ATTACK).set(1, 100));
        assertTrue(sheet.fits(16, 32));
        assertFalse(sheet.fits(17, 32));
        assertFalse(sheet.fits(16, 16));
        assertFalse(sheet.fits(0, 16));
        assertThrows(IllegalArgumentException.class, () -> new SpriteRegistry.Sheet(
                "sprites/mob.png", 8, 16, 6f, Map.of(ATTACK, List.of(-1))));
        assertThrows(IllegalArgumentException.class, () -> new SpriteRegistry.Sheet(
                "sprites/mob.png", 8, 16, Float.NaN, Map.of()));
        SpriteRegistry.Sheet single = SpriteRegistry.Sheet.single("sprites/mob.png");
        assertTrue(single.singleImage());
        assertTrue(single.fits(7, 11));
        assertEquals(List.of(0), single.frames(IDLE));
    }

    @Test public void rejectsDuplicateItemsAndNonLocalArt() {
        ModRuntime.prepareMod("alpha", ctx -> {
            ctx.meleeWeapon("blade", 1, "blade.png");
            assertThrows(IllegalArgumentException.class, () -> ctx.itemImage("blade", "blade.png"));
            ctx.itemImage("other", "other.png");
            assertThrows(IllegalArgumentException.class, () -> ctx.meleeWeapon("other", 1, "other.png"));
            assertThrows(IllegalArgumentException.class, () -> ctx.uiIcon(BUFF, "other", "zeta:icon.png"));
            assertThrows(IllegalArgumentException.class, () -> ctx.itemImage("invalid", "../icon.png"));
        }, path -> bytes(path));
    }

    private static InputStream bytes(String value) {
        return new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8));
    }

    private static void assertAsset(Vfs.Snapshot vfs, String texture, String expected) throws Exception {
        try (InputStream in = vfs.open(texture)) {
            assertEquals(expected, new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }
}
