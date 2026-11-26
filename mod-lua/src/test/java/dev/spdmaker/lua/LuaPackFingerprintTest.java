package dev.spdmaker.lua;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.*;

public class LuaPackFingerprintTest {
    private static final String RESOURCE = "art/café.bin";
    private static final String MANIFEST = "{\"id\":\"fingerprint\",\"version\":\"1\",\"environment\":\"both\","
            + "\"platform\":\"universal\",\"lua_entry\":\"main.lua\",\"multiplayer\":\"both_required\"}";

    @Rule public TemporaryFolder files = new TemporaryFolder();

    @Test public void ignoresZipOrderTimestampsAndCompression() throws IOException {
        Path root = directory();
        Path stored = files.newFile("stored.zip").toPath();
        Path deflated = files.newFile("deflated.zip").toPath();
        zip(stored, root, ZipEntry.STORED, 1_600_000_000_000L, LuaPack.MANIFEST, "main.lua", RESOURCE);
        zip(deflated, root, ZipEntry.DEFLATED, 1_700_000_000_000L, RESOURCE, "main.lua", LuaPack.MANIFEST);
        String expected = snapshot(root).contentSha256();
        assertTrue(expected.matches("[a-f0-9]{64}"));
        assertEquals(expected, LuaPack.archive(stored.toFile(), "pc").contentSha256());
        assertEquals(expected, LuaPack.archive(deflated.toFile(), "pc").contentSha256());
    }

    @Test public void fingerprintsRawManifestScriptAndResourceBytesFromTheSnapshot() throws IOException {
        Path root = directory();
        LuaPack original = snapshot(root);
        String expected = snapshot(root).contentSha256();
        for (Map.Entry<String, byte[]> change : mutations().entrySet()) {
            Path path = root.resolve(change.getKey());
            byte[] previous = Files.readAllBytes(path);
            Files.write(path, change.getValue());
            LuaPack modified = snapshot(root);
            // A pure formatting edit to JSON still changes the fingerprint.
            assertTrue(original.manifest.same(modified.manifest));
            assertNotEquals(change.getKey(), expected, modified.contentSha256());
            assertEquals(expected, original.contentSha256());
            Files.write(path, previous);
        }
    }

    @Test public void framesTheBoundaryBetweenPathAndFileData() throws IOException {
        Path root = directory();
        Files.writeString(root.resolve("extra"), "pathbytes");
        String expected = snapshot(root).contentSha256();
        Files.delete(root.resolve("extra"));
        Files.writeString(root.resolve("extrapath"), "bytes");
        assertNotEquals(expected, snapshot(root).contentSha256());
    }

    private Path directory() throws IOException {
        Path root = files.newFolder().toPath();
        Files.writeString(root.resolve(LuaPack.MANIFEST), MANIFEST);
        Files.writeString(root.resolve("main.lua"), "return 1");
        Files.createDirectory(root.resolve("art"));
        Files.write(root.resolve(RESOURCE), new byte[]{0, (byte) 0xff, 3});
        return root;
    }

    private static LuaPack snapshot(Path root) throws IOException {
        return LuaPack.directory(root.toFile(), "pc");
    }

    private static Map<String, byte[]> mutations() {
        Map<String, byte[]> mutations = new LinkedHashMap<>();
        mutations.put(LuaPack.MANIFEST, (MANIFEST + '\n').getBytes(StandardCharsets.UTF_8));
        mutations.put("main.lua", "return 2".getBytes(StandardCharsets.UTF_8));
        mutations.put(RESOURCE, new byte[]{0, (byte) 0xfe, 3});
        return mutations;
    }

    private static void zip(Path file, Path root, int method, long time, String... paths) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            for (String path : paths) {
                byte[] bytes = Files.readAllBytes(root.resolve(path));
                ZipEntry entry = new ZipEntry(path);
                entry.setTime(time);
                entry.setMethod(method);
                if (method == ZipEntry.STORED) {
                    CRC32 crc = new CRC32();
                    crc.update(bytes);
                    entry.setSize(bytes.length);
                    entry.setCrc(crc.getValue());
                }
                zip.putNextEntry(entry);
                zip.write(bytes);
                zip.closeEntry();
            }
        }
    }
}
