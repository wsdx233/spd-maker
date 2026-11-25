package dev.spdmaker.lua;

import dev.spdmaker.api.runtime.ModDiagnostics;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.*;

public class LuaConsumableSpecsTest {
    private static final String ALL = "spd.potion('tonic', {style='both', identified=false, exotic_id='double', "
            + "on_drink=function(ctx,hero,item) end, on_shatter=function(ctx,cell,item) end})\n"
            + "spd.scroll('paper', {targeting='item', item_filter=function(item) return true end, "
            + "runestone_id='stone', on_target_item=function(ctx,hero,target,item) end})\n"
            + "spd.food('snack', {hunger_value=90, eat_time=2, on_eat=function(ctx,hero,item) end})\n"
            + "spd.runestone('stone', {on_activate=function(ctx,hero,target,item) end})\n"
            + "spd.spell('magic', {targeting='self', alchemy_energy=7})\n"
            + "spd.item('tool', {actions={'READ_INSCRIPTION'}, default_action='READ_INSCRIPTION', stackable=true})\n";

    @Test public void sixKindsHaveDurableDeclarationsAndReplaceableCallbacks() throws IOException {
        ScriptRuntime.Program original = compile(ALL);
        assertTrue(original.sameRegistrations(compile(ALL.replace("return true", "return false"))));
        assertTrue(original.sameRegistrations(compile(ALL.replace("{on_activate=", "{targeting='cell', on_activate="))));
        assertTrue(original.sameRegistrations(compile(ALL.replace("exotic_id='double'", "exotic_id='consumable_test:double'"))));
        assertFalse(original.sameRegistrations(compile(ALL.replace("hunger_value=90", "hunger_value=95"))));
        assertFalse(original.sameRegistrations(compile(ALL.replace("targeting='self'", "targeting='cell'"))));
        assertFalse(original.sameRegistrations(compile(ALL.replace("runestone_id='stone'", "runestone_id='other'"))));
    }

    @Test public void rejectsMistypedOptionsAndUnsafeActions() {
        assertThrows(IOException.class, () -> compile("spd.potion('p', {style='poison'})"));
        assertThrows(IOException.class, () -> compile("spd.food('f', {eat_time=-1})"));
        assertThrows(IOException.class, () -> compile("spd.scroll('s', {item_filter=true})"));
        assertThrows(IOException.class, () -> compile("spd.spell('s', {item_filter=function() return true end})"));
        assertThrows(IOException.class, () -> compile("spd.item('i', {actions={'DROP'}})"));
        assertThrows(IOException.class, () -> compile("spd.item('i', {actions={'read','READ'}})"));
        assertThrows(IOException.class, () -> compile("spd.item('i', {default_action='read'})"));
    }

    @Test public void warnsOnUnknownFieldsWithoutChangingRegistration() throws IOException {
        ScriptRuntime.Program original = compile("spd.runestone('r', {})");
        ScriptRuntime.Program extended = compile("spd.runestone('r', {on_activte=function() end})");
        assertTrue(original.sameRegistrations(extended));
        assertTrue(ModDiagnostics.since(0).stream().anyMatch(entry ->
                entry.message.startsWith("Warning: consumable_test ") && entry.message.contains("on_activte")));
    }

    private static ScriptRuntime.Program compile(String source) throws IOException {
        return ScriptRuntime.compile("consumable_test", source.getBytes(StandardCharsets.UTF_8));
    }
}
