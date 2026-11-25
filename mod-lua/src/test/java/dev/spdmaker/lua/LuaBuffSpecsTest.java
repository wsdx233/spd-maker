package dev.spdmaker.lua;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.*;

public class LuaBuffSpecsTest {
    private static final String COUNTER = "spd.buff('counter', {kind='counter', type='neutral', stack_mode='stack', "
            + "max_stacks=3, icon='ARMOR', tint=0xabcdef, modifiers={speed_mult=1.5, rooted=true}, "
            + "on_attach=function(ctx,buff) end, on_death=function(ctx,buff,source) return true end})";

    @Test public void structuralFieldsAndLegacySyntax() throws IOException {
        var registration = compile(COUNTER + "\nspd.buff('legacy', 2, 1)");
        assertTrue(registration.sameRegistrations(compile(COUNTER.replace("return true", "return false") + "\nspd.buff('legacy', 2, 1)")));
        assertFalse(registration.sameRegistrations(compile(COUNTER.replace("speed_mult=1.5", "speed_mult=2") + "\nspd.buff('legacy', 2, 1)")));
    }

    @Test public void rejectsInvalidFields() {
        assertThrows(IOException.class, () -> compile("spd.buff('bad', {kind='unknown'})"));
        assertThrows(IOException.class, () -> compile("spd.buff('bad', {max_stacks=0})"));
        assertThrows(IOException.class, () -> compile("spd.buff('bad', {modifiers={speed_mult=0}})"));
        assertThrows(IOException.class, () -> compile("spd.buff('bad', {on_death=true})"));
    }

    @Test public void ignoresUnknownNestedFieldsInTheReloadShape() throws IOException {
        assertTrue(compile("spd.buff('a', {modifiers={}})").sameRegistrations(
                compile("spd.buff('a', {modifiers={invisble=true}})")));
    }

    private static ScriptRuntime.Program compile(String source) throws IOException {
        return ScriptRuntime.compile("buff_test", source.getBytes(StandardCharsets.UTF_8));
    }
}
