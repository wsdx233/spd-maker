package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;
import dev.spdmaker.api.SpriteSpec;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.*;

public class MirrorPresentationTest {
    private static JSONObject sheet() throws Exception {
        return new JSONObject("{\"png\":\"example:art/bat.png\",\"width\":16,\"height\":24,\"fps\":12,"
                + "\"idle\":[0,1],\"run\":[2,3],\"attack\":[4],\"die\":[5]}");
    }

    @Test public void decodesAndDetachesSpriteSheet() throws Exception {
        JSONObject data = sheet();
        SpriteSpec sprite = MirrorBundles.sprite(data);
        data.getJSONArray("idle").put(0, 9);
        assertEquals("example:art/bat.png", sprite.texture);
        assertEquals(16, sprite.width);
        assertEquals(24, sprite.height);
        assertEquals(12, sprite.fps);
        assertArrayEquals(new int[]{0, 1}, sprite.idle());
        assertArrayEquals(new int[]{2, 3}, sprite.run());
        assertArrayEquals(new int[]{4}, sprite.attack());
        assertArrayEquals(new int[]{5}, sprite.die());
        assertEquals("example:art/bat.png", MirrorBundles.qualifiedPng("example:bat", "art/bat.png"));
    }

    @Test public void rejectsBadSpriteShapes() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> MirrorBundles.sprite(sheet().put("png", "art/bat.png")));
        assertThrows(IllegalArgumentException.class, () -> MirrorBundles.sprite(sheet().put("png", "example:../bat.png")));
        assertThrows(IllegalArgumentException.class, () -> MirrorBundles.sprite(sheet().put("fps", "12")));
        assertThrows(IllegalArgumentException.class, () -> MirrorBundles.sprite(sheet().put("die", new JSONArray().put(-1))));
        assertThrows(IllegalArgumentException.class, () -> MirrorBundles.sprite(sheet().put("idle", new JSONArray())));
        assertThrows(IllegalArgumentException.class, () -> MirrorBundles.sprite(sheet().put("__className", "example.Custom")));
        assertThrows(IllegalArgumentException.class, () -> MirrorBundles.sprite(new JSONObject().put("base", "example:bat")));
        SpriteSpec tint = MirrorBundles.sprite(new JSONObject().put("tint", 0xAA55AA));
        assertEquals(Integer.valueOf(0xAA55AA), tint.tint);
        assertNull(tint.baseSprite);
    }

    @Test public void decodesBuffAtlasOrPngWithOnlyLiteralText() throws Exception {
        JSONObject data = new JSONObject().put("icon", BuffIndicator.ARMOR).put("text", "3")
                .put("png", "example:art/buff.png").put("tint", 0x456789);
        MirrorBundles.BuffArt art = MirrorBundles.buffArt(data);
        data.put("text", "4");
        assertEquals(BuffIndicator.ARMOR, art.icon);
        assertEquals("3", art.text);
        assertEquals("example:art/buff.png", art.png);
        assertEquals(Integer.valueOf(0x456789), art.tint);
        assertEquals(BuffIndicator.POISON, MirrorBundles.buffArt(new JSONObject()
                .put("icon", BuffIndicator.POISON).put("text", "")).icon);
    }

    @Test public void rejectsBuffFieldsNotUsableForRendering() throws Exception {
        JSONObject data = new JSONObject().put("icon", BuffIndicator.ARMOR).put("text", "3");
        assertThrows(IllegalArgumentException.class, () -> MirrorBundles.buffArt(data.put("icon", Integer.MAX_VALUE)));
        data.put("icon", BuffIndicator.ARMOR);
        assertThrows(IllegalArgumentException.class, () -> MirrorBundles.buffArt(data.put("text", new JSONObject())));
        assertThrows(IllegalArgumentException.class, () -> MirrorBundles.buffArt(data.put("text", "x".repeat(33))));
        assertThrows(IllegalArgumentException.class, () -> MirrorBundles.buffArt(data.put("text", "3").put("onTurn", "run")));
    }
}
