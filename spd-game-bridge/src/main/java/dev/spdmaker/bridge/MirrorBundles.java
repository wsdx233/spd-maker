package dev.spdmaker.bridge;

import com.watabou.utils.Bundlable;
import com.watabou.utils.Bundle;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.Supplier;

/** Restricts native mirror Bundle restoration to the exact records approved before restore. */
public final class MirrorBundles implements AutoCloseable {
    private static final ThreadLocal<MirrorBundles> ACTIVE = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> CAPTURING = new ThreadLocal<>();
    private final IdentityHashMap<JSONObject, Class<?>> types;
    private final IdentityHashMap<JSONObject, Map<String, Class<?>>> references;
    private final IdentityHashMap<JSONObject, Bundlable> objects = new IdentityHashMap<>();

    public MirrorBundles(IdentityHashMap<JSONObject, Class<?>> types,
                         IdentityHashMap<JSONObject, Map<String, Class<?>>> references) {
        if (ACTIVE.get() != null) throw new IllegalStateException("Nested mirror restore");
        this.types = types;
        this.references = references;
        ACTIVE.set(this);
    }

    public static Bundle wrap(JSONObject data) throws JSONException {
        Bundle result = new Bundle();
        JSONObject payload = payload(result);
        for (Iterator<String> keys = data.keys(); keys.hasNext();) {
            String key = keys.next();
            payload.put(key, data.get(key));
        }
        return result;
    }

    public static JSONObject payload(Bundle bundle) {
        return ((BundlePayload) bundle).spdBridge$payload();
    }

    public static <T> T capture(Supplier<T> snapshot) {
        if (capturing()) throw new IllegalStateException("Nested mirror capture");
        CAPTURING.set(Boolean.TRUE);
        try { return snapshot.get(); }
        finally { CAPTURING.remove(); }
    }

    static boolean capturing() { return CAPTURING.get() != null; }

    public static void omitPrivateField(Bundle bundle, String key) {
        if (capturing()) payload(bundle).remove(key);
    }

    public static MirrorBundles active() { return ACTIVE.get(); }

    public Class<?> objectType(Bundle bundle) {
        JSONObject data = payload(bundle);
        if (data == null || !data.has("__className")) return null;
        Class<?> type = types.get(data);
        if (type == null) throw new IllegalArgumentException("Unvalidated mirror object");
        return type;
    }

    public Class<?> reference(Bundle bundle, String name) {
        Map<String, Class<?>> allowed = references.get(payload(bundle));
        Class<?> type = allowed == null ? null : allowed.get(name);
        if (type == null) throw new IllegalArgumentException("Unvalidated mirror class reference");
        return type;
    }

    public void remember(JSONObject data, Bundlable object) { objects.put(data, object); }
    public Bundlable object(JSONObject data) { return objects.get(data); }

    @Override public void close() { ACTIVE.remove(); }
}
