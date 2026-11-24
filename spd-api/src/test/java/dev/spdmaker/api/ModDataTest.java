package dev.spdmaker.api;

import org.junit.Test;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.*;

public class ModDataTest {
    @Test public void typedDataDoesNotLeakAcrossNamespaces() {
        Map<String, String> raw = new LinkedHashMap<>();
        ModData storage = new ModData() {
            @Override public String get(String key) { return raw.get(key); }
            @Override public void put(String key, String value) { raw.put(key, value); }
            @Override public boolean remove(String key) { return raw.remove(key) != null; }
            @Override public Set<String> keys() { return raw.keySet(); }
        };
        ModData left = storage.scoped("alpha"), right = storage.scoped("beta");
        left.putInt("visits", 4);
        assertEquals(6, left.inc("visits", 2));
        assertEquals(0, right.getInt("visits", 0));
        right.putBool("visits", true);
        assertEquals("6", raw.get("alpha:visits"));
        assertTrue(right.getBool("visits", false));
        left.put("corrupt", "NaN");
        assertEquals(2.5f, left.getFloat("corrupt", 2.5f), 0f);
        assertEquals(Set.of("visits", "corrupt"), left.keys());
        assertThrows(IllegalArgumentException.class, () -> left.remove("beta:visits"));
        left.putInt("visits", Integer.MAX_VALUE);
        assertThrows(ArithmeticException.class, () -> left.inc("visits", 1));
        assertEquals(Integer.MAX_VALUE, left.getInt("visits", 0));
        assertTrue(left.remove("visits"));
        assertTrue(right.getBool("visits", false));
    }
}
