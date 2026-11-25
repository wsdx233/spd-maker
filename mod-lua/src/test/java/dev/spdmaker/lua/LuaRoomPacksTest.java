package dev.spdmaker.lua;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class LuaRoomPacksTest {
    @Rule public TemporaryFolder files = new TemporaryFolder();

    @Test public void snapshotsArtFromEachLocallyDeclaredItemKind() throws IOException {
        String[] kinds = {"weapon", "missile", "armor", "potion", "scroll", "artifact", "wand", "ring",
                "food", "runestone", "spell", "trinket", "item"};
        StringBuilder lua = new StringBuilder("spd.weapon('legacy', 1, 'item.png')\n"
                + "spd.plant('sprout', {plant_texture='sprites/plant.png', seed_texture='seed.png'})\n"
                + "spd.item('item.png', {texture='seed.png'})\n"
                + "spd.item('no_art', {})\n");
        for (String kind : kinds) lua.append("spd.").append(kind).append("('").append(kind)
                .append("', {texture='item.png'})\n");
        String manifest = "{\"id\":\"art\",\"version\":\"1.0.0\",\"platform\":\"universal\","
                + "\"environment\":\"both\",\"lua_entry\":\"main.lua\"}";
        byte[] localArchive = archive(Map.of("spd.mod.json", manifest.getBytes(StandardCharsets.UTF_8),
                "main.lua", lua.toString().getBytes(StandardCharsets.UTF_8),
                "item.png", png(7, 11), "seed.png", png(11, 7), "sprites/plant.png", png(16, 16),
                "icons/talent.png", png(16, 16), "floors/tiles.png", png(256, 256), "floors/water.png", png(32, 32),
                "audio/hit.wav", new byte[]{1}));
        // Only the host loads this locally installed script. The client gets its presentation snapshot.
        File installed = files.newFile("art.zip");
        Files.write(installed.toPath(), localArchive);
        LuaPack pack = LuaPack.archive(installed, "pc");
        ScriptRuntime.Program program = ScriptRuntime.compile(pack);
        Map<String, byte[]> received = LuaRoomPacks.receive("art",
                LuaRoomPacks.pack("art", program.roomItems(pack), pack.roomAssets()));
        byte[] item = received.get(LuaRoomPacks.assetKey("art:item.png"));
        byte[] seed = received.get(LuaRoomPacks.assetKey("art:seed.png"));
        for (String kind : kinds) assertSame(kind, item, received.get("art:" + kind));
        assertSame(item, received.get("art:legacy"));
        assertSame(seed, received.get("art:sprout"));
        assertSame(seed, received.get("art:item.png"));
        assertFalse(received.containsKey("art:no_art"));
        assertFalse(received.containsKey(LuaRoomPacks.assetKey("art:audio/hit.wav")));
        assertEquals(kinds.length + 3 + 6, received.size());
    }

    @Test public void transmitsOnlyDeflatedPngsAndAnIndexWithSharedAliases() throws IOException {
        byte[] sprite = png(7, 11), seed = png(11, 7);
        String spritePath = LuaRoomPacks.assetKey("art:icons/item.png");
        String seedPath = LuaRoomPacks.assetKey("art:seed.png");
        Map<String, byte[]> items = Map.of("art:weapon", sprite, "art:armor", sprite, "art:seed.png", sprite,
                "art:plant", seed);
        byte[] packed = LuaRoomPacks.pack("art", items, Map.of(spritePath, sprite, seedPath, seed));
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(packed))) {
            for (String expected : new String[]{"index", "png/0.png", "png/1.png"}) {
                ZipEntry entry = zip.getNextEntry();
                assertEquals(expected, entry.getName());
                assertEquals(ZipEntry.DEFLATED, entry.getMethod());
                zip.closeEntry();
            }
            assertNull(zip.getNextEntry());
        }
        Map<String, byte[]> received = LuaRoomPacks.receive("art", packed);
        assertEquals(6, received.size());
        assertArrayEquals(sprite, received.get(spritePath));
        assertArrayEquals(seed, received.get(seedPath));
        assertSame(received.get(spritePath), received.get("art:weapon"));
        assertSame(received.get(spritePath), received.get("art:armor"));
        assertSame(received.get(spritePath), received.get("art:seed.png"));
        assertSame(received.get(seedPath), received.get("art:plant"));
    }

    @Test public void rejectsOriginalLuaArchivesAndUnexpectedEntries() throws IOException {
        byte[] script = "return 'not room data'".getBytes(StandardCharsets.UTF_8);
        byte[] oldArchive = archive(Map.of("spd.mod.json", "{}".getBytes(StandardCharsets.UTF_8), "main.lua", script));
        assertThrows(IOException.class, () -> LuaRoomPacks.receive("art", oldArchive));
        Map<String, byte[]> extra = new LinkedHashMap<>();
        extra.put("index", index("art", "art:blade", 33, 0));
        extra.put("main.lua", script);
        byte[] unexpected = archive(extra);
        assertThrows(IOException.class, () -> LuaRoomPacks.receive("art", unexpected));
    }

    @Test public void checksPackOwnershipAndAssetPaths() throws IOException {
        byte[] png = png(1, 1);
        assertThrows(IOException.class, () -> LuaRoomPacks.pack("art", Map.of("other:item", png), Map.of()));
        for (String path : new String[]{"other:seed.png", "art:a/../seed.png", "art:script.lua"}) {
            assertThrows(IOException.class, () -> LuaRoomPacks.pack("art", Map.of(), Map.of(LuaRoomPacks.assetKey(path), png)));
        }
        byte[] pack = LuaRoomPacks.pack("art", Map.of("art:blade", png), Map.of());
        assertThrows(IOException.class, () -> LuaRoomPacks.receive("other", pack));
        byte[] crossNamespace = withIndex(index("art", "other:blade", png.length, 0), png);
        assertThrows(IOException.class, () -> LuaRoomPacks.receive("art", crossNamespace));
        byte[] danglingLink = withIndex(index("art", "art:blade", png.length, 1), png);
        assertThrows(IOException.class, () -> LuaRoomPacks.receive("art", danglingLink));
    }

    @Test public void acceptsJavaWeaponTexturesWithoutAllowingGenericAssetsInTheirChannel() throws IOException {
        byte[] png = png(7, 11);
        String channel = LuaRoomPacks.WEAPON_TEXTURES;
        byte[] packed = LuaRoomPacks.pack(channel, Map.of("java:blade", png, "other:axe", png), Map.of());
        Map<String, byte[]> received = LuaRoomPacks.receive(channel, packed);
        assertArrayEquals(png, received.get("java:blade"));
        assertSame(received.get("java:blade"), received.get("other:axe"));
        assertThrows(IOException.class, () -> LuaRoomPacks.pack(channel, Map.of(),
                Map.of(LuaRoomPacks.assetKey("java:blade.png"), png)));
        byte[] truncated = Arrays.copyOf(packed, packed.length - 1);
        assertThrows(IOException.class, () -> LuaRoomPacks.receive(channel, truncated));
    }

    @Test public void boundsPixelsAcrossPacksAndCountsAliasedImageOnlyOnce() throws IOException {
        LuaRoomPacks.Budget budget = new LuaRoomPacks.Budget();
        for (String id : new String[]{"one", "two", "three", "four"}) {
            byte[] png = png(4096, 4096);
            byte[] pack = LuaRoomPacks.pack(id, Map.of(id + ":sprite", png, id + ":alias", png), Map.of());
            LuaRoomPacks.receive(id, pack, budget);
        }
        byte[] extra = LuaRoomPacks.pack("five", Map.of(), Map.of(LuaRoomPacks.assetKey("five:dot.png"), png(1, 1)));
        assertTrue(assertThrows(IOException.class, () -> LuaRoomPacks.receive("five", extra, budget))
                .getMessage().contains("pixel budget"));
    }

    @Test public void boundsItemAliasesAcrossPacks() throws IOException {
        LuaRoomPacks.Budget budget = new LuaRoomPacks.Budget();
        byte[] oneImage = png(1, 1);
        Map<String, byte[]> aliases = new LinkedHashMap<>();
        for (int i = 0; i < LuaRoomPacks.MAX_ITEM_TEXTURES; i++) aliases.put("art:sprite" + i, oneImage);
        LuaRoomPacks.receive("art", LuaRoomPacks.pack("art", aliases, Map.of()), budget);
        byte[] extra = LuaRoomPacks.pack("other", Map.of("other:small", oneImage), Map.of());
        assertTrue(assertThrows(IOException.class, () -> LuaRoomPacks.receive("other", extra, budget))
                .getMessage().contains("count budget"));
    }

    @Test public void boundsUniqueImagesAcrossPacks() throws IOException {
        LuaRoomPacks.Budget budget = new LuaRoomPacks.Budget();
        Map<String, byte[]> assets = new LinkedHashMap<>();
        for (int i = 0; i < 2048; i++) assets.put("art:sprite" + i + ".png", png(1, 1));
        LuaRoomPacks.receive("art", LuaRoomPacks.pack("art", Map.of(), assets), budget);
        String channel = LuaRoomPacks.WEAPON_TEXTURES;
        byte[] weapon = LuaRoomPacks.pack(channel, Map.of("java:blade", png(1, 1)), Map.of());
        assertTrue(assertThrows(IOException.class, () -> LuaRoomPacks.receive(channel, weapon, budget))
                .getMessage().contains("count budget"));
    }

    @Test public void boundsExpandedBytesAcrossPacksBeforeReadingAnOversizedImage() throws IOException {
        LuaRoomPacks.Budget budget = new LuaRoomPacks.Budget();
        byte[] oneMiB = Arrays.copyOf(png(1, 1), 1024 * 1024);
        LuaRoomPacks.receive("first", LuaRoomPacks.pack("first", Map.of("first:image", oneMiB), Map.of()), budget);
        // The size declaration alone must fail: the room cannot allocate this image even if the ZIP body is tiny.
        int nextSize = 63 * 1024 * 1024;
        byte[] png = png(1, 1);
        byte[] oversized = withIndex(index("second", "second:image", nextSize, 0), png);
        assertTrue(assertThrows(IOException.class, () -> LuaRoomPacks.receive("second", oversized, budget))
                .getMessage().contains("expanded byte budget"));
        byte[] tooMuchData = withIndex(index("second", "second:image", png.length, 0), Arrays.copyOf(png, 100));
        assertTrue(assertThrows(IOException.class, () -> LuaRoomPacks.receive("second", tooMuchData, budget))
                .getMessage().contains("length mismatch"));
    }

    private static byte[] index(String id, String item, int length, int ordinal) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream index = new DataOutputStream(bytes)) {
            index.writeUTF(id);
            index.writeShort(1);
            index.writeInt(length);
            index.writeShort(1);
            index.writeUTF(item);
            index.writeShort(ordinal);
            index.writeShort(0);
        }
        return bytes.toByteArray();
    }

    private static byte[] withIndex(byte[] index, byte[] png) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("index", index);
        entries.put("png/0.png", png);
        return archive(entries);
    }

    private static byte[] archive(Map<String, byte[]> files) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, byte[]> file : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(file.getKey()));
                zip.write(file.getValue());
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    // The transport checks dimensions from the header; full decoding belongs to the render thread.
    private static byte[] png(int width, int height) {
        return ByteBuffer.allocate(33).putLong(0x89504e470d0a1a0aL).putInt(13).putInt(0x49484452)
                .putInt(width).putInt(height).array();
    }
}
