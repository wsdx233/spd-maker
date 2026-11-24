package dev.spdmaker.bridge;

import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModState;
import dev.spdmaker.lua.LuaMods;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import org.json.JSONObject;

/** Per-object scalar state kept outside the VM and out of untrusted mirror payloads. */
final class ContentScriptState implements ModState {
    private static final String KEY = "spd_bridge.lua_state";
    private final Map<String, String> values = new LinkedHashMap<>();
    private boolean touched;

    @Override public String get(String key) {
        checkKey(key);
        synchronized (values) { return values.get(key); }
    }

    @Override public void put(String key, String value) {
        checkKey(key);
        if (!valid(value, MAX_VALUE_BYTES)) throw new IllegalArgumentException("Invalid state value");
        synchronized (values) {
            if (values.size() == MAX_ENTRIES && !values.containsKey(key)) {
                throw new IllegalStateException("Content state is limited to " + MAX_ENTRIES + " entries");
            }
            values.put(key, value);
            touched = true;
        }
    }

    @Override public boolean remove(String key) {
        checkKey(key);
        synchronized (values) {
            boolean removed = values.remove(key) != null;
            touched |= removed;
            return removed;
        }
    }

    @Override public Set<String> keys() {
        synchronized (values) {
            return Collections.unmodifiableSet(new LinkedHashSet<>(values.keySet()));
        }
    }

    private static void checkKey(String key) {
        if (!valid(key, MAX_KEY_BYTES) || key.isEmpty()) throw new IllegalArgumentException("Invalid state key");
    }

    private static boolean valid(String text, int max) {
        if (text == null || text.length() > max) return false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (++i == text.length() || !Character.isLowSurrogate(text.charAt(i))) return false;
            } else if (Character.isLowSurrogate(c)) return false;
        }
        return text.getBytes(StandardCharsets.UTF_8).length <= max;
    }

    int damage(String kind, String id, int vanilla) {
        synchronized (values) {
            int result = LuaMods.damage(kind, id, vanilla, values);
            touched |= !values.isEmpty();
            return result;
        }
    }

    void store(Bundle bundle) {
        if (MirrorBundles.capturing()) return;
        synchronized (values) {
            // An explicit empty table prevents unbound data from restoring state we deleted.
            if (!touched && values.isEmpty()) return;
            Bundle saved = new Bundle();
            for (Map.Entry<String, String> entry : values.entrySet()) saved.put(entry.getKey(), entry.getValue());
            bundle.put(KEY, saved);
        }
    }

    void restore(Bundle bundle) {
        synchronized (values) {
            values.clear();
            touched = false;
            if (!bundle.contains(KEY)) return;
            JSONObject saved = ((BundlePayload) bundle.getBundle(KEY)).spdBridge$payload();
            if (saved == null || saved.length() > MAX_ENTRIES) return;
            touched = true;
            for (Iterator<String> keys = saved.keys(); keys.hasNext();) {
                String key = keys.next();
                Object value = saved.opt(key);
                if (!key.isEmpty() && valid(key, MAX_KEY_BYTES) && value instanceof String
                        && valid((String) value, MAX_VALUE_BYTES)) values.put(key, (String) value);
            }
        }
    }
}
