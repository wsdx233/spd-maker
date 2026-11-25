package dev.spdmaker.bridge;

import com.badlogic.gdx.Gdx;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.TitleScene;
import com.watabou.noosa.Game;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.Perf;
import dev.spdmaker.api.debug.RemoteDebugServer.DebugRequest;
import dev.spdmaker.api.debug.RemoteDebugServer.DebugResponse;
import dev.spdmaker.api.runtime.ModDiagnostics;
import dev.spdmaker.bridge.ui.ModsScene;
import dev.spdmaker.lua.LuaMods;
import java.io.File;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.json.JSONArray;
import org.json.JSONObject;

/** Game endpoints, reached only after the platform's explicitly enabled authenticated listener. */
public final class DebugRuntime {
    private static final String ROOT = "/api/v1";
    private DebugRuntime() { }

    public interface Host {
        String platform();
        String instance();
        JSONArray mods() throws Exception;
        JSONObject push(File archive, String name) throws Exception;
        JSONObject change(String id, Boolean enabled) throws Exception;
        Runnable restart(boolean force) throws Exception;
    }

    public static DebugResponse handle(Host host, DebugRequest request) throws Exception {
        String method = request.method(), path = request.path();
        Map<String, String> query = query(request.query());
        JSONObject result;
        if (method.equals("GET") && path.equals(ROOT + "/status")) {
            result = ok().put("platform", host.platform()).put("instance", host.instance()).put("version", Game.version)
                    .put("scene", Perf.scene()).put("multiplayer", Perf.isMultiplayer())
                    .put("fps", Perf.fps()).put("frame_ms", Perf.frameMs())
                    .put("memory_used", Perf.memoryUsed()).put("memory_max", Perf.memoryMax())
                    .put("uptime_ms", Perf.uptimeMs()).put("reload_pending", LuaMods.rebuildPending())
                    .put("mods", host.mods());
        } else if (method.equals("GET") && path.equals(ROOT + "/logs")) {
            long since = Long.parseLong(query.getOrDefault("since", "0"));
            JSONArray entries = new JSONArray();
            long sequence = since;
            for (ModDiagnostics.Entry entry : ModDiagnostics.since(since)) {
                entries.put(new JSONObject().put("seq", entry.sequence).put("message", entry.message)
                        .put("stacktrace", entry.stacktrace));
                sequence = entry.sequence;
            }
            result = ok().put("logs", entries).put("seq", sequence);
        } else if (method.equals("POST") && path.equals(ROOT + "/mods/push")) {
            String name = query.get("name");
            if (name == null || name.length() > 240 || name.startsWith(".") || !Names.isResourcePath(name)
                    || name.indexOf('/') >= 0 || request.bodyFile() == null) throw new IOException("Expected a package filename and archive");
            result = host.push(request.bodyFile(), name);
        } else if (method.equals("POST") && path.equals(ROOT + "/mods/reload")) {
            String id = optionalId(json(request));
            boolean refreshed = LuaMods.reload(id);
            result = action(id, "lua", refreshed ? "reloaded" : "queued");
        } else if (method.equals("POST") && path.equals(ROOT + "/mods/toggle")) {
            JSONObject body = json(request);
            Object enabled = body.get("enabled");
            if (!(enabled instanceof Boolean)) throw new IOException("Expected boolean enabled");
            result = host.change(requireId(body.getString("mod_id")), (Boolean) enabled);
        } else if (method.equals("DELETE") && path.startsWith(ROOT + "/mods/")) {
            result = host.change(requireId(path.substring((ROOT + "/mods/").length())), null);
        } else if (method.equals("POST") && path.equals(ROOT + "/eval")) {
            JSONObject body = json(request);
            String id = optionalId(body), code = body.getString("code");
            result = onRender(() -> LuaMods.evaluate(id, code,
                    Game.scene() instanceof GameScene && !NativePlay.active() ? GameWorld.world(id) : null));
        } else if (method.equals("POST") && path.equals(ROOT + "/restart")) {
            Object flag = json(request).opt("force");
            if (flag != null && !(flag instanceof Boolean)) throw new IOException("Expected boolean force");
            boolean force = Boolean.TRUE.equals(flag);
            if (!force) requireIdle();
            Runnable restart = host.restart(force);
            return DebugResponse.json(200, ok().put("action", "restarting")).afterSend(restart);
        } else {
            return DebugResponse.json(404, new JSONObject().put("ok", false).put("error", "Unknown debug route"));
        }
        return DebugResponse.json(result.optBoolean("ok", true) ? 200 : 400, result);
    }

    public static JSONObject ok() throws org.json.JSONException { return new JSONObject().put("ok", true); }

    public static JSONObject action(String id, String kind, String action) throws org.json.JSONException {
        return ok().put("mod_id", id == null ? JSONObject.NULL : id).put("kind", kind).put("action", action)
                .put("warnings", new JSONArray());
    }

    private static JSONObject json(DebugRequest request) throws Exception {
        byte[] bytes = request.body();
        return bytes.length == 0 ? new JSONObject() : new JSONObject(new String(bytes, StandardCharsets.UTF_8));
    }

    private static String optionalId(JSONObject body) throws Exception {
        return body.isNull("mod_id") ? null : requireId(body.getString("mod_id"));
    }

    private static String requireId(String id) throws IOException {
        if (!Names.isModId(id) || id.length() > 64) throw new IOException("Invalid mod ID");
        return id;
    }

    private static Map<String, String> query(String raw) throws IOException {
        Map<String, String> result = new LinkedHashMap<>();
        if (raw.isEmpty()) return result;
        for (String pair : raw.split("&")) {
            int split = pair.indexOf('=');
            if (split < 1) throw new IOException("Malformed query parameter");
            String key = URLDecoder.decode(pair.substring(0, split), "UTF-8");
            if (result.putIfAbsent(key, URLDecoder.decode(pair.substring(split + 1), "UTF-8")) != null) {
                throw new IOException("Duplicate query parameter: " + key);
            }
        }
        return result;
    }

    public static boolean idle() {
        return !NativePlay.active() && !Game.switchingScene()
                && (Game.scene() instanceof TitleScene || Game.scene() instanceof ModsScene);
    }

    public static void requireIdle() throws Exception {
        if (!onRender(DebugRuntime::idle)) throw new IOException("Return to the title menu or explicitly set force=true to restart during play");
    }

    private static <T> T onRender(Callable<T> work) throws Exception {
        if (Gdx.app == null) throw new IOException("Open the game to use this command");
        FutureTask<T> task = new FutureTask<>(work);
        Gdx.app.postRunnable(task);
        try { return task.get(10, TimeUnit.SECONDS); }
        catch (InterruptedException error) {
            task.cancel(false);
            Thread.currentThread().interrupt();
            throw new IOException("Debug operation interrupted", error);
        } catch (TimeoutException error) {
            task.cancel(false);
            throw new IOException("The render thread did not respond", error);
        } catch (ExecutionException error) {
            Throwable cause = error.getCause();
            if (cause instanceof Exception) throw (Exception) cause;
            throw error;
        }
    }
}
