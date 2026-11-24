package dev.spdmaker.bridge;

import com.watabou.utils.Bundlable;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.SpriteSpec;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.Supplier;

/** Restricts native mirror Bundle restoration to the exact records approved before restore. */
public final class MirrorBundles implements AutoCloseable {
    private static final ThreadLocal<MirrorBundles> ACTIVE = new ThreadLocal<>();
    public static final String ROOM_SPRITE = "spd_bridge.room_sprite";
    public static final String ROOM_BUFF_ART = "spd_bridge.room_buff_art";

    static SpriteSpec readSprite(Bundle bundle) {
        return ((BundlePayload.Mirror) bundle).spdBridge$readSprite();
    }
    private static final int MAX_ICON_TEXT = 32;

    static String qualifiedPng(String owner, String path) {
        if (path == null) return null;
        if (path.indexOf(':') < 0 && owner != null) path = owner.substring(0, owner.indexOf(':') + 1) + path;
        return NativePlay.isAssetPath(path) ? path : null;
    }

    static void storeSprite(Bundle bundle, String owner, SpriteSpec sprite) {
        if (sprite == null) return;
        JSONObject data = new JSONObject();
        if (sprite.texture != null) {
            String path = qualifiedPng(owner, sprite.texture);
            if (path == null) return;
            put(data, "png", path);
            put(data, "width", sprite.width);
            put(data, "height", sprite.height);
            put(data, "fps", sprite.fps);
            put(data, "idle", sequence(sprite.idle()));
            put(data, "run", sequence(sprite.run()));
            put(data, "attack", sequence(sprite.attack()));
            put(data, "die", sequence(sprite.die()));
        } else {
            if (RegisteredSprites.isVanillaBase(sprite.baseSprite)) put(data, "base", sprite.baseSprite);
            if (sprite.tint != null) put(data, "tint", sprite.tint);
        }
        if (data.length() != 0) put(payload(bundle), ROOM_SPRITE, data);
    }

    /** Decodes only the two fixed sprite shapes. No texture lookup or construction of game objects. */
    public static SpriteSpec sprite(Object value) {
        JSONObject data = object(value);
        if (data.has("png")) {
            if (data.length() != 8) throw malformed();
            return new SpriteSpec(png(data.opt("png")), integer(data.opt("width"), 1, 512),
                    integer(data.opt("height"), 1, 512), integer(data.opt("fps"), 1, 120),
                    frames(data.opt("idle")), frames(data.opt("run")), frames(data.opt("attack")), frames(data.opt("die")));
        }
        String base = data.has("base") ? text(data.opt("base"), 128) : null;
        Integer tint = tint(data);
        int fields = (base == null ? 0 : 1) + (tint == null ? 0 : 1);
        if (fields == 0 || fields != data.length()) throw malformed();
        if (base != null && !RegisteredSprites.isVanillaBase(base)) throw malformed();
        return new SpriteSpec(base, tint);
    }

    public static final class BuffArt {
        final int icon;
        final String png, text;
        final Integer tint;

        BuffArt(int icon, String png, Integer tint, String text) {
            this.icon = icon;
            this.png = png;
            this.tint = tint;
            this.text = text;
        }
    }

    static void storeBuffArt(Bundle bundle, BuffArt art) {
        JSONObject data = new JSONObject();
        put(data, "icon", art.icon);
        int end = Math.min(art.text.length(), MAX_ICON_TEXT);
        if (end < art.text.length() && Character.isHighSurrogate(art.text.charAt(end - 1))) end--;
        put(data, "text", art.text.substring(0, end));
        if (art.png != null) put(data, "png", art.png);
        if (art.tint != null) put(data, "tint", art.tint);
        put(payload(bundle), ROOM_BUFF_ART, data);
    }

    /** Decodes an atlas index and optional PNG/tint, never a buff definition or callback. */
    public static BuffArt buffArt(Object value) {
        JSONObject data = object(value);
        String png = data.has("png") ? png(data.opt("png")) : null;
        Integer tint = tint(data);
        int icon = integer(data.opt("icon"), Integer.MIN_VALUE, Integer.MAX_VALUE);
        if (data.length() != 2 + (png == null ? 0 : 1) + (tint == null ? 0 : 1)
                || !RegisteredBuff.validMirrorIcon(icon, png != null)) throw malformed();
        return new BuffArt(icon, png, tint, text(data.opt("text"), MAX_ICON_TEXT));
    }

    private static JSONObject object(Object value) {
        if (!(value instanceof JSONObject)) throw malformed();
        return (JSONObject) value;
    }

    private static String text(Object value, int max) {
        if (!(value instanceof String) || ((String) value).length() > max) throw malformed();
        return (String) value;
    }

    private static String png(Object value) {
        if (!(value instanceof String) || !NativePlay.isAssetPath((String) value)) throw malformed();
        return (String) value;
    }

    private static Integer tint(JSONObject data) {
        return data.has("tint") ? integer(data.opt("tint"), 0, 0xFFFFFF) : null;
    }

    private static int integer(Object value, int min, int max) {
        if (!(value instanceof Integer) && !(value instanceof Long)) throw malformed();
        long n = ((Number) value).longValue();
        if (n < min || n > max) throw malformed();
        return (int) n;
    }

    private static int[] frames(Object value) {
        if (!(value instanceof JSONArray)) throw malformed();
        JSONArray array = (JSONArray) value;
        if (array.length() == 0 || array.length() > SpriteSpec.MAX_FRAMES) throw malformed();
        int[] frames = new int[array.length()];
        for (int i = 0; i < frames.length; i++) frames[i] = integer(array.opt(i), 0, Integer.MAX_VALUE);
        return frames;
    }

    private static JSONArray sequence(int[] frames) {
        JSONArray result = new JSONArray();
        for (int frame : frames) result.put(frame);
        return result;
    }

    private static void put(JSONObject data, String key, Object value) {
        try { data.put(key, value); }
        catch (JSONException e) { throw new IllegalStateException("Cannot store mirror presentation", e); }
    }

    private static IllegalArgumentException malformed() {
        return new IllegalArgumentException("Invalid mirror presentation descriptor");
    }

    private static final ThreadLocal<Boolean> CAPTURING = new ThreadLocal<>();
    public static final class Approval {
        private final IdentityHashMap<JSONObject, Class<?>> types;
        private final IdentityHashMap<JSONObject, Map<String, Class<?>>> references;

        public Approval(IdentityHashMap<JSONObject, Class<?>> types,
                        IdentityHashMap<JSONObject, Map<String, Class<?>>> references) {
            this.types = types;
            this.references = references;
        }
    }

    private final Approval[] approvals;
    private final IdentityHashMap<JSONObject, Bundlable> objects = new IdentityHashMap<>();
    private final Object token = new Object();

    public MirrorBundles(IdentityHashMap<JSONObject, Class<?>> types,
                         IdentityHashMap<JSONObject, Map<String, Class<?>>> references) {
        this(new Approval(types, references));
    }

    /** Borrow independent, validated trees; never copy or merge a retained section's index. */
    public MirrorBundles(Approval... approvals) {
        if (ACTIVE.get() != null) throw new IllegalStateException("Nested mirror restore");
        this.approvals = approvals;
        ACTIVE.set(this);
    }

    // Loaded only in the woven game. The factory uses Bundle's private JSONObject constructor;
    // an ordinary new Bundle() for every wrapper would allocate an unused JSONObject and map.
    private static final class Factory {
        static final BundlePayload.Mirror INSTANCE = (BundlePayload.Mirror) new Bundle();
    }

    public static Bundle wrap(JSONObject record) {
        if (active() == null) throw new IllegalStateException("Mirror wrap outside restore");
        return Factory.INSTANCE.spdBridge$wrap(record);
    }

    public static Bundlable restore(JSONObject record) {
        return ((BundlePayload.Mirror) wrap(record)).spdBridge$get();
    }

    /** One view per restore root, shared by all its Bundle children. Reads borrow the validated
     * graph. Only a write (including asking for a mutable JSON payload) detaches it. Copying
     * the complete root on that cold path preserves vanilla parent/child/sibling aliasing. */
    public static final class View {
        private final Object token;
        private final JSONObject root;
        private IdentityHashMap<JSONObject, JSONObject> copies, originals;

        public View(JSONObject root) {
            this.root = root;
            this.token = active().token;
        }

        public void checkScope() {
            MirrorBundles scope = active();
            if (scope == null || scope.token != token) throw new IllegalStateException("Expired mirror restore");
        }

        public JSONObject read(JSONObject node) {
            return copies == null ? node : copies.getOrDefault(node, node);
        }

        public JSONObject identity(JSONObject node) {
            return originals == null ? node : originals.getOrDefault(node, node);
        }

        public JSONObject writable(JSONObject node) {
            if (node != null && copies == null) {
                copies = new IdentityHashMap<>();
                originals = new IdentityHashMap<>();
                try { copy(root); }
                catch (JSONException e) { throw new IllegalStateException("Invalid validated mirror tree", e); }
            }
            return read(node);
        }

        private Object copy(Object value) throws JSONException {
            if (value instanceof JSONObject) {
                JSONObject source = (JSONObject) value;
                JSONObject prior = copies.get(source);
                if (prior != null) return prior;
                JSONObject target = new JSONObject();
                copies.put(source, target);
                originals.put(target, source);
                for (Iterator<String> keys = source.keys(); keys.hasNext();) {
                    String key = keys.next();
                    target.put(key, copy(source.get(key)));
                }
                return target;
            }
            if (value instanceof JSONArray) {
                JSONArray source = (JSONArray) value, target = new JSONArray();
                for (int i = 0; i < source.length(); i++) target.put(copy(source.get(i)));
                return target;
            }
            return value;
        }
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

    public static boolean capturing() { return CAPTURING.get() != null; }

    public static void omitPrivateField(Bundle bundle, String key) {
        if (capturing()) payload(bundle).remove(key);
    }

    public static MirrorBundles active() { return ACTIVE.get(); }

    private Class<?> approvedType(JSONObject data) {
        for (Approval approval : approvals) {
            Class<?> type = approval.types.get(data);
            if (type != null) return type;
        }
        return null;
    }

    public Class<?> objectType(JSONObject data) {
        Class<?> type = approvedType(data);
        if (type == null) throw new IllegalArgumentException("Unvalidated mirror object");
        return type;
    }

    public Class<?> reference(JSONObject data, String name) {
        for (Approval approval : approvals) {
            Map<String, Class<?>> allowed = approval.references.get(data);
            if (allowed != null) {
                Class<?> type = allowed.get(name);
                if (type != null) return type;
            }
        }
        throw new IllegalArgumentException("Unvalidated mirror class reference");
    }

    public void remember(JSONObject data, Bundlable object) {
        Class<?> approved = approvedType(data);
        if (approved == null || !approved.isInstance(object)) throw new IllegalArgumentException("Unvalidated mirror object");
        objects.put(data, object);
    }
    public Bundlable object(JSONObject data) { return objects.get(data); }

    @Override public void close() { ACTIVE.remove(); }
}
