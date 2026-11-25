package dev.spdmaker.api.runtime;

import java.util.Map;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class ModDependenciesTest {
    @Test public void ordersDependenciesBeforeConsumersAndKeepsUnrelatedMods() throws Exception {
        ModDependencies.Order order = ModDependencies.order(Map.of(
                "a_consumer", entry("1.0.0", Map.of("z_library", "2.1.*", "spd_api", "=1.0.0")),
                "z_library", entry("2.1.3", Map.of()),
                "bad", entry("0.0.1", Map.of("missing", "*")),
                "bad_consumer", entry("1.0.0", Map.of("bad", "*"))), Map.of("spd_api", "1.0.0"));
        assertEquals(java.util.List.of("z_library", "a_consumer"), order.ids);
        assertEquals(java.util.Set.of("bad", "bad_consumer"), order.errors.keySet());
        assertTrue(order.errors.get("bad").getMessage().contains("missing"));
    }

    @Test public void rejectsCyclesAndVersionMismatch() throws Exception {
        ModDependencies.Order order = ModDependencies.order(Map.of(
                "a", entry("1", Map.of("b", "*")), "b", entry("1", Map.of("a", "*")),
                "new_api", entry("1", Map.of("spd_api", "2.*"))), Map.of("spd_api", "1.0.0"));
        assertTrue(order.ids.isEmpty());
        assertEquals(java.util.Set.of("a", "b", "new_api"), order.errors.keySet());
        assertThrows(java.io.IOException.class, () -> ModDependencies.read(new JSONObject("{\"depends\":{\"../invalid\":\"*\"}}")));
    }

    private static ModDependencies.Entry entry(String version, Map<String, String> dependencies) {
        return new ModDependencies.Entry() {
            @Override public String version() { return version; }
            @Override public Map<String, String> dependencies() { return dependencies; }
        };
    }
}
