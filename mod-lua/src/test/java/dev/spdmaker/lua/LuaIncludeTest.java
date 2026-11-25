package dev.spdmaker.lua;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.*;

public class LuaIncludeTest {
    @Rule public TemporaryFolder files = new TemporaryFolder();

    @Test public void nestedIncludesUseImmutablePackBytesAndSameGlobals() throws IOException {
        Path root = pack("local a,b = spd.include('scripts/details.lua')\nassert(a == 'weapon' and b == 7)\n"
                + "spd.weapon(a, 1, 'weapon.png')\nspd.weapon_damage(a, function(base) return base + b end)");
        write(root, "scripts/details.lua", "spd.include('scripts/setup.lua')\nreturn name, 7");
        write(root, "scripts/setup.lua", "assert(io == nil and os == nil and loadfile == nil and dofile == nil and package == nil)\n"
                + "assert(type(load) == 'function' and type(require) == 'function' and type(coroutine) == 'table')\nname = 'weapon'");
        LuaPack snapshot = LuaPack.directory(root.toFile(), "pc");
        write(root, "scripts/setup.lua", "error('filesystem must not be read')");
        byte[] copy = snapshot.script("scripts/setup.lua");
        copy[0] = 0;
        ScriptRuntime.Program program = ScriptRuntime.compile(snapshot);
        assertEquals(17, program.damage("weapon", "weapon", 10, new LinkedHashMap<>()));
    }

    @Test public void rejectsInvalidPathsCyclesAndNonTextSources() throws IOException {
        for (String path : new String[]{"../safe.lua", "/safe.lua", "./safe.lua", "scripts//safe.lua", "C:/safe.lua", "scripts\\\\safe.lua"}) {
            invalid(pack("spd.include('" + path + "')"), "invalid resource path");
        }
        invalid(pack("spd.include('spd.mod.json')"), "must end in .lua");
        invalid(pack("spd.include('missing.lua')"), "Missing Lua resource");
        invalid(pack("spd.include('main.lua')"), "cyclic Lua include");
        Path cycle = pack("spd.include('a.lua')");
        write(cycle, "a.lua", "spd.include('b.lua')");
        write(cycle, "b.lua", "return spd.include('a.lua')");
        invalid(cycle, "cyclic Lua include");
        Path badBytes = pack("spd.include('bad.lua')");
        Files.write(badBytes.resolve("bad.lua"), new byte[]{(byte) 0xff});
        invalid(badBytes, "not valid UTF-8");
        Files.write(badBytes.resolve("bad.lua"), new byte[]{(byte) 0xef, (byte) 0xbb, (byte) 0xbf, 0x1b, 'L', 'u', 'a'});
        invalid(badBytes, "binary Lua");
        IOException unpacked = assertThrows(IOException.class, () -> compile("spd.include('main.lua')"));
        assertTrue(unpacked.getMessage(), unpacked.getMessage().contains("requires a Lua pack"));
    }

    @Test public void permitsLargeScriptsButCapsTotalUniqueSourceAndDeclarations() throws IOException {
        String main = "spd.include('part.lua')\n";
        Path root = pack(main + main);
        write(root, "part.lua", padding(300_000));
        ScriptRuntime.compile(LuaPack.directory(root.toFile(), "pc"));
        write(root, "part.lua", padding(LuaSandbox.SOURCE_BYTES - 2 * main.length() + 1));
        invalid(root, "total Lua source exceeds 16 MiB");

        write(root, "main.lua", "for i=1,65534 do spd.on('game_init', function() end) end\n" + main);
        write(root, "part.lua", "spd.on('scene_created',function() end)");
        ScriptRuntime.compile(LuaPack.directory(root.toFile(), "pc"));
        write(root, "part.lua", "spd.on('scene_created',function() end) spd.on('game_init',function() end)");
        invalid(root, "too many spd declarations");
    }

    @Test public void declarationsRemainEntryOnlyAndStateHasTheNewCapacity() throws IOException {
        Path root = pack("spd.weapon('blade', 1, 'blade.png')\n"
                + "local include = spd.include; spd.weapon_damage('blade', function() return include('part.lua') end)");
        write(root, "part.lua", "return 6");
        ScriptRuntime.Program cached = ScriptRuntime.compile(LuaPack.directory(root.toFile(), "pc"));
        IOException denied = assertThrows(IOException.class, () -> cached.damage("weapon", "blade", 2, new LinkedHashMap<>()));
        assertTrue(denied.getMessage(), denied.getMessage().contains("only allowed in the entry script"));

        ScriptRuntime.Program p = compile("spd.buff('a',1,1)\nspd.buff_damage('a',function(base,s) "
                + "for i=1,1024 do s['key'..i]=i end; if base > 0 then s.extra = true end; return base end)");
        Map<String, String> state = new LinkedHashMap<>();
        assertEquals(0, p.damage("buff", "a", 0, state));
        assertEquals(1024, state.size());
        assertEquals("1024", state.get("key1024"));
        IOException limit = assertThrows(IOException.class, () -> p.damage("buff", "a", 1, state));
        assertTrue(limit.getMessage(), limit.getMessage().contains("state exceeds 1024 entries"));
        assertEquals(1024, state.size());
        assertFalse(state.containsKey("extra"));
    }

    @Test public void requireCachesPackModulesAcrossEntryAndCallbacks() throws IOException {
        Path root = pack(String.join("\n",
                "local mod = require('lib.counter')",
                "assert(mod == require('lib/counter.lua'))",
                "assert(require('no_return') == true and require('no_return.lua') == true and n == 1)",
                "assert(require('disabled') == false and require('disabled') == false and off == 1)",
                "spd.weapon('blade', 1, 'blade.png')",
                "spd.weapon_damage('blade', function(base)",
                "  assert(mod == require('lib.counter'))",
                "  local fresh = require('lib.extra')",
                "  return base + fresh.next()",
                "end)"));
        write(root, "lib/counter.lua", "assert(... == 'lib.counter'); return {value = 0}");
        write(root, "lib/extra/init.lua", "local m = require('lib.counter'); return {next=function() m.value=m.value+1; return m.value end}");
        write(root, "no_return.lua", "n = (n or 0) + 1");
        write(root, "disabled.lua", "off = (off or 0) + 1; return false");
        LuaPack snapshot = LuaPack.directory(root.toFile(), "pc");
        write(root, "lib/extra/init.lua", "error('not part of the VM snapshot')");
        ScriptRuntime.Program program = ScriptRuntime.compile(snapshot);
        assertEquals(11, program.damage("weapon", "blade", 10, new LinkedHashMap<>()));
        assertEquals(12, program.damage("weapon", "blade", 10, new LinkedHashMap<>()));
    }

    @Test public void requireRemainsPendingAcrossYieldAndCanRetryFailures() throws IOException {
        Path root = pack(String.join("\n",
                "local co = coroutine.create(function() return require('later') end)",
                "local ok, message = coroutine.resume(co)",
                "assert(ok and message == 'paused')",
                "ok, message = pcall(require, 'later.lua')",
                "assert(not ok and message:find('already loading', 1, true))",
                "ok, message = coroutine.resume(co)",
                "assert(not ok and message:find('transient failure', 1, true), tostring(message))",
                "local retry = coroutine.wrap(function() return require('later') end)",
                "assert(retry() == 'paused')",
                "assert(retry() == 9 and require('later') == 9)",
                "local inc = coroutine.wrap(function() return spd.include('later.lua') end)",
                "assert(inc() == 'paused')",
                "local first, second = inc(); assert(first == 9 and second == 7)",
                "assert(not pcall(require, '../other.lua'))",
                "assert(not pcall(require, 'C:/other.lua'))"));
        write(root, "later.lua", "coroutine.yield('paused'); if not failed then failed = true; error('transient failure') end; return 9, 7");
        ScriptRuntime.compile(LuaPack.directory(root.toFile(), "pc"));
    }

    @Test public void requirePreservesTheModuleTracebackAndDetectsCycles() throws IOException {
        Path root = pack("require('boom')");
        write(root, "boom.lua", "local function inner()\n  error('module failed')\nend\ninner()");
        invalid(root, "boom.lua:2");
        invalid(root, "stack traceback:");
        write(root, "boom.lua", "require('another')");
        write(root, "another.lua", "require('boom')");
        invalid(root, "cyclic Lua require");
    }

    @Test public void requireCanStartInEntryAndFinishInACallback() throws IOException {
        Path root = pack(String.join("\n",
                "local load_module = coroutine.wrap(function() return require('late') end)",
                "assert(load_module() == 'pending')",
                "spd.hook('finish', function() return load_module() end)",
                "spd.hook('cached', function() return require('late.lua') end)"));
        write(root, "late.lua", "coroutine.yield('pending'); return 37");
        ScriptRuntime.Program program = ScriptRuntime.compile(LuaPack.directory(root.toFile(), "pc"));
        assertEquals(37, program.hook("finish", 0, null));
        assertEquals(37, program.hook("cached", 0, null));
    }

    private Path pack(String main) throws IOException {
        Path root = files.newFolder().getCanonicalFile().toPath();
        write(root, "spd.mod.json", "{\"id\":\"include_test\",\"version\":\"1.0.0\","
                + "\"platform\":\"universal\",\"environment\":\"both\",\"lua_entry\":\"main.lua\"}");
        write(root, "main.lua", main);
        return root;
    }

    private static void write(Path root, String name, String contents) throws IOException {
        Path path = root.resolve(name);
        Files.createDirectories(path.getParent());
        Files.writeString(path, contents, StandardCharsets.UTF_8);
    }

    private static String padding(int length) { return "--" + " ".repeat(length - 2); }

    private static ScriptRuntime.Program compile(String source) throws IOException {
        return ScriptRuntime.compile("include_test", source.getBytes(StandardCharsets.UTF_8));
    }

    private static void invalid(Path root, String reason) throws IOException {
        LuaPack pack = LuaPack.directory(root.toFile(), "pc");
        IOException failure = assertThrows(IOException.class, () -> ScriptRuntime.compile(pack));
        assertTrue(failure.getMessage(), failure.getMessage().contains(reason));
    }
}
