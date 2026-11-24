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
        write(root, "scripts/setup.lua", "assert(io == nil and os == nil and load == nil and loadfile == nil and dofile == nil\n"
                + "and require == nil and package == nil and debug == nil and coroutine == nil)\nname = 'weapon'");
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

    @Test public void metersBytesInstructionsAndDeclarationsAcrossIncludes() throws IOException {
        String main = "spd.include('part.lua')\n";
        Path root = pack(main);
        write(root, "part.lua", padding(LuaSandbox.SOURCE_BYTES - main.length()));
        ScriptRuntime.compile(LuaPack.directory(root.toFile(), "pc"));
        write(root, "part.lua", padding(LuaSandbox.SOURCE_BYTES - main.length() + 1));
        invalid(root, "total Lua source exceeds 256 KiB");

        write(root, "main.lua", main + main);
        write(root, "part.lua", padding(135_000));
        invalid(root, "total Lua source exceeds 256 KiB");
        write(root, "part.lua", "local v = 0; for i=1,140000 do v = v + i end; assert(v > 0)");
        write(root, "main.lua", main);
        ScriptRuntime.compile(LuaPack.directory(root.toFile(), "pc"));
        write(root, "main.lua", main + main);
        invalid(root, "instruction limit exceeded");

        write(root, "main.lua", "for i=1,2046 do spd.on('game_init', function() end) end\n" + main);
        write(root, "part.lua", "spd.on('scene_created',function() end)");
        ScriptRuntime.compile(LuaPack.directory(root.toFile(), "pc"));
        write(root, "part.lua", "spd.on('scene_created',function() end) spd.on('game_init',function() end)");
        invalid(root, "too many spd declarations");
    }

    @Test public void declarationFunctionsRemainEntryOnlyAndStateCapIs64() throws IOException {
        Path root = pack("spd.weapon('blade', 1, 'blade.png')\n"
                + "local include = spd.include; spd.weapon_damage('blade', function() return include('part.lua') end)");
        write(root, "part.lua", "return 6");
        ScriptRuntime.Program cached = ScriptRuntime.compile(LuaPack.directory(root.toFile(), "pc"));
        IOException denied = assertThrows(IOException.class, () -> cached.damage("weapon", "blade", 2, new LinkedHashMap<>()));
        assertTrue(denied.getMessage(), denied.getMessage().contains("only allowed in the entry script"));

        ScriptRuntime.Program p = compile("spd.buff('a',1,1)\nspd.buff_damage('a',function(base,s) "
                + "for i=1,64 do s['key'..i]=i end; if base > 0 then s.extra = true end; return base end)");
        Map<String, String> state = new LinkedHashMap<>();
        assertEquals(0, p.damage("buff", "a", 0, state));
        assertEquals(64, state.size());
        assertEquals("64", state.get("key64"));
        IOException limit = assertThrows(IOException.class, () -> p.damage("buff", "a", 1, state));
        assertTrue(limit.getMessage(), limit.getMessage().contains("state exceeds 64 entries"));
        assertEquals(64, state.size());
        assertFalse(state.containsKey("extra"));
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
