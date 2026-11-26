package dev.spdmaker.lua;

import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.*;

public final class LuaMultiplayerPolicyTest {
    private static final String ITEM = Item.class.getName();
    @Rule public final TemporaryFolder files = new TemporaryFolder();

    @Test public void hostOnlyAllowsFormalRegistrationsWhileClientOnlyAllowsMessagesAndOverlays() throws Exception {
        ScriptRuntime.Program hostItem = pack("host_only", "spd.item('custom', {})\nspd.mob_loot('vanilla:rat', 'vanilla:potion_healing', 0.5)");
        ScriptRuntime.Program clientOverlay = pack("client_only",
                "spd.messages('en', 'lang/en.properties')\nspd.overlay('sprites/hero.png', 'textures/hero.png')",
                true);
        try {
            assertNotNull(hostItem);
            assertNotNull(clientOverlay);
        } finally {
            hostItem.retire();
            clientOverlay.retire();
        }
        IOException clientRegistry = assertThrows(IOException.class, () -> pack("client_only", "spd.item('custom', {})"));
        assertTrue(clientRegistry.getMessage(), clientRegistry.getMessage().contains("shared gameplay registry"));
        for (String mode : new String[]{"client_only", "host_only"}) {
            IOException proxy = assertThrows(IOException.class, () -> pack(mode, "spd.class('custom', 'Mob', {})"));
            assertTrue(proxy.getMessage(), proxy.getMessage().contains("cannot synchronize spd.class"));
        }
    }

    @Test public void hostHooksRunOnlyInTheAuthorityAndNeverInMirrorDecoding() throws Exception {
        ScriptRuntime.Program host = pack("host_only", "spd.hook_method('" + ITEM
                + "', 'status', {after=function() return 'authority' end})");
        ScriptRuntime.Program matched = pack("both_required", "spd.hook_method('" + ITEM
                + "', 'isUpgradable', {after=function() return false end})");
        try {
            host.publish();
            matched.publish();
            Item item = new Item();
            try (LuaMods.RoomShare share = LuaMods.shareForRoom(); LuaMods.ClientRoom client = LuaMods.beginClientRoom()) {
                assertNull(item.status());
                assertTrue(item.isUpgradable());
                LuaMods.setRoomScopes(() -> true, () -> false, () -> false);
                assertEquals("authority", item.status());
                assertFalse(item.isUpgradable());
                LuaMods.setRoomScopes(() -> false, () -> true, () -> false);
                assertNull(item.status());
                assertTrue(item.isUpgradable());
            }
        } finally {
            LuaMods.setRoomScopes(() -> false, () -> false, () -> false);
            host.retire();
            matched.retire();
        }
    }

    private ScriptRuntime.Program pack(String mode, String script) throws IOException {
        return pack(mode, script, false);
    }

    private ScriptRuntime.Program pack(String mode, String script, boolean withAssets) throws IOException {
        Path dir = files.newFolder().toPath();
        Files.writeString(dir.resolve("spd.mod.json"), "{\"id\":\"mp_policy\",\"version\":\"1\",\"platform\":\"universal\","
                + "\"environment\":\"client\",\"lua_entry\":\"main.lua\",\"multiplayer\":\"" + mode + "\"}");
        Files.writeString(dir.resolve("main.lua"), script);
        if (withAssets) {
            Files.createDirectories(dir.resolve("lang"));
            Files.writeString(dir.resolve("lang/en.properties"), "k=v\n");
            Files.createDirectories(dir.resolve("textures"));
            // Minimal valid 1x1 PNG header/content for LuaPack resource validation.
            Files.write(dir.resolve("textures/hero.png"), new byte[]{
                    (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                    0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
                    0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
                    0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, (byte) 0xC4, (byte) 0x89,
                    0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41, 0x54,
                    0x78, (byte) 0x9C, 0x63, 0x00, 0x01, 0x00, 0x00, 0x05, 0x00, 0x01,
                    0x0D, 0x0A, 0x2D, (byte) 0xB4,
                    0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
                    (byte) 0xAE, 0x42, 0x60, (byte) 0x82
            });
        }
        return ScriptRuntime.compile(LuaPack.directory(dir.toFile(), "pc"));
    }
}
