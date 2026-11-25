package dev.spdmaker.lua;

import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ResourceSource;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.*;

public class LuaProgressSpecsTest {
    private static final String MOD = "progress_test";
    private static final String DECLARATIONS = "spd.challenge('night', { name='Night', desc='No light', icon='night.png' })\n"
            + "spd.badge('dawn', { name='Dawn', desc='Survive the night', icon='dawn.png', tier=2 })";

    @Test public void registersNamedDefinitionsAndTracksIconResources() throws IOException {
        var program = compile(DECLARATIONS);
        assertEquals(Set.of("night.png", "dawn.png"), program.requiredResources());
        ResourceSource resources = path -> null;
        LuaTestRegistry.install(MOD, program::register, resources);
        try {
            assertEquals("Night", ModRuntime.challenge(MOD + ":night").name);
            assertEquals("No light", ModRuntime.challenge(MOD + ":night").desc);
            assertEquals("night.png", ModRuntime.challenge(MOD + ":night").icon);
            assertEquals("Dawn", ModRuntime.badge(MOD + ":dawn").name);
            assertEquals(2, ModRuntime.badge(MOD + ":dawn").tier);
        } finally {
            ModRuntime.replaceMods(Map.of(MOD, resources), List.of());
        }
    }

    @Test public void rejectsInvalidDefinitionsAndTracksStructuralChanges() throws IOException {
        assertFalse(compile(DECLARATIONS).sameRegistrations(compile(DECLARATIONS.replace("tier=2", "tier=3"))));
        assertTrue(compile("spd.badge('x', {})").sameRegistrations(compile("spd.badge('x', {unknown=true})")));
        for (String declaration : List.of("challenge('x', { tier=1, name=false })", "challenge('x', { name=' ' })",
                "badge('x', { tier=0 })", "badge('x', { tier=1.5 })", "badge('x', { icon='badge.jpg' })",
                "challenge('x', { icon='../challenge.png' })")) {
            assertThrows(declaration, IOException.class, () -> compile("spd." + declaration));
        }
    }

    private static ScriptRuntime.Program compile(String source) throws IOException {
        return ScriptRuntime.compile(MOD, source.getBytes(StandardCharsets.UTF_8));
    }
}
