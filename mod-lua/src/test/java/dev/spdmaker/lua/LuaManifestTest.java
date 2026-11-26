package dev.spdmaker.lua;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.*;

public class LuaManifestTest {
    @Test public void parsesAllExplicitModesAndKeepsUndeclaredDistinct() throws IOException {
        assertNull(manifest("both", "").multiplayer);
        assertEquals(LuaMultiplayerMode.CLIENT_ONLY, manifest("both", ",\"multiplayer\":\"client_only\"").multiplayer);
        assertEquals(LuaMultiplayerMode.HOST_ONLY, manifest("client", ",\"multiplayer\":\"host_only\"").multiplayer);
        assertEquals(LuaMultiplayerMode.BOTH_REQUIRED, manifest("both", ",\"multiplayer\":\"both_required\"").multiplayer);
        assertEquals(LuaMultiplayerMode.UNSUPPORTED, manifest("both", ",\"multiplayer\":\"unsupported\"").multiplayer);
    }

    @Test public void legacyTrueOptsInOnlyOnClientAndMustAgreeWithExplicitMode() throws IOException {
        LuaPack.Manifest legacy = manifest("client", ",\"multiplayer_safe\":true");
        assertEquals(LuaMultiplayerMode.CLIENT_ONLY, legacy.multiplayer);
        assertTrue(legacy.same(manifest("client", ",\"multiplayer_safe\":true,\"multiplayer\":\"client_only\"")));
        assertNull(manifest("both", ",\"multiplayer_safe\":false").multiplayer);
        assertEquals(LuaMultiplayerMode.BOTH_REQUIRED,
                manifest("both", ",\"multiplayer_safe\":false,\"multiplayer\":\"both_required\"").multiplayer);
        invalid("both", ",\"multiplayer_safe\":true", "environment=client");
        invalid("client", ",\"multiplayer_safe\":true,\"multiplayer\":\"host_only\"", "conflicts");
    }

    @Test public void rejectsInvalidTypesAndUnknownModesWithModId() {
        for (String value : new String[]{"true", "null", "42", "{}", "[]"}) {
            invalid("client", ",\"multiplayer\":" + value, "multiplayer must be a string");
        }
        for (String value : new String[]{"\"true\"", "null", "1", "{}", "[]"}) {
            invalid("client", ",\"multiplayer_safe\":" + value, "multiplayer_safe must be a boolean");
        }
        invalid("client", ",\"multiplayer\":\"HOST_ONLY\"", "Unknown multiplayer mode");
    }

    @Test public void changingOnlyTheModeChangesLiveManifestEquality() throws IOException {
        LuaPack.Manifest host = manifest("both", ",\"multiplayer\":\"host_only\"");
        assertTrue(host.same(manifest("both", ",\"multiplayer\":\"host_only\"")));
        assertFalse(host.same(manifest("both", ",\"multiplayer\":\"both_required\"")));
        assertFalse(manifest("both", "").same(manifest("both", ",\"multiplayer\":\"unsupported\"")));
    }

    private static LuaPack.Manifest manifest(String side, String extra) throws IOException {
        String json = "{\"id\":\"test_pack\",\"version\":\"1\",\"platform\":\"universal\",\"environment\":\"" + side
                + "\",\"lua_entry\":\"main.lua\"" + extra + '}';
        return LuaPack.Manifest.read(json.getBytes(StandardCharsets.UTF_8), "pc");
    }

    private static void invalid(String side, String extra, String reason) {
        IOException failure = assertThrows(IOException.class, () -> manifest(side, extra));
        assertTrue(failure.getMessage(), failure.getMessage().contains(reason));
        assertTrue(failure.getMessage(), failure.getMessage().contains("test_pack"));
    }
}
