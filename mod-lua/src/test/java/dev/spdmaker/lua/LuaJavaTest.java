package dev.spdmaker.lua;

import dev.spdmaker.api.Perf;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.squiddev.cobalt.Constants.NONE;

public class LuaJavaTest {
    private static final String FIXTURE = "dev.spdmaker.lua.LuaJavaTest$Fixture";
    private static final String CALLBACK = "dev.spdmaker.lua.LuaJavaTest$Callback";

    @Test public void accessesDeclaredMembersAndUnlistedObjects() throws IOException {
        try {
            LuaMods.setDevelopment(true);
            LuaMods.setReflection(true);
            compile(String.join("\n",
                    "local j = spd.java",
                    "local c = j.find_class('" + FIXTURE + "')",
                    "assert(j.get_field(c, 'label') == 'initial')",
                    "local v = j.new_instance(c, 'hello')",
                    "j.set_field(v, 'counter', 7)",
                    "assert(j.get_field(v, 'counter') == 7 and j.call(v, 'count') == 7)",
                    "assert(j.call(v, 'text') == 'hello')",
                    "assert(j.call(j.call(v, 'getClass'), 'getName') == '" + FIXTURE + "')",
                    "local unlisted = j.call(v, 'array')",
                    "assert(type(unlisted) == 'userdata' and j.call(v, 'read', unlisted) == 'hello')",
                    "local list = j.call(j.find_class('java.util.Collections'), 'singletonList', unlisted)",
                    "assert(type(list) == 'userdata' and j.call(list, 'size') == 1)",
                    "local items = j.new_instance(j.find_class('java.util.ArrayList'))",
                    "assert(j.call(items, 'add', 'text') and j.call(items, 'get', 0) == 'text')",
                    "assert(j.call(j.call(items, 'iterator'), 'next') == 'text')",
                    "assert(j.call(items, 'remove', 0) == 'text' and j.call(items, 'isEmpty'))"));
        } finally {
            LuaMods.setReflection(false);
            LuaMods.setDevelopment(false);
        }
    }

    @Test public void bindsFieldsAndOverloadsAndChecksJavaTypes() throws IOException {
        try {
            LuaMods.setDevelopment(true);
            LuaMods.setReflection(true);
            compile(String.join("\n",
                    "local j = spd.java",
                    "local C = j.import('" + FIXTURE + "')",
                    "assert(C == j.find_class('" + FIXTURE + "') and C.label == 'initial')",
                    "local v = j.new(C, 'hello')",
                    "assert(j.instanceof(v, C) and j.instanceof(v, 'java.lang.Object'))",
                    "assert(not j.instanceof(v, 'java.lang.String') and not j.instanceof(nil, C))",
                    "assert(v:getClass():getName() == '" + FIXTURE + "')",
                    "v.counter = 12; assert(v.counter == 12 and v:count() == 12)",
                    "assert(v.text == 'hello' and j.call(v, 'text') == 'hello')",
                    "assert(v:pick(12) == 'int' and v:pick(1.25) == 'double')",
                    "assert(v:pick(2147483648) == 'long' and v:nullable(nil) == 'string')",
                    "assert(C.echo('ok') == 'ok' and C:echo('ok') == 'ok')",
                    "assert(v.missing == nil and not pcall(function() v.missing = 1 end))",
                    "assert(not pcall(function() v.counter = 1.5 end))",
                    "assert(not pcall(function() v.counter = 2147483648 end))",
                    "assert(not pcall(function() v.counter = nil end))",
                    "v.letter = '中'; assert(v.letter == '中')",
                    "assert(not pcall(function() v.letter = 'ab' end))",
                    "v.wide = j.import('java.lang.Long').MAX_VALUE",
                    "assert(type(v.wide) == 'userdata' and tostring(v.wide) == '9223372036854775807')",
                    "assert(v:longText(v.wide) == '9223372036854775807')",
                    "assert(v:longText(j.import('java.lang.Long').MIN_VALUE) == '-9223372036854775808')",
                    "assert(v:longText(9007199254740991) == '9007199254740991')",
                    "assert(not pcall(function() return v:longText(9007199254740992) end))",
                    "assert(not pcall(function() return v:longText(0/0) end))",
                    "assert(v:read({'table'}) == 'table' and v:sum({3, 4}) == 7)",
                    "assert(not pcall(function() return v:sum({[2]=4}) end))",
                    "assert(not pcall(function() return v:sum({3, flag=true}) end))",
                    "assert(not pcall(function() return v:sum({'3'}) end))",
                    "local a = v:array(); assert(#a == 1 and a.length == 1 and a[1] == 'hello')",
                    "a[1] = 'updated'; assert(v:read(a) == 'updated')",
                    "assert(not pcall(function() return a[0] end))",
                    "a[1] = nil; assert(a[1] == nil and v:read(a) == nil)",
                    "assert(getmetatable(v) == 'Java reference' and not pcall(setmetatable, v, {}))",
                    "local list = j.import('java.util.Collections').singletonList(v)",
                    "assert(list:size() == 1 and list:iterator():next() == v)"));
        } finally {
            LuaMods.setReflection(false);
            LuaMods.setDevelopment(false);
        }
    }

    @Test public void dispatchesFunctionsAndMethodTablesAndInertsRetainedCallbacks() throws Exception {
        String scene = Perf.scene();
        boolean multiplayer = Perf.isMultiplayer();
        LuaSandbox sandbox = null;
        try {
            LuaMods.setDevelopment(true);
            LuaMods.setReflection(true);
            sandbox = sandbox("java_test");
            run(sandbox, String.join("\n",
                    "local j, C = java, java.import('" + FIXTURE + "')",
                    "local I = j.import('" + CALLBACK + "')",
                    "local p",
                    "p = j.proxy(I, function(self, method, arg)",
                    "    assert(self == p and rawequal(self, p))",
                    "    local state = j.ext(self)",
                    "    if method == 'record' then state.text = arg; return end",
                    "    if method == 'wide' then return arg end",
                    "    if method == 'count' then return #(state.text or '') end",
                    "    if method == 'label' then return arg end",
                    "    if method == 'values' then return {1, 2} end",
                    "    if method == 'flag' then return true end",
                    "end)",
                    "C.saved = p",
                    "assert(j.instanceof(p, I) and p:record('before') == nil and p:count() == 6)",
                    "local q",
                    "q = j.proxy(I, { count = function(self) assert(self == q); return 17 end,",
                    "    label = function(self, letter) assert(self == q and letter == 'x'); return 'y' end })",
                    "assert(q:count() == 17 and q:label('x') == 'y' and q:flag() == false)",
                    "local bad = j.proxy(I, { count = function() return nil end,",
                    "    record = function() return false end, values = function() return {'wrong'} end })",
                    "assert(not pcall(function() return bad:count() end))",
                    "assert(not pcall(function() bad:record('x') end))",
                    "assert(not pcall(function() return bad:values() end))",
                    "saved_method = p.count; saved_field = C; saved_import = j.import"));
            Callback callback = Fixture.saved;
            assertNotNull(callback);
            assertEquals(Long.MAX_VALUE, callback.wide(Long.MAX_VALUE));
            assertEquals(Long.MIN_VALUE, callback.wide(Long.MIN_VALUE));
            assertEquals('中', callback.label('中'));
            assertTrue(callback.flag());
            assertEquals(2, callback.values()[1]);
            assertTrue(callback.equals(callback));
            assertEquals(System.identityHashCode(callback), callback.hashCode());

            Perf.publishScene("GameScene", true);
            assertEquals(0, callback.count());
            callback.record("ignored");
            assertJavaBlocked(sandbox);

            Perf.publishScene("GameScene", false);
            LuaMods.setReflection(false);
            assertFalse(callback.flag());
            callback.record("ignored");
            assertJavaBlocked(sandbox);

            LuaMods.setReflection(true);
            assertEquals(6, callback.count());
            callback.record("after");
            assertEquals(5, callback.count());
            sandbox.retire();
            assertEquals(0, callback.count());
            callback.record("ignored after retire");
        } finally {
            if (sandbox != null) sandbox.retire();
            Fixture.saved = null;
            Perf.publishScene(scene, multiplayer);
            LuaMods.setReflection(false);
            LuaMods.setDevelopment(false);
        }
    }

    @Test public void sharesExtensionsOnlyByIdentityWithinAMod() throws Exception {
        LuaSandbox first = null;
        LuaSandbox second = null;
        LuaSandbox replacement = null;
        try {
            LuaMods.setDevelopment(true);
            LuaMods.setReflection(true);
            String setup = "local j = java; local C = j.import('" + FIXTURE + "'); "
                    + "local a, b = C.shared(), C.shared(); local c = j.new(C, 'shared'); ";
            first = sandbox("java_test");
            run(first, setup + "assert(a == b and rawequal(a,b) and a ~= c); "
                    + "local keys = {[a] = 1}; assert(keys[b] == 1 and keys[c] == nil); "
                    + "j.ext(a).tag = 42; assert(j.ext(b).tag == 42 and j.ext(c).tag == nil)");
            second = sandbox("java_test_other");
            run(second, setup + "assert(j.ext(b).tag == nil); j.ext(b).tag = 99");
            first.env.rawset("java", LuaJava.library(first));
            run(first, setup + "assert(j.ext(a).tag == 42)");
            first.retire();
            first = null;
            run(second, setup + "assert(j.ext(a).tag == 99)");
            replacement = sandbox("java_test");
            run(replacement, setup + "assert(j.ext(a).tag == nil)");
        } finally {
            if (first != null) first.retire();
            if (second != null) second.retire();
            if (replacement != null) replacement.retire();
            LuaMods.setReflection(false);
            LuaMods.setDevelopment(false);
        }
    }

    @Test public void adaptsGameCallbacksAndKeepsUnimplementedSuperMethods() throws Exception {
        boolean reflection = LuaMods.reflectionEnabled();
        ScriptRuntime.Program program = null;
        try {
            LuaMods.setReflection(true);
            program = compile(String.join("\n",
                    "local j = spd.java; local root = 'com.shatteredpixel.shatteredpixeldungeon.'",
                    "local calls = 0",
                    "local callback = j.proxy('com.watabou.utils.Callback', function(_, name)",
                    "    assert(name == 'call'); calls = calls + 1 end)",
                    "callback:call(); assert(calls == 1)",
                    "local selector = root .. 'windows.WndBag$ItemSelector'",
                    "local accepted",
                    "local p = j.proxy(selector, {textPrompt=function() return 'select' end,",
                    "    itemSelectable=function(_, item) return item ~= nil and item:isUpgradable() end,",
                    "    onSelect=function(_, item) accepted = item end})",
                    "local item = j.new(root .. 'items.Item')",
                    "assert(j.instanceof(p, selector) and p:textPrompt() == 'select' and p:preferredBag() == nil)",
                    "assert(p:itemSelectable(item) and not p:itemSelectable(nil))",
                    "p:onSelect(item); assert(accepted == item)",
                    "assert(not pcall(j.proxy, selector, {textPrompt=function() return '' end}))"));
        } finally {
            if (program != null) program.retire();
            LuaMods.setReflection(reflection);
        }
    }

    private static void assertJavaBlocked(LuaSandbox sandbox) throws Exception {
        run(sandbox, String.join("\n",
                "assert(not pcall(saved_import, 'java.lang.Object'))",
                "assert(not pcall(saved_method))",
                "assert(not pcall(function() return saved_field.label end))",
                "assert(not pcall(function() saved_field.label = 'bad' end))",
                "assert(not pcall(tostring, saved_field))"));
    }

    @Test public void keepsTheOptInAndMultiplayerGuards() throws IOException {
        String guarded = "assert(not pcall(spd.java.find_class, 'java.util.List')); "
                + "assert(not pcall(spd.java.import, 'java.util.List')); "
                + "assert(not pcall(spd.java.new, 'java.util.ArrayList')); "
                + "assert(not pcall(spd.java.proxy, 'java.lang.Runnable', function() end))";
        String scene = Perf.scene();
        boolean multiplayer = Perf.isMultiplayer();
        try {
            LuaMods.setDevelopment(true);
            LuaMods.setReflection(false);
            compile(guarded);
            LuaMods.setReflection(true);
            Perf.publishScene("GameScene", true);
            compile(guarded);
        } finally {
            Perf.publishScene(scene, multiplayer);
            LuaMods.setReflection(false);
            LuaMods.setDevelopment(false);
        }
    }

    private static ScriptRuntime.Program compile(String script) throws IOException {
        return ScriptRuntime.compile("java_test", script.getBytes(StandardCharsets.UTF_8));
    }

    private static LuaSandbox sandbox(String id) throws Exception {
        LuaSandbox sandbox = new LuaSandbox(id);
        sandbox.env.rawset("java", LuaJava.library(sandbox));
        return sandbox;
    }

    private static void run(LuaSandbox sandbox, String script) throws Exception {
        sandbox.run(sandbox.load("java_test", script.getBytes(StandardCharsets.UTF_8)), NONE, LuaSandbox.ENTRY_TIMEOUT_MS);
    }

    public interface Callback {
        void record(String text);
        long wide(long value);
        int count();
        char label(char letter);
        int[] values();
        boolean flag();
    }

    private static class Base {
        private int counter = 1;
        protected int count() { return counter; }
    }

    private static final class Fixture extends Base {
        private static final String label = "initial";
        private static final Fixture SHARED = new Fixture("shared");
        private static Callback saved;
        private char letter;
        private long wide;
        private final String text;

        private Fixture(String text) { this.text = text; }
        private String text() { return text; }
        Object array() { return new String[]{text}; }
        private String read(String[] values) { return values[0]; }
        private int sum(int[] values) { return values[0] + values[1]; }
        private String longText(long number) { return Long.toString(number); }
        private String pick(int ignored) { return "int"; }
        private String pick(long ignored) { return "long"; }
        private String pick(double ignored) { return "double"; }
        private String nullable(Object ignored) { return "object"; }
        private String nullable(String ignored) { return "string"; }
        private static String echo(String text) { return text; }
        private static Fixture shared() { return SHARED; }

        @Override public boolean equals(Object other) { throw new AssertionError("Java equality must not run"); }
        @Override public int hashCode() { throw new AssertionError("Java hashing must not run"); }
    }
}
