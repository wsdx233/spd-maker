package dev.spdmaker.lua;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class LuaEquipmentSpecsTest {
    private static ScriptRuntime.Program compile(String script) throws IOException {
        return ScriptRuntime.compile("equipment_test", script.getBytes(StandardCharsets.UTF_8));
    }

    @Test public void acceptsNativeLegacyAndDeclarativeEquipmentTogether() throws IOException {
        compile("spd.weapon('old', 2, 'old.png')\n"
                + "spd.weapon('new', {tier=3, min_dmg=4, max_dmg=9, min_per_lvl=1, max_per_lvl=2, "
                + "duelist_ability={charge=2,time=1,prompt='Choose'}, custom_actions={'FLASH'}, "
                + "on_duelist_ability=function(ctx, hero, cell, item) end})\n"
                + "spd.missile('dart', {tier=2, quantity_range={2,4}, stick_to_enemy=false, durability=12})\n"
                + "spd.armor('mail', {tier=3, min_dr=2, max_dr=6, dr_per_lvl=1, custom_actions={{key='POLISH',targeting='item'}}})\n"
                + "spd.artifact('hourglass', {charge_cap={base=4,per_lvl=1}, charge_rate=.3, cooldown=2, "
                + "active_action={key='ACTIVATE',cost=2,time=1}, targeting='cell', on_activate=function(ctx,hero,item,cell) end})\n"
                + "spd.wand('rod', {initial_charges=3, max_charges=8, collision_flags='stop_solid', zap_color=0x12ab67})\n"
                + "spd.ring('band', {identified=true, stat_modifiers={strength=2, wand_charge=.4, speed=.1}})\n"
                + "spd.trinket('coin', {level_cap=5, upgrade_energy={base=3, per_lvl=2}})");
    }

    @Test public void rejectsNestedTyposInvalidRangesAndDuplicateActions() {
        invalid("spd.artifact('a', {charge_cap={base=5,per_level=2}})", "per_level");
        invalid("spd.missile('m', {quantity_range={5,2}})", "quantity_range.max");
        invalid("spd.ring('r', {stat_modifiers={unknown=2}})", "Unknown ring stat");
        invalid("spd.weapon('w', {custom_actions={'TEST','TEST'}})", "duplicate action");
        invalid("spd.wand('w', {initial_charges=8,max_charges=3})", "Invalid wand charges");
    }

    private static void invalid(String script, String message) {
        IOException failure = assertThrows(IOException.class, () -> compile(script));
        assertTrue(failure.getMessage(), failure.getMessage().contains(message));
    }
}
