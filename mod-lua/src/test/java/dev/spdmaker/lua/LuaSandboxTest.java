package dev.spdmaker.lua;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.*;

public class LuaSandboxTest {
    @Test public void mountsStandardLibrariesWithTextOnlyLoadAndDiagnostics() throws IOException {
        LuaMods.clearNotices();
        try {
            compile(String.join("\n",
                    "assert(_G == getfenv(0))",
                    "assert(not io and not os and not package and not dofile and not loadfile and not debug.sethook)",
                    "local t = setmetatable({}, {__index=function(_,key) return key .. '!' end})",
                    "assert(t.test == 'test!' and getmetatable(t).__index)",
                    "assert(('ABC'):lower() == 'abc' and ('a123'):match('%d+') == '123')",
                    "assert(string.format('%04d / %.2f', 3, 1.25) == '0003 / 1.25')",
                    "assert(string.gsub('a1b2','%d','x') == 'axbx')",
                    "local n, pos = string.unpack('>I2', string.pack('>I2', 257)); assert(n == 257 and pos == 3)",
                    "local t = table.pack(3, 1, 2); table.sort(t); assert(table.concat(t, ',') == '1,2,3')",
                    "assert(bit32.band(23, 12) == 4 and utf8.codepoint(utf8.char(0x4e2d)) == 0x4e2d)",
                    "math.randomseed(451); assert(math.random(5, 5) == 5 and math.huge > 1000)",
                    "x = 8; assert(load('return x')() == 8)",
                    "assert(load('return x', 'custom', 't', {x = 17})() == 17)",
                    "assert(not load(string.dump(function() return 0 end)))",
                    "local ok, trace = xpcall(function() error('oops') end, debug.traceback)",
                    "assert(not ok and trace:find('oops') and debug.getinfo(1).what == 'main')",
                    "local repr = setmetatable({}, {__tostring=function() coroutine.yield('printing'); return '字' end})",
                    "local job = coroutine.wrap(function() print('ready', repr, 12) end)",
                    "assert(job() == 'printing'); job()"));
            assertTrue(Arrays.stream(LuaMods.notices()).anyMatch(text -> text.contains("sandbox_test: ready\t字\t12")));
        } finally {
            LuaMods.clearNotices();
        }
    }

    @Test public void timeRawsetAndJsonUseNativeLuaSemantics() throws IOException {
        compile(String.join("\n",
                "local t, j = spd.time, spd.json",
                "local now, ms, ns = t.clock(), t.millis(), t.nanos()",
                "assert(t.clock() >= now and t.millis() > 0 and t.nanos() >= ns and ns >= 0)",
                "assert(not pcall(function() t.clock = function() return 0 end end))",
                "assert(not pcall(setmetatable, t, {}))",
                "assert(rawset(t, 'clock', false) == t and t.clock == false)",
                "rawset(t, 'clock', nil); assert(t.clock() >= now)",
                "local data = j.decode([[{\"a\":[1,false,null,\"\\u4e2d\"],\"empty\":[],\"map\":{},\"value\":-2.5e3}]])",
                "assert(data.a[2] == false and data.a[3] == j.null and data.a[4] == '中' and data.value == -2500)",
                "assert(j.encode(data.empty) == '[]' and j.encode(data.map) == '{}' and j.encode(j.array()) == '[]')",
                "assert(j.encode({true, j.null, '🎲'}) == '[true,null,\"🎲\"]')",
                "assert(j.decode(j.encode(data)).a[4] == '中')",
                "local cyc = {}; cyc.self = cyc; assert(not pcall(j.encode, cyc))",
                "assert(not pcall(j.encode, {1, a=2}) and not pcall(j.encode, {[2]=2}) and not pcall(j.encode, 1/0))",
                "assert(not pcall(j.decode, '{x:1}') and not pcall(j.decode, '01') and not pcall(j.decode, '[] false'))"));
    }

    @Test(timeout = 5000) public void watchdogCannotBeCaughtAndTheVmCanRunAgain() throws IOException {
        ScriptRuntime.Program program = compile(String.join("\n",
                "local touched = 0",
                "local function loop() while true do end end",
                "spd.hook('run', function(mode)",
                "  if mode == 1 then pcall(loop)",
                "  elseif mode == 2 then xpcall(loop, function() touched=90 end)",
                "  elseif mode == 3 then coroutine.resume(coroutine.create(loop))",
                "  elseif mode == 4 then coroutine.wrap(function() pcall(loop) end)()",
                "  else return touched end",
                "  touched = 80",
                "end)"));
        Object[] none = new Object[0];
        ScriptRuntime.setTimeoutMillis(100);
        try {
            for (int mode = 1; mode <= 4; mode++) {
                int input = mode;
                IOException failure = assertThrows(IOException.class, () -> program.hook("run", input, none));
                assertTrue(failure.getMessage(), failure.getMessage().contains("Lua execution timed out"));
                assertTrue(failure.getMessage(), failure.getMessage().contains("sandbox_test:2"));
                assertTrue(failure.getMessage(), failure.getMessage().contains("stack traceback:"));
                assertEquals(0, program.hook("run", 0, none));
            }
        } finally {
            ScriptRuntime.setTimeoutMillis(-1);
        }
    }

    @Test public void elapsedDeadlineReplacesTheInstructionBudgetAndSupportsDisabling() throws IOException {
        ScriptRuntime.Program program = compile("spd.buff('a', 1, 0); spd.buff_damage('a', function(b) "
                + "for i=1,1000000 do b=b+1 end return b end)");
        Map<String, String> state = new LinkedHashMap<>();
        assertEquals(1_000_000, program.damage("buff", "a", 0, state));
        ScriptRuntime.setTimeoutMillis(0);
        try {
            assertEquals(1_000_000, program.damage("buff", "a", 0, state));
        } finally {
            ScriptRuntime.setTimeoutMillis(-1);
        }
    }

    private static ScriptRuntime.Program compile(String script) throws IOException {
        return ScriptRuntime.compile("sandbox_test", script.getBytes(StandardCharsets.UTF_8));
    }
}
