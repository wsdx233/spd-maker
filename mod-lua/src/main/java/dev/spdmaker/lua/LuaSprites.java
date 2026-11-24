package dev.spdmaker.lua;

import dev.spdmaker.api.SpriteSpec;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaValue;

import java.util.ArrayList;
import java.util.List;

/** Shared mob and NPC sprite decoder. */
final class LuaSprites {
    private LuaSprites() { }

    static SpriteSpec parse(LuaItemFields owner) throws LuaError {
        LuaValue value = owner.value("sprite");
        String base = owner.id("base_sprite", null);
        int tint = owner.integer("tint", -1, 0, 0xFFFFFF);
        if (value.isNil()) {
            return base == null && tint == -1 ? null : new SpriteSpec(base, tint == -1 ? null : tint);
        }
        if (base != null || tint != -1) throw new LuaError("sprite cannot be combined with base_sprite or tint");
        LuaItemFields f = owner.child("sprite", value);
        String path = f.resource("texture", null);
        if (path == null || !path.endsWith(".png")) throw new LuaError("sprite.texture must be a PNG path");
        int width = f.integer("width", 16, 1, 256);
        int height = f.integer("height", 16, 1, 256);
        int fps = f.integer("fps", 8, 1, 60);
        int[] idle = frames(f, "idle");
        int[] run = frames(f, "run");
        int[] attack = frames(f, "attack");
        int[] die = frames(f, "die");
        owner.structure("sprite", f.finish());
        return new SpriteSpec(path, width, height, fps, idle, run, attack, die);
    }

    private static int[] frames(LuaItemFields f, String key) throws LuaError {
        List<Integer> normalized = new ArrayList<>();
        for (LuaValue value : f.array(key, 64)) {
            normalized.add(ScriptRuntime.integer(value, 0, 4095, key + " frame"));
        }
        f.structure(key, normalized);
        return normalized.isEmpty() ? null : normalized.stream().mapToInt(Integer::intValue).toArray();
    }
}
