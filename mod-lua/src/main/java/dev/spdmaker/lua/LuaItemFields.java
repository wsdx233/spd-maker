package dev.spdmaker.lua;

import dev.spdmaker.api.Names;
import dev.spdmaker.api.item.ItemSpec;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ItemHandle;
import dev.spdmaker.api.world.Targeting;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaNumber;
import org.squiddev.cobalt.LuaString;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Entry-only decoder. Only known immutable structural values enter the hot reload identity. */
final class LuaItemFields {
    private final String modId, label;
    private final Set<String> resources;
    private final LuaTable fields;
    private final LuaEvents.Callbacks callbacks;
    private final Map<String, Object> shape = new LinkedHashMap<>();

    LuaItemFields(String modId, String label, LuaValue value, Set<String> resources,
                  LuaEvents.Callbacks callbacks) throws LuaError {
        this.modId = modId;
        this.label = label;
        this.fields = value.checkTable();
        this.resources = resources;
        this.callbacks = callbacks;
    }

    LuaValue value(String key) {
        if (!shape.containsKey(key)) shape.put(key, null);
        return fields.rawget(key);
    }

    void structure(String key, Object normalized) {
        shape.put(key, normalized);
    }

    LuaItemFields child(String key, LuaValue value) throws LuaError {
        return new LuaItemFields(modId, label + '.' + key, value, resources, callbacks);
    }

    String text(String key, String fallback) throws LuaError {
        LuaValue value = value(key);
        String result = value.isNil() ? fallback : LuaSandbox.utf8(value, 1024, key);
        structure(key, result);
        return result;
    }

    String id(String key, String fallback) throws LuaError {
        LuaValue value = value(key);
        String result = value.isNil() ? fallback : qualify(value);
        structure(key, result);
        return result;
    }

    String qualify(LuaValue value) throws LuaError {
        return qualify(modId, value);
    }

    static String qualify(String modId, LuaValue value) throws LuaError {
        String text = LuaSandbox.utf8(value, 257, "content id");
        if (text.indexOf(':') < 0) return modId + ':' + ScriptRuntime.localId(value);
        if (!Names.isQualifiedId(text)) throw new LuaError("invalid content id: " + text);
        return text;
    }

    int integer(String key, int fallback, int min, int max) throws LuaError {
        LuaValue value = value(key);
        int result = value.isNil() ? fallback : ScriptRuntime.integer(value, min, max, key);
        structure(key, result);
        return result;
    }

    float number(String key, float fallback, float min, float max) throws LuaError {
        LuaValue value = value(key);
        float result = value.isNil() ? fallback : LuaHandles.number(value, min, max, key);
        structure(key, result);
        return result;
    }

    boolean bool(String key, boolean fallback) throws LuaError {
        LuaValue value = value(key);
        boolean result = value.isNil() ? fallback : LuaHandles.bool(value, key);
        structure(key, result);
        return result;
    }

    <E extends Enum<E>> E choice(String key, E fallback, Class<E> type) throws LuaError {
        String raw = text(key, null);
        E result;
        try {
            result = raw == null ? fallback : Enum.valueOf(type, raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new LuaError("unknown " + key + ": " + raw);
        }
        structure(key, result);
        return result;
    }

    List<LuaValue> array(String key, int max) throws LuaError {
        LuaValue value = value(key);
        if (value.isNil()) return Collections.emptyList();
        LuaTable t = value.checkTable();
        int size = t.size();
        if (size > max) throw new LuaError(key + " has too many entries");
        List<LuaValue> result = new ArrayList<>(size);
        for (int i = 1; i <= size; i++) {
            LuaValue element = t.rawget(i);
            if (element.isNil()) throw new LuaError(key + " must be a dense array");
            result.add(element);
        }
        return result;
    }

    String resource(String key, String fallback) throws LuaError {
        LuaValue value = value(key);
        String result = value.isNil() ? fallback : ScriptRuntime.path(value);
        if (result != null) resources.add(result);
        structure(key, result);
        return result;
    }

    LuaFunction callback(String key) throws LuaError {
        LuaValue value = value(key);
        if (value.isNil()) return null;
        return callbacks.callable(value, key + " must be a Lua function or callable value");
    }

    LuaValue invoke(LuaFunction fn, ActionContext context, Object... args) {
        return callbacks.content(label, fn, context, args);
    }

    LuaValue invokeWithContext(LuaFunction fn, ActionContext context, Object... args) {
        return callbacks.content(label, fn, context, true, args);
    }

    ItemSpec.Effect effect(String key) throws LuaError {
        LuaFunction fn = callback(key);
        return fn == null ? null : (ctx, hero, item) -> invoke(fn, ctx, hero, item);
    }

    void common(ItemSpec.Builder<?> builder) throws LuaError {
        String texture = resource("texture", null);
        if (texture != null && !texture.endsWith(".png")) throw new LuaError("texture must end in .png");
        Targeting targeting = choice("targeting", Targeting.NONE, Targeting.class);
        builder.texture(texture).dropWeight(integer("drop_weight", 0, 0, 10_000))
                .shopWeight(integer("shop_weight", 0, 0, 10_000)).price(integer("price", -1, 0, 1_000_000))
                .alchemyEnergy(integer("alchemy_energy", -1, 0, 1_000_000)).targeting(targeting);
        LuaFunction filter = callback("item_filter");
        if (filter != null) {
            if (targeting != Targeting.ITEM) throw new LuaError("item_filter requires item targeting");
            builder.itemFilter(item -> {
                LuaValue result = invoke(filter, null, item);
                return result instanceof org.squiddev.cobalt.LuaBoolean && result.toBoolean();
            });
        }
    }

    Map<String, Object> finish() throws LuaError {
        LuaValue key = org.squiddev.cobalt.Constants.NIL;
        for (;;) {
            key = fields.next(key).first();
            if (key.isNil()) return Collections.unmodifiableMap(new LinkedHashMap<>(shape));
            String name = key instanceof LuaString && ((LuaString) key).length() <= 128 ? key.toString() : null;
            if (name == null || !shape.containsKey(name)) {
                LuaMods.warn(modId + ' ' + label, "unknown " + label + " field: "
                        + (name == null ? "<" + key.typeName() + " key>" : name));
                continue;
            }
            LuaValue value = fields.rawget(key);
            if (shape.get(name) == null && value instanceof LuaNumber) {
                structure(name, value.toDouble());
            }
        }
    }
}
