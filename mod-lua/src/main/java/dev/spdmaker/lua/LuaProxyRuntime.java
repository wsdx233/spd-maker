package dev.spdmaker.lua;

import dev.spdmaker.api.ModState;
import dev.spdmaker.api.Names;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.json.JSONException;
import org.json.JSONObject;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.Varargs;
import org.squiddev.cobalt.function.LuaFunction;
import org.squiddev.cobalt.function.RegisteredFunction;

import static org.squiddev.cobalt.Constants.NIL;
import static org.squiddev.cobalt.Constants.NONE;
import static org.squiddev.cobalt.ValueFactory.valueOf;
import static org.squiddev.cobalt.ValueFactory.varargsOf;

/** Runtime ABI for the subclasses generated from the pinned game. Java objects retain no Lua VM for named classes. */
public final class LuaProxyRuntime {
    public static final String CLASS_KEY = "spd.lua.class_id";
    public static final String STATE_KEY = "spd.lua.state";
    public static final Object FALLBACK = new Object();
    private static volatile Map<String, Definition> definitions = Collections.emptyMap();

    private LuaProxyRuntime() { }

    public interface Instance {
        State spdLuaState();
        void spdLuaState(State state);
        Object spdLuaSuper(int slot, Object[] arguments);
    }

    public static Binding override(Instance self, int slot) {
        State state = self.spdLuaState();
        if (state == null) return null;
        Definition definition;
        if (state.id == null) {
            definition = state.adapter;
        } else {
            definition = definitions.get(state.id);
            if (definition != null && !definition.base.proxy.equals(self.getClass().getName())) return null;
        }
        if (definition == null) return null;
        Binding binding = definition.bindings[slot];
        return binding != null && (state.mirror ? binding.presentation && LuaMods.roomPresentation()
                : definition.sandbox.lowLevelAllowed()) ? binding : null;
    }

    public static Object invoke(Binding binding, Instance self, int slot, Object[] args) {
        LuaSandbox sandbox = binding.sandbox;
        State state = self.spdLuaState();
        boolean presentation = state != null && state.mirror;
        if (presentation ? !binding.presentation || !LuaMods.roomPresentation() : !sandbox.lowLevelAllowed()) return FALLBACK;
        Parent parent = binding.adapter ? null : new Parent(binding, self, slot, args);
        int offset = binding.adapter && !binding.adapterFunction ? 1 : 2;
        LuaValue[] inputs = new LuaValue[args.length + offset];
        inputs[0] = LuaJava.value(sandbox, self);
        if (offset == 2) inputs[1] = parent == null ? valueOf(binding.entry.name) : parent.handle();
        for (int i = 0; i < args.length; i++) {
            inputs[offset + i] = LuaJava.value(sandbox, args[i]);
        }
        try {
            Varargs input = varargsOf(inputs);
            Varargs result = presentation ? sandbox.present(binding.callback, input)
                    : sandbox.run(binding.callback, input, LuaSandbox.CALLBACK_TIMEOUT_MS);
            if (parent != null && parent.failure != null) throw parent.failure;
            Class<?> resultType = binding.entry.descriptor.endsWith(")V") ? void.class : binding.types().result;
            if (resultType == void.class) return null;
            if (result.count() == 0) return parent == null ? FALLBACK : parent.orFallback();
            return LuaJava.fromLua(result.first(), resultType);
        } catch (LuaError | RuntimeException error) {
            if (parent != null && parent.failure != null) throw parent.failure;
            LuaMods.report(sandbox.modId + " proxy " + binding.entry.name, error);
            return parent == null ? FALLBACK : parent.orFallback();
        } finally {
            if (parent != null) parent.expire();
        }
    }

    public static String classId(Object value) {
        State state = value instanceof Instance ? ((Instance) value).spdLuaState() : null;
        return state == null ? null : state.id;
    }

    public static boolean isMirror(Instance self) {
        State state = self.spdLuaState();
        return state != null && state.mirror;
    }

    /** Derive the type from a local declaration, never load a class named by the peer. */
    public static Class<?> mirrorType(String id, String type) {
        Definition definition = matchedDefinition(id, type);
        if (definition == null) return null;
        try { return definition.base.proxyClass(); }
        catch (ClassNotFoundException | LinkageError error) {
            throw new IllegalStateException("Cannot load the matched Lua class " + id, error);
        }
    }

    private static Definition matchedDefinition(String id, String type) {
        if (!Names.isQualifiedId(id)) return null;
        Definition definition = definitions.get(id);
        return definition != null && definition.sandbox.mode == LuaMultiplayerMode.BOTH_REQUIRED
                && definition.base.proxy.equals(type) ? definition : null;
    }

    public static boolean differentIds(Instance self, Object other) {
        return other instanceof Instance && !Objects.equals(classId(self), classId(other));
    }

    public static void copyState(Instance self, Object copy) {
        if (self.getClass().isInstance(copy) && ((Instance) copy).spdLuaState() == null && self.spdLuaState() != null) {
            State state = self.spdLuaState();
            ((Instance) copy).spdLuaState(new State(state.id, new LinkedHashMap<>(state.values), state.mirror));
        }
    }

    public static void writeBundle(Instance self, Object bundle) {
        State state = self.spdLuaState();
        if (state == null || state.id == null || state.mirror) return;
        if (LuaMods.inRoom()) {
            Definition definition = matchedDefinition(state.id, self.getClass().getName());
            if (definition == null || !definition.sandbox.lowLevelAllowed()) return;
        }
        // Tier 3 owns game classes in a child loader; the Lua VM lives in the APK loader.
        try {
            JSONObject data = new JSONObject(state.values);
            BundleIo io = BundleIo.forBundle(bundle);
            io.put.invoke(bundle, CLASS_KEY, state.id);
            io.put.invoke(bundle, STATE_KEY, data.toString());
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot store Lua class state", error);
        }
    }

    public static void readBundle(Instance self, Object bundle) {
        self.spdLuaState(null);
        boolean mirror = LuaMods.mirrorRestoring();
        try {
            BundleIo io = BundleIo.forBundle(bundle);
            String id = (String) io.get.invoke(bundle, CLASS_KEY);
            if (!Names.isQualifiedId(id)) return;
            String encoded = (String) io.get.invoke(bundle, STATE_KEY);
            if (mirror) {
                restoreMirrorState(self, id, encoded);
                return;
            }
            if (LuaMods.inRoom()) {
                Definition definition = matchedDefinition(id, self.getClass().getName());
                if (definition == null || !definition.sandbox.lowLevelAllowed()) return;
            }
            State state = new State(id, new LinkedHashMap<>(), false);
            self.spdLuaState(state); // Preserve the ID even on a damaged local save.
            if (!encoded.isEmpty()) readScalars(state, encoded);
        } catch (JSONException error) {
            LuaMods.report("Invalid saved Lua class state", error);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot restore Lua class state", error);
        }
    }

    /** Restore the scalar portion of a validated native record (also used by clipped blobs). */
    public static void restoreMirrorState(Instance self, String id, String encoded) {
        if (!LuaMods.roomPresentation() || matchedDefinition(id, self.getClass().getName()) == null) {
            throw new IllegalArgumentException("Unmatched mirrored Lua class: " + id);
        }
        State old = self.spdLuaState();
        if (old != null && old.mirror && id.equals(old.id) && encoded.equals(old.encoded)) return;
        State state = new State(id, new LinkedHashMap<>(), true);
        try {
            if (!flatState(encoded)) throw new JSONException("Expected flat Lua class state");
            readScalars(state, encoded);
        } catch (JSONException error) {
            throw new IllegalArgumentException("Invalid mirrored Lua class state: " + id, error);
        }
        state.encoded = encoded;
        self.spdLuaState(state);
    }

    private static void readScalars(State state, String encoded) throws JSONException {
        JSONObject values = new JSONObject(encoded);
        if (state.mirror && values.length() > ModState.MAX_ENTRIES) throw new JSONException("Too many Lua class state entries");
        for (java.util.Iterator<String> keys = values.keys(); keys.hasNext() && state.values.size() < ModState.MAX_ENTRIES;) {
            String key = keys.next();
            Object value = values.opt(key);
            if (!key.isEmpty() && utf8Length(key) <= ModState.MAX_KEY_BYTES && value instanceof String
                    && utf8Length((String) value) <= ModState.MAX_VALUE_BYTES) state.values.put(key, (String) value);
            else if (state.mirror) throw new JSONException("Invalid scalar in Lua class state");
        }
    }

    // The platform JSON parser recurses. Encoded state may only be a single object of strings.
    private static boolean flatState(String json) {
        if (json.length() < 2 || json.charAt(0) != '{' || json.charAt(json.length() - 1) != '}') return false;
        boolean quoted = false, escaped = false;
        for (int i = 1; i < json.length() - 1; i++) {
            char c = json.charAt(i);
            if (escaped) escaped = false;
            else if (quoted && c == '\\') escaped = true;
            else if (c == '"') quoted = !quoted;
            else if (!quoted && c != ':' && c != ',' && !Character.isWhitespace(c)) return false;
        }
        return !quoted;
    }

    private static final class BundleIo {
        private static volatile BundleIo cached;
        final Class<?> type;
        final Method put, get;

        BundleIo(Class<?> type) throws NoSuchMethodException {
            this.type = type;
            put = type.getMethod("put", String.class, String.class);
            get = type.getMethod("getString", String.class);
        }

        static BundleIo forBundle(Object bundle) throws NoSuchMethodException {
            BundleIo io = cached;
            if (io != null && io.type.isInstance(bundle)) return io;
            return cached = new BundleIo(bundle.getClass());
        }
    }

    private static int utf8Length(String value) { return value.getBytes(StandardCharsets.UTF_8).length; }

    static LuaTable state(LuaSandbox sandbox, LuaValue object) throws LuaError {
        if (!sandbox.presenting()) sandbox.useLowLevel();
        Object value = LuaJava.rawObject(object);
        State state = value instanceof Instance ? ((Instance) value).spdLuaState() : null;
        if (state == null || state.id == null) throw new LuaError("class_state expects a named Lua class instance");
        if (!state.id.startsWith(sandbox.modId + ':')) throw new LuaError("class_state belongs to another Lua mod");
        LuaTable table = new LuaTable();
        table.rawset("get", RegisteredFunction.of("class_state.get", (vm, receiver, key) -> {
            if (!sandbox.presenting()) sandbox.useLowLevel();
            String stored = state.values.get(stateKey(key));
            return stored == null ? NIL : valueOf(stored.getBytes(StandardCharsets.UTF_8));
        }).create());
        table.rawset("put", RegisteredFunction.ofV("class_state.put", (vm, args) -> {
            sandbox.useLowLevel();
            if (state.mirror) throw new LuaError("Mirrored Lua class state is read-only");
            String key = stateKey(args.arg(2));
            LuaValue next = args.arg(3);
            if (next.isNil()) {
                state.values.remove(key);
            } else {
                String stored = ScriptRuntime.scalar(next);
                if (!state.values.containsKey(key) && state.values.size() >= ModState.MAX_ENTRIES) {
                    throw new LuaError("too many proxy state entries");
                }
                state.values.put(key, stored);
            }
            return NONE;
        }).create());
        return table;
    }

    private static String stateKey(LuaValue value) throws LuaError {
        String key = LuaSandbox.utf8(value, ModState.MAX_KEY_BYTES, "proxy state key");
        if (key.isEmpty()) throw new LuaError("proxy state key cannot be empty");
        return key;
    }

    public static boolean isItem(String id) {
        Definition definition = definitions.get(id);
        return definition != null && definition.item && definition.sandbox.lowLevelAllowed();
    }

    public static Object newItem(String id) {
        Definition definition = definitions.get(id);
        if (definition == null || !definition.item || !definition.sandbox.lowLevelAllowed()) return null;
        try {
            return definition.create(NONE);
        } catch (LuaError | ReflectiveOperationException | RuntimeException e) {
            LuaMods.report(id + " proxy constructor", e);
            return null;
        }
    }

    static Object adapt(LuaSandbox sandbox, Class<?> type, LuaValue callbacks) throws LuaError, ReflectiveOperationException {
        Base base = Bases.ALL.get(type.getName());
        if (base == null || !base.adapter) throw new LuaError("No Lua callback adapter for " + type.getName());
        Definition definition = new Definition(sandbox, null, base, callbacks);
        Instance instance = (Instance) LuaJava.construct(base.proxyClass(), NONE);
        State state = new State(null, Collections.emptyMap(), false);
        state.adapter = definition;
        instance.spdLuaState(state);
        sandbox.trackUntilRetired(state);
        return instance;
    }

    /** A VM-local set of named classes, published only after the whole revision validates. */
    static final class Scope {
        final LuaSandbox sandbox;
        private final Map<String, Definition> staged = new LinkedHashMap<>();
        private boolean published;

        Scope(LuaSandbox sandbox) { this.sandbox = sandbox; }

        Definition declare(String localId, String baseName, LuaTable methods) throws LuaError {
            sandbox.useLowLevel();
            String id = sandbox.modId + ':' + localId;
            if (staged.containsKey(id)) throw new LuaError("duplicate Lua class: " + id);
            Base base = Bases.ALL.get(baseName.replace('/', '.'));
            if (base == null || base.adapter) throw new LuaError("No generated Lua base for " + baseName);
            Definition definition = new Definition(sandbox, id, base, methods);
            staged.put(id, definition);
            return definition;
        }

        void validateMultiplayer(LuaMultiplayerMode mode) throws LuaError {
            for (Definition definition : staged.values()) {
                if (!definition.base.name.equals("com.shatteredpixel.shatteredpixeldungeon.ui.Window")) {
                    throw new LuaError("multiplayer=" + mode.id + " cannot synchronize spd.class " + definition.id
                            + "; use both_required");
                }
            }
        }

        void publish() {
            synchronized (LuaProxyRuntime.class) {
                if (published) throw new IllegalStateException("Lua classes already published");
                published = true;
                if (staged.isEmpty()) return;
                Map<String, Definition> next = new HashMap<>(definitions);
                next.putAll(staged);
                definitions = next;
            }
        }

        void close() {
            synchronized (LuaProxyRuntime.class) {
                if (!published || staged.isEmpty()) return;
                Map<String, Definition> next = new HashMap<>(definitions);
                staged.forEach((id, definition) -> next.remove(id, definition));
                definitions = next;
                published = false;
            }
        }
    }

    public static final class State implements Runnable {
        final String id;
        final Map<String, String> values;
        final boolean mirror;
        String encoded; // Mirror blob density can change without replacing its Lua state.
        volatile Definition adapter;

        State(String id, Map<String, String> values, boolean mirror) {
            this.id = id;
            this.values = values;
            this.mirror = mirror;
        }
        @Override public void run() { adapter = null; }
    }

    static final class Definition {
        final LuaSandbox sandbox;
        final String id;
        final Base base;
        final boolean item;
        final Binding[] bindings;
        final LuaFunction init;

        Definition(LuaSandbox sandbox, String id, Base base, LuaValue methods) throws LuaError {
            this.sandbox = sandbox;
            this.id = id;
            this.base = base;
            this.bindings = new Binding[base.entries.size()];
            item = base.name.startsWith("com.shatteredpixel.shatteredpixeldungeon.items.");
            if (methods instanceof LuaTable) {
                LuaTable table = (LuaTable) methods;
                LuaValue initializer = table.rawget("__init");
                init = base.adapter || initializer.isNil() ? null : sandbox.callable(initializer, "__init must be callable");
                LuaValue key = NIL;
                while (!(key = table.next(key).first()).isNil()) {
                    String selector = key.checkString();
                    if (!base.adapter && selector.equals("__init")) continue;
                    Entry entry = base.entry(selector);
                    if (bindings[entry.slot] != null) throw new LuaError("duplicate proxy override: " + selector);
                    bindings[entry.slot] = new Binding(sandbox, base, entry,
                            sandbox.callable(table.rawget(key), selector + " must be callable"), false);
                }
            } else {
                init = null;
                LuaFunction callback = sandbox.callable(methods, "proxy callback must be callable or a method table");
                for (Entry entry : base.entries) bindings[entry.slot] = new Binding(sandbox, base, entry, callback, true);
            }
            for (Entry entry : base.entries) {
                if (!entry.hasSuper && bindings[entry.slot] == null) {
                    throw new LuaError("Missing abstract proxy override: " + entry.name + entry.descriptor);
                }
            }
        }

        LuaTable handle() {
            LuaTable table = new LuaTable();
            table.rawset("id", valueOf(id));
            table.rawset("new", RegisteredFunction.ofV("class.new", (vm, args) -> {
                sandbox.useLowLevel();
                if (definitions.get(id) != this) throw new LuaError("Lua class is not active: " + id);
                try { return LuaJava.value(sandbox, create(args.first() == table ? args.subargs(2) : args)); }
                catch (ReflectiveOperationException | LinkageError e) { throw new LuaError(e.toString()); }
            }).create());
            return table;
        }

        Object create(Varargs args) throws ReflectiveOperationException, LuaError {
            Instance instance = (Instance) LuaJava.construct(base.proxyClass(), args);
            instance.spdLuaState(new State(id, new LinkedHashMap<>(), false));
            if (init != null) sandbox.run(init, LuaJava.value(sandbox, instance), LuaSandbox.CALLBACK_TIMEOUT_MS);
            return instance;
        }
    }

    public static final class Binding {
        final LuaSandbox sandbox;
        final Entry entry;
        private volatile LuaJavaTypes signature;
        final LuaFunction callback;
        final boolean adapter, adapterFunction;
        final boolean presentation;

        Binding(LuaSandbox sandbox, Base base, Entry entry, LuaFunction callback, boolean adapterFunction) {
            this.sandbox = sandbox;
            this.entry = entry;
            this.callback = callback;
            this.adapter = base.adapter;
            this.adapterFunction = adapterFunction;
            presentation = !adapter && presentationMethod(entry.name);
        }

        LuaJavaTypes types() throws LuaError {
            LuaJavaTypes current = signature;
            if (current != null) return current;
            try { return signature = new LuaJavaTypes(entry.descriptor, LuaMods.gameLoader()); }
            catch (ClassNotFoundException | LinkageError error) { throw new LuaError(error.toString()); }
        }
    }

    private static boolean presentationMethod(String name) {
        switch (name) {
            case "name": case "desc": case "description": case "info": case "toString":
            case "image": case "glowing": case "status": case "actions": case "actionName": case "defaultAction":
            case "isIdentified": case "visiblyCursed": case "visiblyUpgraded": case "isUpgradable":
            case "sprite": case "icon": case "iconFadePercent": case "iconTextDisplay": case "tintIcon":
                return true;
            default: return false;
        }
    }

    private static final class Parent {
        final Binding binding;
        final int slot;
        Instance self;
        Object[] args;
        Object result;
        RuntimeException failure;
        boolean called;

        Parent(Binding binding, Instance self, int slot, Object[] args) {
            this.binding = binding;
            this.self = self;
            this.slot = slot;
            this.args = args;
        }

        Object orFallback() { return called ? result : FALLBACK; }

        void expire() {
            self = null;
            args = null;
            result = null;
            failure = null;
        }

        LuaFunction handle() {
            return RegisteredFunction.ofV("class.super", (vm, inputs) -> {
                if (self == null || !(binding.sandbox.lowLevelAllowed() || binding.sandbox.presenting())) {
                    throw new LuaError("super handle has expired");
                }
                if (!binding.entry.hasSuper) throw new LuaError("No superclass implementation for " + binding.entry.name);
                Object[] actual = args;
                if (inputs.count() != 0) {
                    Class<?>[] types = binding.types().parameters;
                    if (inputs.count() != types.length) throw new LuaError("Wrong number of super arguments");
                    actual = new Object[types.length];
                    for (int i = 0; i < types.length; i++) actual[i] = LuaJava.fromLua(inputs.arg(i + 1), types[i]);
                }
                called = true;
                try {
                    result = self.spdLuaSuper(slot, actual);
                    failure = null;
                } catch (RuntimeException error) {
                    failure = error;
                    throw error;
                }
                return LuaJava.value(binding.sandbox, result);
            }).create();
        }
    }

    private static final class Base {
        final String name, proxy;
        final boolean adapter;
        final List<Entry> entries = new ArrayList<>();

        Base(String name, String proxy) {
            this.name = name;
            this.proxy = proxy;
            adapter = name.endsWith(".CellSelector$Listener") || name.endsWith(".WndBag$ItemSelector");
        }

        Entry entry(String selector) throws LuaError {
            Entry found = null;
            for (Entry entry : entries) {
                if (selector.equals(entry.name + entry.descriptor)) return entry;
                if (!selector.equals(entry.name)) continue;
                if (found != null) throw new LuaError("Overloaded proxy method requires its JVM descriptor: " + selector);
                found = entry;
            }
            if (found == null) throw new LuaError("No overridable method " + name + '.' + selector);
            return found;
        }

        Class<?> proxyClass() throws ClassNotFoundException { return Class.forName(proxy, false, LuaMods.gameLoader()); }
    }

    private static final class Entry {
        final String name, descriptor;
        final boolean hasSuper;
        final int slot;

        Entry(String[] fields) {
            name = fields[2];
            descriptor = fields[3];
            hasSuper = Boolean.parseBoolean(fields[4]);
            slot = Integer.parseInt(fields[5]);
        }
    }

    private static final class Bases {
        static final Map<String, Base> ALL = load();

        private static Map<String, Base> load() {
            Map<String, Base> bases = new HashMap<>();
            try (InputStream stream = LuaProxyRuntime.class.getResourceAsStream("proxies.tsv")) {
                if (stream == null) throw new IOException("Missing generated proxies.tsv");
                BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
                for (String line; (line = reader.readLine()) != null;) {
                    String[] fields = line.split("\t", -1);
                    Base base = bases.computeIfAbsent(fields[0], name -> new Base(name, fields[1]));
                    Entry entry = new Entry(fields);
                    if (entry.slot != base.entries.size()) throw new IOException("Non-contiguous proxy slots for " + base.name);
                    base.entries.add(entry);
                }
            } catch (IOException error) {
                throw new IllegalStateException("Cannot load generated Lua proxies", error);
            }
            // Unambiguous short names are useful in Lua, without searching the game class path.
            Map<String, Base> lookup = new HashMap<>(bases);
            bases.forEach((name, base) -> lookup.put(name.substring(name.lastIndexOf('.') + 1), base));
            return lookup;
        }
    }
}
