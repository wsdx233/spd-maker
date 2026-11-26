package dev.spdmaker.lua;

import java.io.File;
import java.io.IOException;

/** Android import checks the same manifest, resources and bounded script compiler as startup. */
public final class LauncherLua {
    private LauncherLua() { }

    public static String validate(File root) throws IOException {
        LuaPack pack = LuaPack.directory(root, "android");
        LuaPack.Manifest manifest = pack.manifest;
        if (manifest == null) throw new IOException("Expected an Android-compatible Lua pack.");
        ScriptRuntime.Program program = ScriptRuntime.compile(pack);
        try {
            if (!program.hookIds().isEmpty()) {
                throw new IOException("Legacy spd.hook requires PC; use spd.hook_method on Android.");
            }
            pack.validate(program.requiredResources());
            return manifest.id;
        } finally {
            program.retire();
        }
    }
}
