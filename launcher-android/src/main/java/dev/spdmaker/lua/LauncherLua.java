package dev.spdmaker.lua;

import java.io.File;
import java.io.IOException;

/** Android import checks the same manifest, resources and bounded script compiler as startup. */
public final class LauncherLua {
    private LauncherLua() { }

    public static String validate(File root) throws IOException {
        LuaPack pack = LuaPack.directory(root, "android");
        LuaPack.Manifest manifest = pack.manifest;
        if (manifest == null || !manifest.hooks.isEmpty()) {
            throw new IOException("Expected an Android-compatible Lua pack without bytecode hooks.");
        }
        ScriptRuntime.Program program = ScriptRuntime.compile(manifest.id, pack.bytes(manifest.entry));
        if (!program.hookIds().isEmpty()) throw new IOException("Android does not support Lua bytecode hooks.");
        pack.validate(program.requiredResources());
        return manifest.id;
    }
}
