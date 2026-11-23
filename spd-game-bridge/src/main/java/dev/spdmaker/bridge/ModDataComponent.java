package dev.spdmaker.bridge;

import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModData;
import dev.spdmaker.api.Names;

import java.util.Objects;

/** The nested Bundle is retained even if its owning mods are not present. */
public final class ModDataComponent implements ModData {
    private static final String KEY = "spd_bridge.mod_data";
    private Bundle data;

    public void restore(Bundle parent) {
        data = parent.contains(KEY) ? parent.getBundle(KEY) : null;
        if (data != null && data.isNull()) data = null;
    }

    public void store(Bundle parent) {
        if (MirrorBundles.capturing()) return;
        if (data != null && ((BundlePayload) data).spdBridge$payload().length() != 0) parent.put(KEY, data);
    }

    @Override public String get(String key) {
        requireKey(key);
        return data != null && data.contains(key) ? data.getString(key) : null;
    }

    @Override public void put(String key, String value) {
        requireKey(key);
        Objects.requireNonNull(value, "value");
        if (data == null) data = new Bundle();
        data.put(key, value);
    }

    @Override public boolean remove(String key) {
        requireKey(key);
        return data != null && data.remove(key);
    }

    private static void requireKey(String key) {
        if (!Names.isQualifiedId(key)) throw new IllegalArgumentException("Invalid mod data key: " + key);
    }

    /** Implemented by Hero and Level via their bridge mixins. */
    public interface Holder {
        ModDataComponent spdBridge$modData();
    }
}
