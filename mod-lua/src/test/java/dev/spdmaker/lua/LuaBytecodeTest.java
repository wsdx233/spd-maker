package dev.spdmaker.lua;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;
import com.watabou.utils.Bundle;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.Assert.*;

public final class LuaBytecodeTest {
    private static final String ITEM = Item.class.getName();
    private static final String ITEM_TYPE = "L" + ITEM.replace('.', '/') + ";";
    private boolean reflection;

    @Rule public final TemporaryFolder files = new TemporaryFolder();

    @Before public void allowJava() {
        reflection = LuaMods.reflectionEnabled();
        LuaMods.setReflection(true);
    }

    @After public void restoreJavaSetting() { LuaMods.setReflection(reflection); }

    @Test public void weavesOnlyActiveMethodsAndPassesEffectiveArgumentsAndReturns() throws Exception {
        int setter = LuaUniversalHooks.methodId(ITEM, "level", "(I)" + ITEM_TYPE);
        int read = LuaUniversalHooks.methodId(ITEM, "level", "()I");
        int quantity = LuaUniversalHooks.methodId(ITEM, "quantity", "(I)" + ITEM_TYPE);
        int upgraded = LuaUniversalHooks.methodId(ITEM, "visiblyUpgraded", null);
        int status = LuaUniversalHooks.methodId(ITEM, "status", null);
        Item item = new Item();
        item.image = 42;
        item.levelKnown = true;
        ScriptRuntime.Program first = compile("weave_test", String.join("\n",
                "local j, Item = spd.java, '" + ITEM + "'",
                "left = 0; after_cancel = 0",
                "assert(not pcall(spd.hook_method, Item, 'level', {after=function() end}))",
                "setter = spd.hook_method(Item, 'level', '(I)" + ITEM_TYPE + "', {",
                "  before=function(self, ctx, n)",
                "    assert(self.image == 42 and n == 3 and ctx:get(1) == n)",
                "    saved = ctx; ctx:set(1, n+2); assert(ctx:get(1) == 5); left = left+1",
                "  end,",
                "  after=function(self, res, n)",
                "    assert(res == self and n == 5); local replacement = j.new(Item)",
                "    replacement.image = 17; return replacement",
                "  end })",
                "cancel = spd.hook_method(Item, 'quantity', '(I)" + ITEM_TYPE + "',",
                "  function(self, ctx) ctx:cancel(self) end, function() after_cancel = after_cancel+1 end)",
                "spd.hook_method(Item, 'visiblyUpgraded', {after=function(self, n) return n+4 end})"));
        ScriptRuntime.Program next = compile("weave_test", "spd.hook_method('" + ITEM
                + "', 'status', {after=function(self, original) assert(original == nil); return 'new hook' end})");
        try {
            assertFalse(LuaUniversalHooks.ACTIVE[setter]);
            assertFalse(LuaUniversalHooks.ACTIVE[status]);
            assertSame(item, item.level(3));
            assertEquals(3, item.visiblyUpgraded());
            assertNull(item.status());
            first.publish();
            assertTrue(LuaUniversalHooks.ACTIVE[setter]);
            assertFalse("the other overload stays inactive", LuaUniversalHooks.ACTIVE[read]);
            assertEquals(17, item.level(3).image);
            assertEquals(5, item.level());
            assertEquals(9, item.visiblyUpgraded());
            assertSame(item, item.quantity(9));
            assertEquals(1, item.quantity());
            eval(first, "assert(left == 1 and after_cancel == 0); assert(not pcall(function() saved:get(1) end)); "
                    + "other = spd.hook_method('" + ITEM + "', 'visiblyUpgraded', {after=function(_, n) return n*2 end}); "
                    + "setter:close(); setter:close()");
            assertFalse(LuaUniversalHooks.ACTIVE[setter]);
            assertSame(item, item.level(6));
            assertEquals(20, item.visiblyUpgraded());
            eval(first, "other:close()");
            assertTrue(LuaUniversalHooks.ACTIVE[upgraded]);
            assertEquals(10, item.visiblyUpgraded());

            first.retire();
            assertFalse(LuaUniversalHooks.ACTIVE[quantity]);
            assertFalse(LuaUniversalHooks.ACTIVE[upgraded]);
            assertEquals(6, item.visiblyUpgraded());
            next.publish();
            assertTrue(LuaUniversalHooks.ACTIVE[status]);
            assertEquals("new hook", item.status());
            eval(next, "h = spd.hook_method('" + ITEM + "', 'status', {after=function(_, s) "
                    + "assert(s == 'new hook'); return nil end})");
            assertNull("an explicit nil replaces a Java reference result", item.status());
            eval(next, "h:close()");
            assertEquals("new hook", item.status());
        } finally {
            next.retire();
            first.retire();
        }
        assertFalse(LuaUniversalHooks.ACTIVE[status]);
        assertNull(item.status());
    }

    @Test public void restoresAndRelinksProxiesWithoutReplacingLiveInstances() throws Exception {
        ScriptRuntime.Program first = compile("bytecode_class", classes("old", 7));
        ScriptRuntime.Program next = compile("bytecode_class", classes("new", 19));
        try {
            first.publish();
            Item item = (Item) LuaProxyRuntime.newItem("bytecode_class:knife");
            Item other = (Item) LuaProxyRuntime.newItem("bytecode_class:other");
            assertNotNull(item);
            assertNotNull(other);
            assertFalse("IDs sharing a generated Item class must not stack", item.isSimilar(other));
            assertTrue(item.isSimilar(item.virtual()));
            assertEquals(List.of("DROP", "THROW", "old"), item.actions(null));
            assertFalse(item.isUpgradable());
            assertEquals("old:4", item.status());
            eval(first, "local j = spd.java; local root = 'com.shatteredpixel.shatteredpixeldungeon.'; "
                    + "holder = j.import('" + LuaBytecodeTest.class.getName() + "'); "
                    + "holder.mob = mob.new(); holder.buff = buff:new(); "
                    + "assert(j.instanceof(holder.mob, root .. 'actors.mobs.Mob')); "
                    + "assert(j.instanceof(holder.buff, root .. 'actors.buffs.Buff'))");
            assertTrue(mob.heroShouldInteract());
            assertEquals(BuffIndicator.NONE + 7, buff.icon());
            Bundle saved = new Bundle();
            saved.put("item", item);
            saved.put("mob", mob);
            saved.put("buff", buff);
            Bundle decoded = roundTrip(saved);
            Item restored = (Item) decoded.get("item");
            Mob restoredMob = (Mob) decoded.get("mob");
            Buff restoredBuff = (Buff) decoded.get("buff");
            assertEquals("bytecode_class:knife", LuaProxyRuntime.classId(restored));
            assertEquals("bytecode_class:mob", LuaProxyRuntime.classId(restoredMob));
            assertEquals("bytecode_class:buff", LuaProxyRuntime.classId(restoredBuff));
            assertEquals("old:4", restored.status());
            assertTrue(restoredMob.heroShouldInteract());
            assertEquals(BuffIndicator.NONE + 7, restoredBuff.icon());

            first.retire();
            assertTrue(item.isUpgradable());
            assertNull(item.status());
            assertFalse(mob.heroShouldInteract());
            assertEquals(BuffIndicator.NONE, buff.icon());
            // A save made while the mod is absent must not discard its class ID or state.
            Bundle inactive = new Bundle();
            inactive.put("item", restored);
            next.publish();
            assertEquals("new:4", item.status());
            assertEquals("new:4", restored.status());
            assertEquals("new:4", ((Item) roundTrip(inactive).get("item")).status());
            assertEquals(List.of("DROP", "THROW", "new"), item.actions(null));
            assertEquals(BuffIndicator.NONE + 19, buff.icon());
            assertEquals(BuffIndicator.NONE + 19, restoredBuff.icon());
        } finally {
            first.retire();
            next.retire();
            mob = null;
            buff = null;
        }
    }

    @Test public void restoresArmorCreatedByLuaAndTheNativeItemFactory() throws Exception {
        ScriptRuntime.Program program = compile("armor_class", String.join("\n",
                "armor = spd.class('armor', 'Armor', {status=function(self) return 'tier ' .. self.tier end})"));
        try {
            program.publish();
            Item item = (Item) LuaProxyRuntime.newItem("armor_class:armor");
            assertTrue(item instanceof Armor);
            assertEquals("tier 1", item.status());
            eval(program, "local value = armor.new(4); assert(value.tier == 4); "
                    + "local copy = value:duplicate(); assert(copy.tier == 4 and copy:status() == 'tier 4')");
            ((Armor) item).tier = 3;
            Bundle saved = new Bundle();
            saved.put("item", item);
            Armor restored = (Armor) roundTrip(saved).get("item");
            assertEquals(3, restored.tier);
            assertEquals("tier 3", restored.status());
        } finally {
            program.retire();
        }
    }

    @Test public void requiresExplicitClientOptInAndNeverActivatesOnAuthorityOrMirror() throws Exception {
        String code = "spd.hook_method('" + ITEM + "', 'status', {after=function() return 'client' end})";
        Path pack = files.newFolder().toPath();
        Files.writeString(pack.resolve("main.lua"), code);
        Path metadata = pack.resolve("spd.mod.json");
        String manifest = "{\"id\":\"client_test\",\"version\":\"1.0.0\",\"environment\":\"%s\","
                + "\"platform\":\"universal\",\"lua_entry\":\"main.lua\",\"multiplayer_safe\":true}";
        Files.writeString(metadata, String.format(manifest, "both"));
        assertThrows(IOException.class, () -> LuaPack.directory(pack.toFile(), "android"));
        Files.writeString(metadata, String.format(manifest, "client"));
        ScriptRuntime.Program unsafe = compile("unsafe_test", code.replace("'client'", "'local'"));
        ScriptRuntime.Program safe = ScriptRuntime.compile(LuaPack.directory(pack.toFile(), "android"));
        Item item = new Item();
        try {
            safe.publish();
            unsafe.publish();
            assertEquals("local", item.status());
            try (LuaMods.ClientRoom ignored = LuaMods.beginClientRoom()) {
                assertEquals("client", item.status());
                eval(safe, "assert(spd.java.new('" + ITEM + "'):status() == 'client')");
                LuaMods.setRoomScopes(() -> true, () -> false, () -> false);
                assertNull(item.status());
                LuaMods.setRoomScopes(() -> false, () -> true, () -> false);
                assertNull(item.status());
            } finally {
                LuaMods.setRoomScopes(() -> false, () -> false, () -> false);
            }
            assertEquals("local", item.status());
        } finally {
            unsafe.retire();
            safe.retire();
        }
        assertNull(item.status());
    }

    public static Mob mob;
    public static Buff buff;

    private static String classes(String revision, int icon) {
        return String.join("\n",
                "spd.class('knife', 'Item', {",
                "  __init=function(self) spd.class_state(self):put('charge', 4) end,",
                "  status=function(self) return '" + revision + ":' .. spd.class_state(self):get('charge') end,",
                "  actions=function(self, super, hero) local list = super(hero); list:add('" + revision + "'); return list end,",
                "  isUpgradable=function(self, super) return not super() end })",
                "spd.class('other', 'Item', {})",
                "mob = spd.class('mob', 'Mob', { heroShouldInteract=function(self, super) return not super() end })",
                "buff = spd.class('buff', 'Buff', { icon=function(self, super) return super()+" + icon + " end })");
    }

    static ScriptRuntime.Program compile(String id, String source) throws IOException {
        return ScriptRuntime.compile(id, source.getBytes(StandardCharsets.UTF_8));
    }

    static void eval(ScriptRuntime.Program program, String source) throws Exception {
        JSONObject result = program.evaluate(source, null);
        assertTrue(result.toString(), result.getBoolean("ok"));
    }

    static Bundle roundTrip(Bundle bundle) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertTrue(Bundle.write(bundle, bytes, false));
        return Bundle.read(new ByteArrayInputStream(bytes.toByteArray()));
    }
}
