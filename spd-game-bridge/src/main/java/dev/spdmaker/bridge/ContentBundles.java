package dev.spdmaker.bridge;

import com.watabou.utils.Bundle;
import com.watabou.utils.Reflection;
import dev.spdmaker.api.Names;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;

/** Type-safe factory routing. Missing registered types still satisfy vanilla's Item/Mob/Buff casts. */
public final class ContentBundles {
    public static final String ID = "spd_bridge.content_id";
    public static final String KIND = "spd_bridge.kind";
    public static final String ROOM_NAME = "spd_bridge.room_name";
    public static final String ROOM_DESCRIPTION = "spd_bridge.room_description";
    public static final String ROOM_TIER = "spd_bridge.room_tier";
    public static final String ROOM_BUFF_VISIBLE = "spd_bridge.room_buff_visible";
    public static final int MAX_ROOM_NAME = 128, MAX_ROOM_DESCRIPTION = 1024;
    private static final String CLASS_NAME = "__className";

    private ContentBundles() { }

    public interface Content {
        String contentId();
    }

    public static String id(Object object) {
        return object instanceof Content ? ((Content) object).contentId() : null;
    }

    public static Class<?> resolve(Bundle bundle, String vanillaName) {
        if (bundle.contains(ID) && Names.isQualifiedId(bundle.getString(ID))) {
            Class<?> proxy = proxyType(bundle.getString(KIND));
            if (proxy != null) return proxy;
        }
        return vanillaName.isEmpty() ? null : Reflection.forName(vanillaName);
    }

    /** Fixed local proxy types; no network class name participates in selecting a factory. */
    public static Class<?> proxyType(String kind) {
        switch (kind) {
            case "weapon": return RegisteredWeapon.class;
            case "mob": return RegisteredMob.class;
            case "buff": return RegisteredBuff.class;
            default: return null;
        }
    }

    static void roomPresentation(Bundle bundle, String name, String description) {
        bundle.put(ROOM_NAME, limit(name, MAX_ROOM_NAME));
        bundle.put(ROOM_DESCRIPTION, limit(description, MAX_ROOM_DESCRIPTION));
    }

    private static String limit(String text, int limit) {
        if (text.length() <= limit) return text;
        return text.substring(0, Character.isHighSurrogate(text.charAt(limit - 1)) ? limit - 1 : limit);
    }

    public static Object create(Class<?> type) {
        // Proxies bind by content ID during restore, never by an archive class name or transient sprite ID.
        if (type == RegisteredWeapon.class) return new RegisteredWeapon();
        if (type == RegisteredMob.class) return new RegisteredMob();
        if (type == RegisteredBuff.class) return new RegisteredBuff();
        return Reflection.newInstance(type);
    }

    static String readId(Bundle bundle) {
        return bundle.contains(ID) ? bundle.getString(ID) : null;
    }

    static void store(Bundle bundle, String kind, String id, Bundle unbound) {
        if (id == null) return;
        bundle.put(KIND, kind);
        bundle.put(ID, id);
        if (unbound == null || MirrorBundles.capturing()) return;
        // Retain unknown keys across uninstall and re-save, without nesting snapshots.
        // Live vanilla fields win: an item/mob may move while its mod is absent.
        JSONObject target = ((BundlePayload) bundle).spdBridge$payload();
        JSONObject original = ((BundlePayload) unbound).spdBridge$payload();
        try {
            for (Iterator<String> keys = original.keys(); keys.hasNext();) {
                String key = keys.next();
                if (!CLASS_NAME.equals(key) && !target.has(key)) target.put(key, original.opt(key));
            }
        } catch (JSONException e) {
            throw new IllegalStateException("Cannot preserve saved content " + id, e);
        }
    }
}
