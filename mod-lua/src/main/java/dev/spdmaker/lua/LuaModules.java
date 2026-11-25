package dev.spdmaker.lua;

import dev.spdmaker.api.Names;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaState;
import org.squiddev.cobalt.LuaThread;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.UnwindThrowable;
import org.squiddev.cobalt.Varargs;
import org.squiddev.cobalt.compiler.CompileException;
import org.squiddev.cobalt.debug.DebugFrame;
import org.squiddev.cobalt.function.Dispatch;
import org.squiddev.cobalt.function.LuaFunction;
import org.squiddev.cobalt.function.RegisteredFunction;
import org.squiddev.cobalt.function.ResumableVarArgFunction;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import static org.squiddev.cobalt.Constants.NONE;
import static org.squiddev.cobalt.Constants.TRUE;
import static org.squiddev.cobalt.ValueFactory.valueOf;

/** The only module searcher: immutable script bytes from this revision's LuaPack. */
final class LuaModules {
    @FunctionalInterface interface EntryCheck { void check(Varargs args) throws LuaError; }

    private final LuaSandbox sandbox;
    private final LuaPack pack;
    private final String entry;
    private final Map<String, LuaValue> results = new HashMap<>();
    private final Set<String> charged = new HashSet<>();
    private final Map<LuaThread, Set<String>> loading = new WeakHashMap<>();
    private int remaining;

    LuaModules(LuaSandbox sandbox, LuaPack pack, String entry, int entryBytes) {
        this.sandbox = sandbox;
        this.pack = pack;
        this.entry = entry;
        charged.add(entry);
        remaining = LuaSandbox.SOURCE_BYTES - entryBytes;
    }

    LuaFunction require() { return RegisteredFunction.ofFactory("require", () -> new Loader(true, null)).create(); }

    LuaFunction include(EntryCheck check) {
        return RegisteredFunction.ofFactory("include", () -> new Loader(false, check)).create();
    }

    void abandon(LuaThread thread) { loading.remove(thread); }

    private String requirePath(String name) throws LuaError {
        if (!Names.isResourcePath(name)) throw new LuaError("invalid resource path for require: " + name);
        if (name.endsWith(".lua")) return name;
        String stem = name.indexOf('/') < 0 ? name.replace('.', '/') : name;
        if (!Names.isResourcePath(stem)) throw new LuaError("invalid resource path for require: " + name);
        String path = stem + ".lua";
        if (!pack.exists(path) && pack.exists(stem + "/init.lua")) return stem + "/init.lua";
        return path;
    }

    private final class Loader extends ResumableVarArgFunction<Call> {
        final boolean cached;
        final EntryCheck entryCheck;

        Loader(boolean cached, EntryCheck entryCheck) { this.cached = cached; this.entryCheck = entryCheck; }

        @Override protected Varargs invoke(LuaState state, DebugFrame frame, Varargs args) throws LuaError, UnwindThrowable {
            String api = cached ? "require" : "spd.include";
            if (entryCheck != null) entryCheck.check(args);
            if (pack == null) throw new LuaError(api + " requires a Lua pack");
            sandbox.checkpoint();
            String requested = LuaSandbox.utf8(args.first(), 1024, "resource path");
            String path = cached ? requirePath(requested) : ScriptRuntime.path(args.first());
            LuaValue previous = cached ? results.get(path) : null;
            if (previous != null) return previous;
            if (entry.equals(path)) throw cycle(path);
            for (Set<String> active : loading.values()) if (active.contains(path)) throw cycle(path);
            LuaFunction chunk;
            try {
                byte[] source = pack.script(path);
                if (!charged.contains(path)) {
                    if (source.length > remaining) throw new LuaError("total Lua source exceeds 16 MiB");
                    remaining -= source.length;
                    charged.add(path);
                }
                chunk = sandbox.load(path, source);
            } catch (IOException | CompileException e) {
                throw new LuaError(api + ' ' + path + ": " + e.getMessage());
            } catch (StackOverflowError e) {
                throw new LuaError(api + ' ' + path + ": source nesting is too deep");
            }
            LuaThread owner = state.getCurrentThread();
            loading.computeIfAbsent(owner, ignored -> new HashSet<>()).add(path);
            Call call = new Call(frame, owner, path);
            frame.state = call;
            frame.flags |= DebugFrame.FLAG_YPCALL;
            try {
                return resume(state, call, Dispatch.invoke(state, chunk, cached ? valueOf(requested) : NONE));
            } catch (LuaError | RuntimeException | VirtualMachineError error) {
                return resumeError(state, call, LuaError.wrap(error));
            }
        }

        private LuaError cycle(String path) {
            return new LuaError("cyclic Lua " + (cached ? "require" : "include") + " or module already loading: " + path);
        }

        @Override public Varargs resume(LuaState state, Call call, Varargs values) {
            finish(call);
            if (!cached) return values;
            LuaValue value = values.first();
            if (value.isNil()) value = TRUE;
            results.put(call.path, value);
            return value;
        }

        @Override public Varargs resumeError(LuaState state, Call call, LuaError error) throws LuaError {
            finish(call);
            error.fillTraceback(state);
            throw error;
        }

        private void finish(Call call) {
            call.frame.flags &= ~DebugFrame.FLAG_YPCALL;
            Set<String> paths = loading.get(call.thread);
            paths.remove(call.path);
            if (paths.isEmpty()) loading.remove(call.thread);
        }
    }

    private static final class Call {
        final DebugFrame frame;
        final LuaThread thread;
        final String path;

        Call(DebugFrame frame, LuaThread thread, String path) {
            this.frame = frame;
            this.thread = thread;
            this.path = path;
        }
    }
}
