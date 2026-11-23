package dev.spdmaker.bridge;

import com.watabou.utils.Bundle;
import dev.spdmaker.lua.LuaMods;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import org.json.JSONObject;

/** Per-object Lua state, kept outside the VM so reloading functions never resets an object. */
final class ContentScriptState {
    private static final String KEY = "spd_bridge.lua_state";
    private final Map<String, String> values = new HashMap<>();

    int damage(String kind, String id, int vanilla) {
        synchronized (values) {
            return LuaMods.damage(kind, id, vanilla, values);
        }
    }

    void store(Bundle bundle) {
        if (MirrorBundles.capturing()) return;
        synchronized (values) {
            if (values.isEmpty()) return;
            Bundle saved = new Bundle();
            for (Map.Entry<String, String> entry : values.entrySet()) saved.put(entry.getKey(), entry.getValue());
            bundle.put(KEY, saved);
        }
    }

    void restore(Bundle bundle) {
        synchronized (values) {
            values.clear();
            if (!bundle.contains(KEY)) return;
            JSONObject saved = ((BundlePayload) bundle.getBundle(KEY)).spdBridge$payload();
            if (saved == null || saved.length() > 32) return;
            for (Iterator<String> keys = saved.keys(); keys.hasNext();) {
                String key = keys.next();
                Object value = saved.opt(key);
                if (value instanceof String) values.put(key, (String) value);
            }
        }
    }
}
