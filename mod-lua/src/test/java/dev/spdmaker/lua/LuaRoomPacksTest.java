package dev.spdmaker.lua;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class LuaRoomPacksTest {
    @Test public void exposesEveryItemKindAndKeepsAssetPathsInTheirOwnNamespace() throws IOException {
        String[] kinds = {"weapon", "missile", "armor", "potion", "scroll", "artifact", "wand", "ring",
                "food", "runestone", "spell", "trinket", "item"};
        StringBuilder lua = new StringBuilder("spd.weapon('legacy', 1, 'item.png')\n"
                + "spd.plant('sprout', {plant_texture='sprites/plant.png', seed_texture='seed.png'})\n"
                + "spd.item('item.png', {texture='seed.png'})\n"
                + "spd.item('no_art', {})\n");
        for (String kind : kinds) lua.append("spd.").append(kind).append("('").append(kind)
                .append("', {texture='item.png'})\n");
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("item.png", pngHeader(7, 11));
        entries.put("seed.png", pngHeader(11, 7));
        entries.put("sprites/plant.png", pngHeader(16, 16));
        entries.put("icons/talent.png", pngHeader(16, 16));
        entries.put("floors/tiles.png", pngHeader(256, 256));
        entries.put("floors/water.png", pngHeader(32, 32));
        entries.put("audio/hit.wav", new byte[]{1});

        Map<String, byte[]> textures = LuaRoomPacks.receive("art", archive(lua.toString(), entries));
        byte[] item = textures.get(LuaRoomPacks.assetKey("art:item.png"));
        byte[] seed = textures.get(LuaRoomPacks.assetKey("art:seed.png"));
        assertArrayEquals(entries.get("item.png"), item);
        assertArrayEquals(entries.get("seed.png"), seed);
        for (String kind : kinds) assertSame(kind, item, textures.get("art:" + kind));
        assertSame(item, textures.get("art:legacy"));
        assertSame(seed, textures.get("art:sprout"));
        assertSame(seed, textures.get("art:item.png"));
        assertFalse(textures.containsKey("art:no_art"));
        for (String path : entries.keySet()) {
            if (path.endsWith(".png")) assertArrayEquals(entries.get(path), textures.get(LuaRoomPacks.assetKey("art:" + path)));
        }
        assertEquals(kinds.length + 3 + 6, textures.size());
    }

    @Test public void enforcesBudgetsForGenericPngsAndItemAliases() throws IOException {
        Map<String, byte[]> pixelHeavy = new LinkedHashMap<>();
        pixelHeavy.put("full.png", pngHeader(2048, 2048));
        pixelHeavy.put("extra.png", pngHeader(1, 1));
        byte[] pixelArchive = archive("", pixelHeavy);
        assertTrue(assertThrows(IOException.class, () -> LuaRoomPacks.receive("art", pixelArchive))
                .getMessage().contains("pixel budget"));

        byte[] aliasArchive = archive("for i=1," + (LuaRoomPacks.MAX_ITEM_TEXTURES + 1)
                + " do spd.item('entry'..i, {texture='one.png'}) end", Map.of("one.png", pngHeader(1, 1)));
        assertTrue(assertThrows(IOException.class, () -> LuaRoomPacks.receive("art", aliasArchive))
                .getMessage().contains("room item textures"));
    }

    @Test public void acceptsLegacyWeaponRecordsButNotGenericKeysInTheirChannel() throws IOException {
        byte[] png = pngHeader(7, 11);
        Map<String, byte[]> received = LuaRoomPacks.receive(LuaRoomPacks.WEAPON_TEXTURES, legacyRecord("java:blade", png));
        assertEquals(1, received.size());
        assertArrayEquals(png, received.get("java:blade"));
        byte[] prefixed = legacyRecord(LuaRoomPacks.assetKey("java:blade.png"), png);
        assertThrows(IOException.class, () -> LuaRoomPacks.receive(LuaRoomPacks.WEAPON_TEXTURES, prefixed));
    }

    private static byte[] archive(String lua, Map<String, byte[]> files) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            put(zip, "spd.mod.json", ("{\"id\":\"art\",\"version\":\"1.0.0\",\"platform\":\"universal\","
                    + "\"environment\":\"both\",\"lua_entry\":\"main.lua\"}").getBytes(StandardCharsets.UTF_8));
            put(zip, "main.lua", lua.getBytes(StandardCharsets.UTF_8));
            for (Map.Entry<String, byte[]> file : files.entrySet()) put(zip, file.getKey(), file.getValue());
        }
        return bytes.toByteArray();
    }

    private static void put(ZipOutputStream zip, String path, byte[] body) throws IOException {
        CRC32 crc = new CRC32();
        crc.update(body);
        ZipEntry entry = new ZipEntry(path);
        entry.setMethod(ZipEntry.STORED);
        entry.setSize(body.length);
        entry.setCrc(crc.getValue());
        zip.putNextEntry(entry);
        zip.write(body);
        zip.closeEntry();
    }

    // The transport checks dimensions from the header; full decoding belongs to the render thread.
    private static byte[] pngHeader(int width, int height) {
        return ByteBuffer.allocate(33).putLong(0x89504e470d0a1a0aL).putInt(13).putInt(0x49484452)
                .putInt(width).putInt(height).array();
    }

    private static byte[] legacyRecord(String id, byte[] png) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeUTF(id);
            output.writeInt(png.length);
            output.write(png);
        }
        return bytes.toByteArray();
    }
}
