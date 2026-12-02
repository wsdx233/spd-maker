package dev.spdmaker.mp.client;

import com.shatteredpixel.shatteredpixeldungeon.messages.Languages;
import dev.spdmaker.api.Names;
import dev.spdmaker.mp.discovery.ServerListing;
import dev.spdmaker.mp.discovery.ServerPublisher;
import org.junit.After;
import org.junit.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

import static org.junit.Assert.*;

public final class RoomMessagesTest {
    @After public void resetLang() {
        HudText.testLanguage = null;
    }

    @Test public void translatesPromptsNoticesAndErrorsInChinese() {
        HudText.testLanguage = Languages.CHI_SMPL;
        assertEquals("房间", RoomMessages.sender(0, "Room"));
        assertEquals("Alice", RoomMessages.sender(1, "Alice"));
        assertEquals("复活 Bob？", RoomMessages.promptTitle("Revive Bob?"));
        assertEquals("复活该队友需要 2 回合。", RoomMessages.promptBody("Reviving this teammate takes 2 turns."));
        assertArrayEquals(new String[]{"复活", "取消"}, RoomMessages.promptOptions(List.of("Revive", "Cancel")));
        assertEquals("选择要赠送给 Bob 的物品", RoomMessages.promptTitle("Choose an item to give to Bob"));
        assertEquals("Alice 将 2 × 治疗药水 赠送给了 Bob。", RoomMessages.notice("Alice gave 2 × 治疗药水 to Bob."));
        assertEquals("队友的背包空间不足，无法接收此礼物", RoomMessages.notice("That teammate's backpack has no room for this gift"));
        assertArrayEquals(new String[]{"接受", "拒绝"}, RoomMessages.promptOptions(List.of("Accept", "Decline")));
        assertEquals("Bob 被 Alice 复活了。", RoomMessages.notice("Bob was revived by Alice."));
        assertEquals("Alice 请求队伍稍等一下。", RoomMessages.notice("Alice asked the party to wait."));
        assertEquals("队伍下到了第 3 层。", RoomMessages.notice("The party descended to floor 3."));
        assertEquals("队伍下到了第 14 层（支线 1）。", RoomMessages.notice("The party descended to floor 14 (branch 1)."));
        assertEquals("只有房主可以开始冒险", RoomMessages.notice("Only the room leader can start"));
        assertEquals("该操作已不可用", RoomMessages.notice("That action is no longer available"));
        assertEquals("正在跟随 Alice。", RoomMessages.notice("Following Alice."));
        assertEquals("无法找到通往该队友的路径", RoomMessages.notice("There is no path to that teammate"));
        assertEquals("Alice 离开了，其角色已空出等待接替。", RoomMessages.notice("Alice left the hero vacant."));
        assertEquals("Alice 重新加入了冒险。", RoomMessages.notice("Alice rejoined the expedition."));
        assertEquals("Bob 接替了 Alice 的角色。", RoomMessages.notice("Bob took over Alice's hero."));
        assertEquals("该角色已不可用", RoomMessages.notice("That hero is no longer available"));
        assertEquals("房主已保存多人存档。", RoomMessages.notice("The host saved the expedition."));
        assertEquals("当前启用的必需 Lua 模组与该存档不匹配", RoomMessages.notice("Required Lua mods do not match this save"));
        assertEquals("自定义消息", RoomMessages.notice("自定义消息"));
    }

    @Test public void preservesEnglishMessagesInEnglish() {
        HudText.testLanguage = Languages.ENGLISH;
        assertEquals("Room", RoomMessages.sender(0, "Room"));
        assertEquals("Revive Bob?", RoomMessages.promptTitle("Revive Bob?"));
        assertEquals("Reviving this teammate takes 2 turns.", RoomMessages.promptBody("Reviving this teammate takes 2 turns."));
        assertEquals("Bob was revived by Alice.", RoomMessages.notice("Bob was revived by Alice."));
        assertEquals("Only the room leader can start", RoomMessages.notice("Only the room leader can start"));
    }

    @Test public void messageBundlesUseValidLowercaseContentKeys() throws Exception {
        Properties en = loadBundle("/dev/spdmaker/mp/messages/room.properties");
        Properties zh = loadBundle("/dev/spdmaker/mp/messages/room_zh_CN.properties");
        assertEquals("English and Chinese message keys must match", en.stringPropertyNames(), zh.stringPropertyNames());
        for (String key : en.stringPropertyNames()) {
            assertTrue("Invalid ModContext message key: " + key, Names.isContentKey(key));
        }
        for (ServerListing.NatHint hint : ServerListing.NatHint.values()) {
            assertTrue("Missing route key for " + hint, en.containsKey("route_" + hint.name().toLowerCase(Locale.ROOT)));
        }
        for (ServerPublisher.State state : ServerPublisher.State.values()) {
            assertTrue("Missing public status key for " + state, en.containsKey("public_" + state.name().toLowerCase(Locale.ROOT)));
        }
        assertTrue(en.containsKey("verify_cached"));
        assertTrue(en.containsKey("verify_unverified"));
        assertTrue(en.containsKey("verify_signed"));
        assertTrue(en.containsKey("verify_verified"));
    }

    private static Properties loadBundle(String path) throws Exception {
        Properties props = new Properties();
        try (InputStream raw = RoomMessagesTest.class.getResourceAsStream(path)) {
            assertNotNull("Missing message bundle " + path, raw);
            try (InputStreamReader in = new InputStreamReader(raw, StandardCharsets.UTF_8)) {
                props.load(in);
            }
        }
        return props;
    }
}
