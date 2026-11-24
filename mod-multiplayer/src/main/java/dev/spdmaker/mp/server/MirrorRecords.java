package dev.spdmaker.mp.server;

import com.shatteredpixel.shatteredpixeldungeon.items.quest.EscapeCrystal;
import com.watabou.utils.Bundlable;
import com.watabou.utils.Bundle;
import com.watabou.utils.Reflection;
import dev.spdmaker.bridge.BundlePayload;
import dev.spdmaker.bridge.ContentBundles;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.function.Consumer;

/** World-thread memoization of detached projections. Comparison never encodes JSON text. */
final class MirrorRecords {
    private static final String TYPE = "__className";

    private MirrorRecords() { }

    static final class Section {
        private Match match;
        private JSONObject record;
        private String text;

        String capture(Consumer<Bundle> write) {
            if (record != null) {
                if (match == null) match = new Match();
                match.start(record, false);
                write.accept(match);
                if (match.matches()) return text;
            }
            Bundle candidate = new Bundle();
            write.accept(candidate);
            JSONObject data = payload(candidate);
            if (!same(record, data)) replace(detach(data));
            return text;
        }

        /** Entries already belong to the mirror and will never change in place. */
        void update(JSONObject detached) {
            if (!same(record, detached)) replace(detached);
        }

        String text() { return text; }

        private void replace(JSONObject detached) {
            record = detached;
            text = detached.toString();
        }
    }

    static JSONObject update(Match match, JSONObject previous, Bundlable source, boolean seen) {
        if (Match.vanilla(source) && match.record(previous, source, seen)) return previous;
        JSONObject next = store(source);
        if (seen) put(next, "seen", true);
        return same(previous, next) ? previous : detach(next);
    }

    private static JSONObject store(Bundlable source) {
        Bundle record = new Bundle();
        record.put(TYPE, source.getClass().getName());
        source.storeInBundle(record);
        return payload(record);
    }

    /** A write-only comparison target for vanilla save methods. Any non-vanilla child
     * uses a real Bundle so registered metadata, field removals and raw writes participate. */
    static final class Match extends Bundle {
        private JSONObject previous;
        private final ArrayList<String> keys = new ArrayList<>();
        private boolean equal, seen;
        private Match child;

        void start(JSONObject record, boolean seen) {
            previous = record;
            equal = record != null;
            keys.clear();
            this.seen = seen;
        }

        boolean matches() {
            // A raw payload write bypassed the comparison; read the real projection instead.
            JSONObject raw = payload(this);
            if (raw.length() != 0) {
                equal = false;
                for (Iterator<String> keys = raw.keys(); keys.hasNext();) {
                    keys.next();
                    keys.remove();
                }
            }
            boolean result = equal && keys.size() == previous.length();
            previous = null;
            return result;
        }

        boolean record(JSONObject record, Bundlable object, boolean seen) {
            if (record == null || !object.getClass().getName().equals(record.opt(TYPE))) return false;
            if (!vanilla(object)) return !seen && same(record, store(object));
            start(record, seen);
            put(TYPE, object.getClass().getName());
            object.storeInBundle(this);
            return matches();
        }

        private Object field(String key) {
            if (!equal) return null;
            if (keys.contains(key)) { // Overwrites require observing the final real projection.
                equal = false;
                return null;
            }
            keys.add(key);
            return previous.opt(key);
        }

        @Override public void put(String key, boolean value) {
            if (equal) equal &= same(field(key), value || seen && "seen".equals(key));
        }
        @Override public void put(String key, int value) {
            if (equal) equal &= sameInt(field(key), value);
        }
        @Override public void put(String key, long value) {
            if (equal) equal &= sameLong(field(key), value);
        }
        @Override public void put(String key, float value) {
            if (equal) equal &= sameFloat(field(key), value);
        }
        @Override public void put(String key, String value) { if (equal && value != null) equal &= same(field(key), value); }
        @Override public void put(String key, Class value) { if (equal && value != null) equal &= same(field(key), value); }
        @Override public void put(String key, Enum<?> value) { if (value != null) put(key, value.name()); }
        @Override public void put(String key, Bundle value) { if (equal) equal &= same(field(key), payload(value)); }
        @Override public boolean remove(String key) { equal = false; return super.remove(key); }

        private JSONArray array(String key, int size) {
            if (!equal) return null;
            Object old = field(key);
            if (old instanceof JSONArray && ((JSONArray) old).length() == size) return (JSONArray) old;
            equal = false;
            return null;
        }

        @Override public void put(String key, int[] values) {
            JSONArray old = array(key, values.length);
            if (old != null) for (int i = 0; equal && i < values.length; i++) equal &= sameInt(old.opt(i), values[i]);
        }
        @Override public void put(String key, long[] values) {
            JSONArray old = array(key, values.length);
            if (old != null) for (int i = 0; equal && i < values.length; i++) equal &= sameLong(old.opt(i), values[i]);
        }
        @Override public void put(String key, float[] values) {
            JSONArray old = array(key, values.length);
            if (old != null) for (int i = 0; equal && i < values.length; i++) equal &= sameFloat(old.opt(i), values[i]);
        }
        @Override public void put(String key, boolean[] values) {
            JSONArray old = array(key, values.length);
            if (old != null) for (int i = 0; equal && i < values.length; i++) equal &= same(old.opt(i), values[i]);
        }
        @Override public void put(String key, String[] values) {
            JSONArray old = array(key, values.length);
            if (old != null) for (int i = 0; equal && i < values.length; i++) equal &= same(old.opt(i), values[i]);
        }
        @Override public void put(String key, Class[] values) {
            JSONArray old = array(key, values.length);
            if (old != null) for (int i = 0; equal && i < values.length; i++) equal &= same(old.opt(i), values[i].getName());
        }
        @Override public void put(String key, Bundlable object) {
            if (!equal || object == null) return;
            Object old = field(key);
            equal = equal && old instanceof JSONObject && child().record((JSONObject) old, object, false);
        }
        @Override public void put(String key, Collection<? extends Bundlable> values) {
            if (!equal) return;
            Object old = field(key);
            if (!(old instanceof JSONArray)) { equal = false; return; }
            JSONArray array = (JSONArray) old;
            int index = 0;
            for (Bundlable object : values) {
                if (object == null || Reflection.isMemberClass(object.getClass()) && !Reflection.isStatic(object.getClass())) continue;
                if (!child().record(array.optJSONObject(index++), object, false)) { equal = false; return; }
            }
            equal &= index == array.length();
        }

        private Match child() {
            if (child == null) child = new Match();
            return child;
        }

        private static boolean vanilla(Bundlable object) {
            // EscapeCrystal has an explicit mirror-only raw removal of its private stash.
            Class<?> type = object.getClass();
            return type.getName().startsWith("com.shatteredpixel.shatteredpixeldungeon.")
                    && !(object instanceof EscapeCrystal) && !(object instanceof ContentBundles.Content);
        }
    }

    private static boolean sameInt(Object old, int value) { return old instanceof Integer && (Integer) old == value; }
    private static boolean sameLong(Object old, long value) { return old instanceof Long && (Long) old == value; }
    private static boolean sameFloat(Object old, float value) {
        return old instanceof Double && Double.doubleToLongBits((Double) old) == Double.doubleToLongBits(value);
    }

    private static boolean same(Object a, Object b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a instanceof JSONObject && b instanceof JSONObject) {
            JSONObject left = (JSONObject) a, right = (JSONObject) b;
            if (left.length() != right.length()) return false;
            for (Iterator<String> keys = left.keys(); keys.hasNext();) {
                String key = keys.next();
                if (!same(left.opt(key), right.opt(key))) return false;
            }
            return true;
        }
        if (a instanceof JSONArray && b instanceof JSONArray) {
            JSONArray left = (JSONArray) a, right = (JSONArray) b;
            if (left.length() != right.length()) return false;
            for (int i = 0; i < left.length(); i++) if (!same(left.opt(i), right.opt(i))) return false;
            return true;
        }
        return a.equals(b);
    }

    private static JSONObject detach(JSONObject data) {
        JSONObject copy = new JSONObject();
        for (Iterator<String> keys = data.keys(); keys.hasNext();) {
            String key = keys.next();
            put(copy, key, detach(data.opt(key)));
        }
        return copy;
    }

    private static Object detach(Object value) {
        if (value instanceof JSONObject) return detach((JSONObject) value);
        if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value, copy = new JSONArray();
            for (int i = 0; i < array.length(); i++) copy.put(detach(array.opt(i)));
            return copy;
        }
        return value;
    }

    static JSONObject payload(Bundle bundle) { return ((BundlePayload) bundle).spdBridge$payload(); }

    private static void put(JSONObject data, String key, Object value) {
        try { data.put(key, value); }
        catch (JSONException failure) { throw new IllegalStateException("Could not store mirror " + key, failure); }
    }
}
