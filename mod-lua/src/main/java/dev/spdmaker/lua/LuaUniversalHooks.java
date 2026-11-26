package dev.spdmaker.lua;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaString;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.Varargs;
import org.squiddev.cobalt.function.LuaFunction;
import org.squiddev.cobalt.function.RegisteredFunction;

import static org.squiddev.cobalt.Constants.NONE;
import static org.squiddev.cobalt.ValueFactory.valueOf;
import static org.squiddev.cobalt.ValueFactory.varargsOf;

/** Runtime ABI of generated call sites. The false branch only reads the published guard array. */
public final class LuaUniversalHooks {
    private static final Index INDEX = new Index();
    public static volatile boolean[] ACTIVE = new boolean[INDEX.size];
    private static volatile Handle[][] slots = new Handle[INDEX.size][];

    private LuaUniversalHooks() { }

    public static Context before(int id, Object self, Object[] args) {
        Handle[] listeners = slots[id];
        if (listeners == null) return null;
        Context context = null;
        for (Handle listener : listeners) {
            if (!listener.enabled()) continue;
            if (context == null) context = new Context(listeners, self, args);
            if (listener.before != null) listener.before(context);
            if (context.cancelled) break;
        }
        return context;
    }

    public static Object after(Context context, Object result) {
        for (Handle listener : context.listeners) {
            if (listener.after != null && listener.enabled()) result = listener.after(context, result);
        }
        return result;
    }

    public static int methodId(String owner, String name, String descriptor) {
        return INDEX.resolve(owner, name, descriptor).id;
    }

    private static synchronized void update(List<Handle> changes, boolean add) {
        if (changes.isEmpty()) return;
        Handle[][] next = slots.clone();
        boolean[] flags = ACTIVE.clone();
        for (Handle handle : changes) {
            int id = handle.entry.id;
            Handle[] current = next[id];
            if (add) {
                int length = current == null ? 0 : current.length;
                Handle[] listeners = length == 0 ? new Handle[1] : Arrays.copyOf(current, length + 1);
                listeners[length] = handle;
                next[id] = listeners;
            } else if (current != null) {
                for (int i = 0; i < current.length; i++) {
                    if (current[i] != handle) continue;
                    Handle[] listeners = current.length == 1 ? null : new Handle[current.length - 1];
                    if (listeners != null) {
                        System.arraycopy(current, 0, listeners, 0, i);
                        System.arraycopy(current, i + 1, listeners, i, listeners.length - i);
                    }
                    next[id] = listeners;
                    break;
                }
            }
            flags[id] = next[id] != null;
        }
        slots = next;
        ACTIVE = flags;
    }

    /** One revision's registrations. Compiling or validating a candidate never flips a guard. */
    static final class Scope {
        final LuaSandbox sandbox;
        private final List<Handle> handles = new ArrayList<>();
        private boolean published, closed;

        Scope(LuaSandbox sandbox) { this.sandbox = sandbox; }

        synchronized LuaTable declare(Varargs args, boolean entryScript) throws LuaError {
            if (closed || !entryScript && !published) throw new LuaError("Lua revision is not active");
            if (args.count() < 3 || args.count() > 5) {
                throw new LuaError("spd.hook_method expects class, method, [descriptor], callbacks");
            }
            sandbox.useLowLevel();
            String owner = args.arg(1).checkString(), name = args.arg(2).checkString();
            int index = args.arg(3) instanceof LuaString || args.arg(3).isNil() && args.count() >= 4 ? 4 : 3;
            String descriptor = index == 4 && !args.arg(3).isNil() ? args.arg(3).checkString() : null;
            LuaValue callback = args.arg(index);
            LuaValue pre, post;
            if (callback instanceof LuaTable && args.count() == index) {
                pre = ((LuaTable) callback).rawget("before");
                post = ((LuaTable) callback).rawget("after");
            } else {
                pre = callback;
                post = args.arg(index + 1);
            }
            LuaFunction before = pre.isNil() ? null : sandbox.callable(pre, "before must be callable");
            LuaFunction after = post.isNil() ? null : sandbox.callable(post, "after must be callable");
            if (before == null && after == null) throw new LuaError("A method hook needs before or after");
            try {
                Entry entry = INDEX.resolve(owner, name, descriptor);
                Handle handle = new Handle(this, entry, before, after);
                handles.add(handle);
                if (published) update(java.util.Collections.singletonList(handle), true);
                LuaTable result = new LuaTable();
                result.rawset("id", valueOf(entry.id));
                result.rawset("close", RegisteredFunction.ofV("hook_method.close", (vm, ignored) -> {
                    remove(handle);
                    return NONE;
                }).create());
                return result;
            } catch (IllegalArgumentException error) {
                throw new LuaError(error.getMessage());
            }
        }

        synchronized void publish() {
            if (closed || published) throw new IllegalStateException("Cannot publish the Lua hook scope");
            published = true;
            update(handles, true);
        }

        synchronized void close() {
            if (closed) return;
            closed = true;
            for (Handle handle : handles) handle.closed = true;
            if (published) update(handles, false);
            handles.clear();
        }

        private synchronized void remove(Handle handle) {
            if (!handles.remove(handle)) return;
            handle.closed = true;
            if (published) update(java.util.Collections.singletonList(handle), false);
        }
    }

    public static final class Context {
        private final Handle[] listeners;
        private final Object self;
        public final Object[] args;
        public boolean cancelled;
        public Object returnValue;

        private Context(Handle[] listeners, Object self, Object[] args) {
            this.listeners = listeners;
            this.self = self;
            this.args = args;
        }
    }

    private static final class Handle {
        final Scope scope;
        final Entry entry;
        private volatile LuaJavaTypes signature;
        final LuaFunction before, after;
        volatile boolean closed;

        Handle(Scope scope, Entry entry, LuaFunction before, LuaFunction after) {
            this.scope = scope;
            this.entry = entry;
            this.before = before;
            this.after = after;
        }

        LuaJavaTypes types() throws LuaError {
            LuaJavaTypes current = signature;
            if (current != null) return current;
            try { return signature = new LuaJavaTypes(entry.descriptor, LuaMods.gameLoader()); }
            catch (ClassNotFoundException | LinkageError error) { throw new LuaError(error.toString()); }
        }

        boolean enabled() { return !closed && scope.sandbox.lowLevelAllowed(); }

        void before(Context context) {
            Edits edits = new Edits(this, context);
            try {
                scope.sandbox.run(before, inputs(context, edits.table()), LuaSandbox.CALLBACK_TIMEOUT_MS);
                if (edits.args != null) System.arraycopy(edits.args, 0, context.args, 0, context.args.length);
                context.cancelled = edits.cancelled;
                context.returnValue = edits.result;
            } catch (LuaError | RuntimeException error) {
                failed("before", error);
            } finally {
                edits.context = null;
                edits.args = null;
            }
        }

        Object after(Context context, Object original) {
            try {
                Varargs result = scope.sandbox.run(after, inputs(context, LuaJava.value(scope.sandbox, original)), LuaSandbox.CALLBACK_TIMEOUT_MS);
                if (result.count() != 0) {
                    Class<?> type = types().result;
                    if (type != void.class) return LuaJava.fromLua(result.first(), type);
                }
            } catch (LuaError | RuntimeException error) {
                failed("after", error);
            }
            return original;
        }

        private Varargs inputs(Context context, LuaValue second) {
            LuaSandbox sandbox = scope.sandbox;
            LuaValue[] values = new LuaValue[context.args.length + 2];
            values[0] = LuaJava.value(sandbox, context.self);
            values[1] = second;
            for (int i = 0; i < context.args.length; i++) values[i + 2] = LuaJava.value(sandbox, context.args[i]);
            return varargsOf(values);
        }

        private void failed(String stage, Throwable error) {
            LuaMods.report(scope.sandbox.modId + " hook " + entry.owner + '.' + entry.name + ' ' + stage, error);
        }
    }

    private static final class Edits {
        final Handle handle;
        Context context;
        Object[] args;
        Object result;
        boolean cancelled;

        Edits(Handle handle, Context context) { this.handle = handle; this.context = context; }

        LuaTable table() {
            LuaTable table = new LuaTable();
            table.rawset("get", RegisteredFunction.of("hook.get", (vm, self, index) -> {
                int i = index(index);
                return LuaJava.value(handle.scope.sandbox, (args == null ? context.args : args)[i]);
            }).create());
            table.rawset("set", RegisteredFunction.ofV("hook.set", (vm, inputs) -> {
                int i = index(inputs.arg(2));
                Object value = LuaJava.fromLua(inputs.arg(3), handle.types().parameters[i]);
                if (args == null) args = context.args.clone();
                args[i] = value;
                return NONE;
            }).create());
            table.rawset("cancel", RegisteredFunction.ofV("hook.cancel", (vm, inputs) -> {
                checkOpen();
                result = LuaJava.fromLua(inputs.arg(2), handle.types().result);
                cancelled = true;
                return NONE;
            }).create());
            return table;
        }

        private void checkOpen() throws LuaError {
            if (context == null) throw new LuaError("Method hook context has expired");
        }

        private int index(LuaValue value) throws LuaError {
            checkOpen();
            return ScriptRuntime.integer(value, 1, context.args.length, "hook argument index") - 1;
        }
    }

    private static final class Entry {
        final int id;
        final String owner, name, descriptor;

        Entry(String[] fields) {
            id = Integer.parseInt(fields[0]);
            owner = fields[1];
            name = fields[2];
            descriptor = fields[3];
        }
    }

    private static final class Index {
        final int size;
        final Map<String, List<Entry>> byName = new HashMap<>();

        Index() {
            int expected = 1;
            try (InputStream stream = LuaUniversalHooks.class.getResourceAsStream("universal-methods.tsv")) {
                if (stream == null) throw new IOException("Missing generated universal-methods.tsv");
                BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
                for (String line; (line = reader.readLine()) != null;) {
                    Entry entry = new Entry(line.split("\t", -1));
                    if (entry.id != expected++) throw new IOException("Non-contiguous universal method index");
                    byName.computeIfAbsent(entry.owner + '#' + entry.name, ignored -> new ArrayList<>()).add(entry);
                }
            } catch (IOException error) {
                throw new IllegalStateException("Cannot load Lua method index", error);
            }
            size = expected;
        }

        Entry resolve(String owner, String name, String descriptor) {
            List<Entry> methods = byName.get(owner.replace('.', '/') + '#' + name);
            if (methods != null) {
                if (descriptor == null) {
                    if (methods.size() == 1) return methods.get(0);
                    throw new IllegalArgumentException("Overloaded method requires a JVM descriptor: " + owner + '.' + name);
                }
                for (Entry entry : methods) if (entry.descriptor.equals(descriptor)) return entry;
            }
            throw new IllegalArgumentException("Method is not in the build's Lua hook index: " + owner + '.' + name
                    + (descriptor == null ? "" : descriptor));
        }
    }
}
