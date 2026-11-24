package dev.spdmaker.lua;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class LuaMobSpecsTest {
    private static final String MOB = "spd.mob('old', 8, 2, 0, 1, 2)\n"
            + "spd.mob('wisp', {hp=24, accuracy=10, evasion=3, dr_min=1, dr_max=3, dmg_min=2, dmg_max=5,"
            + "exp=12, max_lvl=20, attack_delay=1.25, speed=1.1, view_distance=9, flying=true,"
            + "base_sprite='vanilla:wraith', tint=0x88ccff, ranged={range=6, vfx='magic_bolt', color=0x88ccff},"
            + "properties={'boss','undead'}, immunities={'vanilla:burning'}, resistances={'vanilla:poison'},"
            + "loot={{id='vanilla:gold',chance=0.25}}, guaranteed_loot={'vanilla:dagger'},"
            + "on_spawn=function(ctx,self) end,on_turn=function(ctx,self) end,on_death=function(ctx,self) end,"
            + "on_attack=function(ctx,self,target) end,on_zap=function(ctx,self,target) end,"
            + "on_damage_taken=function(ctx,self,amount) end,can_attack=function(ctx,self,target) return true end,"
            + "boss_phases={{hp_ratio=0.5,on_enter=function(ctx,self) local phase=2 end}}})\n"
            + "spd.mob_loot('wisp','vanilla:gold',0.2)\n";

    @Test public void enhancedMobAndLegacyRegistrationCoexistAcrossReload() throws IOException {
        ScriptRuntime.Program original = compile(MOB);
        assertTrue(original.sameRegistrations(compile(MOB.replace("return true", "return false").replace("local phase=2", "local phase=3"))));
        assertFalse(original.sameRegistrations(compile(MOB.replace("range=6", "range=7"))));
        assertFalse(original.sameRegistrations(compile(MOB.replace("hp_ratio=0.5", "hp_ratio=0.6"))));
        assertFalse(original.sameRegistrations(compile(MOB.replace("chance=0.25", "chance=0.35"))));
        assertFalse(original.sameRegistrations(compile(MOB.replace("vanilla:gold',0.2", "vanilla:gold',0.3"))));
    }

    @Test public void rejectsInvalidStatsLootAndPhases() {
        assertThrows(IOException.class, () -> compile("spd.mob('x',{dr_min=3,dr_max=2})"));
        assertThrows(IOException.class, () -> compile("spd.mob('x',{ranged={range=0}})"));
        assertThrows(IOException.class, () -> compile("spd.mob('x',{properties={'unknown'}})"));
        assertThrows(IOException.class, () -> compile("spd.mob('x',{loot={{chance=0.25}}})"));
        assertThrows(IOException.class, () -> compile("spd.mob('x',{loot={{id='vanilla:gold',chance=1.1}}})"));
        assertThrows(IOException.class, () -> compile("spd.mob('x',{boss_phases={{hp_ratio=0.5}}})"));
        assertThrows(IOException.class, () -> compile("spd.mob('x',{boss_phases={{hp_ratio=0.5,on_enter=function()end},{hp_ratio=0.5,on_enter=function()end}}})"));
        assertThrows(IOException.class, () -> compile("spd.mob('x',{on_damage_taken=true})"));
    }

    private static ScriptRuntime.Program compile(String source) throws IOException {
        return ScriptRuntime.compile("mob_test", source.getBytes(StandardCharsets.UTF_8));
    }
}
