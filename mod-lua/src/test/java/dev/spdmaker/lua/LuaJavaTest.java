package dev.spdmaker.lua;

import dev.spdmaker.api.Perf;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class LuaJavaTest {
    @Test public void accessesDeclaredMembersAndUnlistedObjects() throws IOException {
        try {
            LuaMods.setDevelopment(true);
            LuaMods.setReflection(true);
            compile(String.join("\n",
                    "local j = spd.java",
                    "local c = j.find_class('dev.spdmaker.lua.LuaJavaTest$Fixture')",
                    "assert(j.get_field(c, 'label') == 'initial')",
                    "local v = j.new_instance(c, 'hello')",
                    "j.set_field(v, 'counter', 7)",
                    "assert(j.get_field(v, 'counter') == 7 and j.call(v, 'count') == 7)",
                    "assert(j.call(v, 'text') == 'hello')",
                    "assert(j.call(j.call(v, 'getClass'), 'getName') == 'dev.spdmaker.lua.LuaJavaTest$Fixture')",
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

    @Test public void keepsTheOptInAndMultiplayerGuards() throws IOException {
        String guarded = "assert(not pcall(spd.java.find_class, 'java.util.List'))";
        String scene = Perf.scene();
        boolean multiplayer = Perf.isMultiplayer();
        try {
            LuaMods.setDevelopment(true);
            LuaMods.setReflection(false);
            compile(guarded);
            LuaMods.setDevelopment(false);
            LuaMods.setReflection(true);
            compile(guarded);
            LuaMods.setDevelopment(true);
            Perf.publishScene("GameScene", true);
            compile(guarded);
        } finally {
            Perf.publishScene(scene, multiplayer);
            LuaMods.setReflection(false);
            LuaMods.setDevelopment(false);
        }
    }

    private static void compile(String script) throws IOException {
        ScriptRuntime.compile("java_test", script.getBytes(StandardCharsets.UTF_8));
    }

    private static class Base {
        private int counter = 1;
        protected int count() { return counter; }
    }

    private static final class Fixture extends Base {
        private static final String label = "initial";
        private final String text;

        private Fixture(String text) { this.text = text; }
        private String text() { return text; }
        Object array() { return new String[]{text}; }
        private String read(String[] values) { return values[0]; }
    }
}
