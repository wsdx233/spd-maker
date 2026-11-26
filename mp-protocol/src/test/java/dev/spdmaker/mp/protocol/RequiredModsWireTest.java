package dev.spdmaker.mp.protocol;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class RequiredModsWireTest {
    private static final String DIGEST = "a".repeat(64);

    @Test public void fullManifestFitsHelloAndRoundTripsBothWays() throws IOException {
        Map<String, String> mods = new LinkedHashMap<>();
        for (int i = 0; i < 64; i++) mods.put(id("mod", i), DIGEST);
        Wire.Hello hello = hello(Wire.VERSION, mods);
        byte[] frame = Wire.encode(hello);
        assertTrue(frame.length > 1024);
        assertTrue(Wire.isBoundedHelloFrame(frame));
        assertEquals(mods, ((Wire.Hello) Wire.decode(frame)).requiredMods);
        Wire.Welcome decoded = (Wire.Welcome) Wire.decode(Wire.encode(new Wire.Welcome(2, "token", mods)));
        assertEquals(mods, decoded.requiredMods);
        assertEquals(2, decoded.playerId);
        assertEquals("token", decoded.resumeToken);
        mods.clear();
        assertEquals(64, hello.requiredMods.size());
        assertThrows(UnsupportedOperationException.class, () -> decoded.requiredMods.clear());
    }

    @Test public void oldHelloRemainsDecodableButCurrentHelloRequiresManifest() throws IOException {
        byte[] old = {1, 31, 1, 'v', 1, 'n', 0, 0};
        Wire.Hello hello = (Wire.Hello) Wire.decode(old);
        assertEquals(31, hello.version);
        assertEquals(Map.of(), hello.requiredMods);
        old[1] = (byte) Wire.VERSION;
        assertThrows(IOException.class, () -> Wire.decode(old));
    }

    @Test public void invalidOversizeAndDuplicateManifestEntriesFail() throws IOException {
        for (String id : List.of("", "Upper", "m.odd", "mód", "x".repeat(65))) {
            assertThrows(IOException.class, () -> Wire.validateRequiredMods(Map.of(id, DIGEST)));
        }
        assertThrows(IOException.class, () -> Wire.validateRequiredMods(Map.of("mod", "a")));
        Map<String, String> oversized = new LinkedHashMap<>();
        for (int i = 0; i < 65; i++) oversized.put("m" + i, DIGEST);
        assertThrows(IOException.class, () -> Wire.validateRequiredMods(oversized));
        byte[] encoded = Wire.encode(hello(Wire.VERSION, Map.of("a", DIGEST, "b", DIGEST)));
        int entrySize = 67;
        byte[] duplicate = encoded.clone();
        duplicate[duplicate.length - entrySize + 1] = duplicate[duplicate.length - 2 * entrySize + 1];
        assertThrows(IOException.class, () -> Wire.decode(duplicate));
        byte[] invalidId = encoded.clone();
        invalidId[invalidId.length - entrySize + 1] = 'A';
        assertThrows(IOException.class, () -> Wire.decode(invalidId));
        byte[] invalidDigest = encoded.clone();
        invalidDigest[invalidDigest.length - 1] = 'g';
        assertThrows(IOException.class, () -> Wire.decode(invalidDigest));
        byte[] tooMany = encoded.clone();
        tooMany[tooMany.length - 2 * entrySize - 1] = 65;
        assertThrows(IOException.class, () -> Wire.decode(tooMany));
        assertThrows(IOException.class, () -> Wire.decode(Arrays.copyOf(encoded, encoded.length - 1)));
    }

    @Test public void longStructuredDiagnosticsKeepSeparateChatAndErrorLimits() throws IOException {
        List<String> missing = new ArrayList<>(), extra = new ArrayList<>();
        for (int i = 0; i < 64; i++) {
            missing.add(id("missing", i));
            extra.add(id("extra", i));
        }
        byte[] frame = Wire.encode(new Wire.ModMismatch(missing, extra, List.of()));
        assertTrue(frame.length > 512);
        Wire.ModMismatch decoded = (Wire.ModMismatch) Wire.decode(frame);
        assertEquals(missing, decoded.missing);
        assertEquals(extra, decoded.extra);
        assertTrue(decoded.changed.isEmpty());
        assertThrows(IOException.class, () -> Wire.encode(new Wire.ModMismatch(List.of("mod"), List.of(), List.of("mod"))));
        assertThrows(IOException.class, () -> Wire.decode(new byte[]{24, 1, 1, 'a', 1, 1, 'a', 0}));
        assertThrows(IOException.class, () -> Wire.encode(new Wire.Error("x".repeat(513))));
        assertThrows(IOException.class, () -> Wire.encode(new Wire.Chat("x".repeat(513))));
        assertEquals(512, ((Wire.Chat) Wire.decode(Wire.encode(new Wire.Chat("x".repeat(512))))).text.length());
    }

    private static Wire.Hello hello(int version, Map<String, String> mods) {
        return new Wire.Hello(version, "g".repeat(128), "n".repeat(96), "r".repeat(128), Wire.MODDED_HERO,
                "h".repeat(128), mods);
    }

    private static String id(String prefix, int index) {
        return prefix + "x".repeat(55) + index;
    }
}
