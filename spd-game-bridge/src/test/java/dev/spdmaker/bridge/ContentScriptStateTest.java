package dev.spdmaker.bridge;

import dev.spdmaker.api.ModState;
import org.junit.Test;

import static org.junit.Assert.*;

public class ContentScriptStateTest {
    @Test public void rejectsOversizeKeysValuesAndNewEntriesWithoutChangingExistingData() {
        ModState state = new ContentScriptState();
        String key = "é".repeat(32);
        state.put(key, "🌟".repeat(64));
        assertEquals("🌟".repeat(64), state.get(key));
        assertThrows(IllegalArgumentException.class, () -> state.put(key + "é", ""));
        assertThrows(IllegalArgumentException.class, () -> state.put(key, "🌟".repeat(65)));
        assertThrows(IllegalArgumentException.class, () -> state.put(key, "\ud800"));
        for (int i = 1; i < ModState.MAX_ENTRIES; i++) state.putInt("k" + i, i);
        assertThrows(IllegalStateException.class, () -> state.put("extra", "1"));
        state.putInt("k1", 123);
        assertEquals(123, state.getInt("k1", -1));
        assertTrue(state.remove(key));
        state.putBool("extra", true);
        assertTrue(state.getBool("extra", false));
        assertEquals(ModState.MAX_ENTRIES, state.keys().size());
    }
}
