package dev.spdmaker.mp.client;

import org.junit.Test;

import java.util.regex.Pattern;

import static org.junit.Assert.*;

public final class RoomPrefsTest {
    @Test public void defaultNameUsesPrefixAndFourRandomDigits() {
        Pattern zh = Pattern.compile("^玩家\\d{4}$");
        Pattern en = Pattern.compile("^Player\\d{4}$");
        for (int i = 0; i < 32; i++) {
            assertTrue(zh.matcher(RoomPrefs.defaultName("玩家")).matches());
            assertTrue(en.matcher(RoomPrefs.defaultName("Player")).matches());
        }
    }

    @Test public void safeWhenGdxAppIsUnavailable() {
        String generated = RoomPrefs.loadOrCreateName("玩家");
        assertTrue(generated.matches("^玩家\\d{4}$"));
        assertEquals(0, RoomPrefs.loadHero());
        RoomPrefs.saveName("Tester");
        RoomPrefs.saveHero(2);
    }
}
