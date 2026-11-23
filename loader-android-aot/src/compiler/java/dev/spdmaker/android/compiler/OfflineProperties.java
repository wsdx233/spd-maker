package dev.spdmaker.android.compiler;

import java.util.HashMap;
import java.util.Map;
import org.spongepowered.asm.service.IGlobalPropertyService;
import org.spongepowered.asm.service.IPropertyKey;

/** Fresh state per compiler class loader. */
public final class OfflineProperties implements IGlobalPropertyService {
    private final Map<String, Object> values = new HashMap<>();
    private static final class Key implements IPropertyKey {
        final String name;
        Key(String name) { this.name = name; }
    }
    @Override public IPropertyKey resolveKey(String name) { return new Key(name); }
    @Override @SuppressWarnings("unchecked") public <T> T getProperty(IPropertyKey key) {
        return (T) values.get(((Key) key).name);
    }
    @Override public void setProperty(IPropertyKey key, Object value) { values.put(((Key) key).name, value); }
    @Override public <T> T getProperty(IPropertyKey key, T fallback) {
        T value = getProperty(key);
        return value == null ? fallback : value;
    }
    @Override public String getPropertyString(IPropertyKey key, String fallback) {
        Object value = getProperty(key);
        return value == null ? fallback : value.toString();
    }
}
