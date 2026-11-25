package dev.spdmaker.lua;

import dev.spdmaker.api.Names;
import dev.spdmaker.api.world.World;
import dev.spdmaker.api.runtime.ModDiagnostics;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.squiddev.cobalt.LuaBoolean;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaNumber;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.Varargs;
import org.squiddev.cobalt.function.LuaFunction;
import org.squiddev.cobalt.function.RegisteredFunction;

import static org.squiddev.cobalt.Constants.NIL;
import static org.squiddev.cobalt.Constants.NONE;
import static org.squiddev.cobalt.ValueFactory.valueOf;

final class LuaDeveloper {
    private static final ThreadLocal<JSONArray> printed = new ThreadLocal<>();
    private LuaDeveloper() { }

    static void print(String text) {
        JSONArray capture = printed.get();
        if (capture != null && capture.length() < 256) capture.put(text);
    }

    static JSONObject evaluate(String id, LuaSandbox sandbox, LuaEvents.Callbacks callbacks, String code, World world)
            throws JSONException {
        synchronized (sandbox) {
            JSONArray prints = new JSONArray();
            LuaValue previousWorld = sandbox.env.rawget("world"), previousHero = sandbox.env.rawget("hero");
            try (LuaHandles scope = new LuaHandles(id, callbacks)) {
                scope.setWorld(world);
                LuaTable context = scope.context(null, world, null);
                sandbox.env.rawset("world", context.rawget("world"));
                sandbox.env.rawset("hero", context.rawget("hero"));
                printed.set(prints);
                byte[] source = code.getBytes(StandardCharsets.UTF_8);
                if (source.length > 128 * 1024) throw new IOException("Eval source exceeds 128 KiB");
                Varargs result = sandbox.run(sandbox.load("debug:" + id, source), NONE, LuaSandbox.CALLBACK_TIMEOUT_MS);
                Object returned;
                if (result.count() <= 1) returned = describe(result.first(), sandbox);
                else {
                    JSONArray values = new JSONArray();
                    for (int i = 1; i <= Math.min(result.count(), 256); i++) values.put(describe(result.arg(i), sandbox));
                    returned = values;
                }
                return new JSONObject().put("ok", true).put("result", returned).put("prints", prints);
            } catch (Exception | StackOverflowError error) {
                String trace = ModDiagnostics.stackTrace(error);
                LuaMods.report("Lua debug " + id, error);
                return new JSONObject().put("ok", false).put("prints", prints)
                        .put("error", error.getMessage() == null ? error.toString() : error.getMessage())
                        .put("traceback", trace).put("stacktrace", trace);
            } finally {
                printed.remove();
                sandbox.env.rawset("world", previousWorld);
                sandbox.env.rawset("hero", previousHero);
            }
        }
    }

    private static Object describe(LuaValue value, LuaSandbox sandbox) throws JSONException {
        if (value.isNil()) return JSONObject.NULL;
        if (value instanceof LuaBoolean) return value.toBoolean();
        if (value instanceof LuaNumber && Double.isFinite(value.toDouble())) return value.toDouble();
        if (value instanceof LuaTable) {
            try {
                LuaFunction encoder = sandbox.utilities().rawget("json").checkTable().rawget("encode").checkFunction();
                String json = sandbox.run(encoder, value, LuaSandbox.CALLBACK_TIMEOUT_MS).first().toString();
                if (json.length() <= 128 * 1024) return new org.json.JSONTokener(json).nextValue();
            } catch (LuaError invalid) { /* A function, userdata or cyclic table has no JSON representation. */ }
            return "<non-JSON Lua table>";
        }
        String text = value.toString();
        return text.length() <= 128 * 1024 ? text : text.substring(0, 128 * 1024);
    }

    static LuaTable resources(LuaPack pack) {
        LuaTable api = new LuaTable();
        api.rawset("read_text", resource("read_text", path -> pack == null ? NIL : valueOf(pack.readText(path))));
        api.rawset("read_bytes", resource("read_bytes", path -> pack == null ? NIL : valueOf(pack.bytes(path).clone())));
        api.rawset("exists", resource("exists", path -> valueOf(pack != null && Names.isResourcePath(path) && pack.exists(path))));
        api.rawset("list", resource("list", path -> {
            LuaTable list = new LuaTable();
            int i = 1;
            if (pack != null) for (String item : pack.list(path)) list.rawset(i++, valueOf(item));
            return list;
        }));
        return api;
    }

    private interface ResourceOperation { LuaValue access(String path) throws IOException; }

    private static LuaFunction resource(String name, ResourceOperation operation) {
        return RegisteredFunction.of("resource." + name, (vm, path) -> {
            try { return operation.access(path.optString("")); }
            catch (IOException | IllegalArgumentException error) { throw new LuaError(error.getMessage()); }
        }).create();
    }
}
