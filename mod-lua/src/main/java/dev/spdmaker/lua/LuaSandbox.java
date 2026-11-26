package dev.spdmaker.lua;

import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaState;
import org.squiddev.cobalt.LuaString;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaThread;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.SpdLuaThreads;
import org.squiddev.cobalt.UnwindThrowable;
import org.squiddev.cobalt.Varargs;
import org.squiddev.cobalt.compiler.CompileException;
import org.squiddev.cobalt.compiler.LoadState;
import org.squiddev.cobalt.compiler.LuaBytecodeFormat;
import org.squiddev.cobalt.debug.DebugFrame;
import org.squiddev.cobalt.debug.DebugHook;
import org.squiddev.cobalt.debug.DebugState;
import org.squiddev.cobalt.function.Dispatch;
import org.squiddev.cobalt.function.LuaClosure;
import org.squiddev.cobalt.function.LuaFunction;
import org.squiddev.cobalt.function.RegisteredFunction;
import org.squiddev.cobalt.function.ResumableVarArgFunction;
import org.squiddev.cobalt.lib.Bit32Lib;
import org.squiddev.cobalt.lib.CoreLibraries;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.TimeUnit;

import static org.squiddev.cobalt.Constants.CALL;
import static org.squiddev.cobalt.Constants.FALSE;
import static org.squiddev.cobalt.Constants.NONE;
import static org.squiddev.cobalt.Constants.TRUE;
import static org.squiddev.cobalt.ValueFactory.valueOf;
import static org.squiddev.cobalt.ValueFactory.varargsOf;

/** Owns one mod's Cobalt VM and the host-only execution deadline. */
final class LuaSandbox {
    static final int SOURCE_BYTES = 16 * 1024 * 1024;
    static final long ENTRY_TIMEOUT_MS = 30_000;
    static final long CALLBACK_TIMEOUT_MS = 5_000;
    private static final int CHECK_INTERVAL = 20_000;
    private static final int MAX_REENTRANCY = 16;
    private static volatile long timeoutOverrideMs = -1;
    private static final ThreadLocal<LuaSandbox> PRESENTING = new ThreadLocal<>();

    final String modId;
    final LuaMultiplayerMode mode;
    private final Object lifetime = new Object();
    private final List<Runnable> cleanups = new ArrayList<>();
    private final Set<Runnable> callbacks = Collections.newSetFromMap(new WeakHashMap<>());
    private volatile boolean lowLevelUsed;
    private volatile boolean retired;
    private final LuaState state = new LuaState();
    final LuaTable env = state.globals();
    private final LuaTable time;
    private final LuaTable json;
    private final Set<LuaThread> abandoned = Collections.newSetFromMap(new WeakHashMap<>());
    private Invocation active;
    private Abort timeout;
    private LuaModules modules;

    private final DebugHook watchdog = new DebugHook() {
        @Override public void onCount(LuaState vm, DebugState debug, DebugFrame frame) {
            checkpoint();
        }
    };

    LuaSandbox(String modId) throws LuaError {
        this(modId, null);
    }

    LuaSandbox(String modId, LuaMultiplayerMode mode) throws LuaError {
        this.modId = modId;
        this.mode = mode;
        // Never install SystemBaseLib (loadfile/dofile/host I/O), or a bytecode format.
        CoreLibraries.debugGlobals(state);
        Bit32Lib.add(state);
        // Dump to memory without enabling binary loads or accessing any host files.
        env.rawget("string").checkTable().rawset("dump", RegisteredFunction.of("dump", (vm, function, strip) -> {
            if (!(function instanceof LuaClosure)) throw new LuaError("string.dump needs a Lua closure");
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try {
                LuaBytecodeFormat.instance().writeFunction(bytes, ((LuaClosure) function).getPrototype(), strip.toBoolean());
                return valueOf(bytes.toByteArray());
            } catch (IOException e) {
                throw new LuaError("could not dump Lua closure: " + e.getMessage());
            }
        }).create());
        LuaTable debug = env.rawget("debug").checkTable();
        LuaTable diagnostics = new LuaTable();
        diagnostics.rawset("traceback", debug.rawget("traceback"));
        diagnostics.rawset("getinfo", debug.rawget("getinfo"));
        env.rawset("debug", diagnostics);
        // LibFunction also stores libraries in Cobalt's internal _LOADED registry.
        state.registry().getSubTable(valueOf("_LOADED")).rawset("debug", diagnostics);
        env.rawset("print", RegisteredFunction.ofFactory("print", () -> new Print(modId)).create());
        installCoroutines();
        time = readOnlyTime();
        json = LuaJson.library(this);
    }

    boolean usesLowLevel() { return lowLevelUsed; }
    boolean lowLevelAllowed() { return !retired && LuaMods.lowLevelAllowed(mode); }
    boolean javaAllowed() { return LuaMods.reflectionEnabled() && lowLevelAllowed(); }
    boolean presenting() { return !retired && PRESENTING.get() == this; }
    boolean callbacksAllowed() {
        return mode == null && !lowLevelUsed ? !retired && LuaMods.legacyCallbacksAllowed() : lowLevelAllowed();
    }

    Varargs present(LuaFunction function, Varargs args) throws LuaError {
        LuaSandbox previous = PRESENTING.get();
        PRESENTING.set(this);
        try { return run(function, args, CALLBACK_TIMEOUT_MS); }
        finally {
            if (previous == null) PRESENTING.remove();
            else PRESENTING.set(previous);
        }
    }

    void useLowLevel() throws LuaError {
        lowLevelUsed = true;
        if (!lowLevelAllowed()) throw new LuaError("Low-level Lua is disabled in this room or revision");
    }

    void checkJava() throws LuaError {
        if (!LuaMods.reflectionEnabled()) throw new LuaError("Java reflection is disabled for this instance");
        if (!presenting()) useLowLevel();
    }

    void onRetire(Runnable cleanup) {
        synchronized (lifetime) {
            if (!retired) { cleanups.add(cleanup); return; }
        }
        cleanup.run();
    }

    // The game may keep a callback after its Lua revision ends; release its VM at retirement.
    void trackUntilRetired(Runnable callback) {
        synchronized (lifetime) {
            if (!retired) { callbacks.add(callback); return; }
        }
        callback.run();
    }

    void retire() {
        List<Runnable> closing;
        synchronized (lifetime) {
            if (retired) return;
            retired = true;
            closing = new ArrayList<>(cleanups);
            closing.addAll(callbacks);
            cleanups.clear();
            callbacks.clear();
        }
        for (Runnable cleanup : closing) cleanup.run();
    }

    static void setTimeoutMillis(long millis) {
        if (millis < -1) throw new IllegalArgumentException("Lua timeout must be -1, 0, or positive milliseconds");
        timeoutOverrideMs = millis;
    }

    LuaTable utilities() {
        LuaTable spd = new LuaTable();
        spd.rawset("time", time);
        spd.rawset("json", json);
        return spd;
    }

    LuaState state() { return state; }
    int depth() { return active == null ? 0 : active.depth; }

    LuaModules installModules(LuaPack pack, String entry, int entryBytes) {
        modules = new LuaModules(this, pack, entry, entryBytes);
        env.rawset("require", modules.require());
        return modules;
    }

    LuaFunction load(String name, byte[] bytes) throws IOException, CompileException, LuaError {
        try {
            StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes));
        } catch (CharacterCodingException e) {
            throw new IOException("source is not valid UTF-8", e);
        }
        int offset = bytes.length >= 3 && bytes[0] == (byte) 0xef && bytes[1] == (byte) 0xbb
                && bytes[2] == (byte) 0xbf ? 3 : 0;
        if (bytes.length > offset && bytes[offset] == 0x1b) throw new IOException("binary Lua is not allowed");
        for (byte b : bytes) {
            if (b == 0) throw new IOException("NUL is not allowed in Lua source");
        }
        return LoadState.load(state, new ByteArrayInputStream(bytes, offset, bytes.length - offset), "=" + name, env);
    }

    synchronized Varargs run(LuaFunction function, Varargs args, long defaultTimeoutMs) throws LuaError {
        if (retired) throw new LuaError("Lua revision is retired");
        Invocation parent = active;
        if (parent != null && parent.depth >= MAX_REENTRANCY) throw new LuaError("Lua callback nesting limit exceeded");
        long override = timeoutOverrideMs;
        long millis = override < 0 ? defaultTimeoutMs : override;
        long now = System.nanoTime();
        // Keep the interval below 2^63 so subtraction works across nanoTime wraparound.
        long remaining = millis == 0 ? Long.MAX_VALUE : Math.min(TimeUnit.MILLISECONDS.toNanos(millis), Long.MAX_VALUE / 2);
        if (parent != null && parent.timed) remaining = Math.min(remaining, parent.deadline - now);
        LuaThread previous = state.getCurrentThread();
        LuaThread root = parent == null ? state.getMainThread() : new LuaThread(state, function);
        Invocation invocation = new Invocation(parent, root, remaining != Long.MAX_VALUE, now + remaining);
        active = invocation;
        root.getDebugState().setHook(watchdog, false, false, false, CHECK_INTERVAL);
        try {
            checkpoint();
            // runMain on an already active thread can unwind the caller's frames and error handlers.
            // A fresh logical root uses the same globals and upvalues without disturbing the caller.
            Varargs result = parent == null ? LuaThread.runMain(state, function, args) : LuaThread.run(root, args);
            checkpoint();
            if (result == null) throw new LuaError("script suspended unexpectedly");
            return result;
        } catch (Abort abort) {
            if (abort != timeout || parent != null) throw abort;
            throw abort.error;
        } finally {
            // A host abort bypasses the Cobalt error loop. Close upvalues before discarding frames.
            if (invocation.coroutines != null) {
                while (!invocation.coroutines.isEmpty()) abandon(invocation.coroutines.removeLast());
            }
            clear(root);
            SpdLuaThreads.restore(state, previous);
            active = parent;
            if (parent == null) timeout = null;
        }
    }

    private void abandon(LuaThread thread) {
        abandoned.add(thread);
        clear(thread);
    }

    private void clear(LuaThread thread) {
        if (modules != null) modules.abandon(thread);
        DebugState debug = thread.getDebugState();
        while (debug.getStack() != null) {
            debug.getStack().cleanup();
            debug.popInfo();
        }
        thread.setErrorFunc(null);
        debug.inhook = false;
    }

    void checkpoint() {
        if (timeout != null) throw timeout;
        Invocation invocation = active;
        if (invocation != null && invocation.timed && System.nanoTime() - invocation.deadline >= 0) {
            LuaError error = new LuaError("Lua execution timed out", 0);
            error.fillTraceback(state);
            throw timeout = new Abort(error);
        }
    }

    private void installCoroutines() throws LuaError {
        LuaTable coroutine = env.rawget("coroutine").checkTable();
        // Keep Cobalt's native coroutine switching, but track active—not merely suspended—coroutines
        // so a timeout can clear them too. A checkpoint here also covers arbitrarily short resumes.
        coroutine.rawset("resume", RegisteredFunction.ofFactory("resume", () -> new CoroutineResume(null)).create());
        coroutine.rawset("wrap", RegisteredFunction.of("wrap", (vm, function) ->
                new CoroutineResume(new LuaThread(vm, function.checkFunction()))).create());
        coroutine.rawset("status", RegisteredFunction.of("status", (vm, arg) -> {
            LuaThread thread = arg.checkThread();
            return (abandoned.contains(thread) ? LuaThread.Status.DEAD : thread.getStatus()).getDisplayNameValue();
        }).create());
        coroutine.rawset("running", RegisteredFunction.ofV("running", (vm, args) -> {
            LuaThread thread = vm.getCurrentThread();
            return varargsOf(thread, valueOf(isHostRoot(thread)));
        }).create());
        coroutine.rawset("isyieldable", RegisteredFunction.of("isyieldable", (vm, arg) ->
                valueOf(!isHostRoot(arg.optThread(vm.getCurrentThread())))).create());
        LuaValue yield = coroutine.rawget("yield");
        coroutine.rawset("yield", RegisteredFunction.ofFactory("yield", () -> new ResumableVarArgFunction<Void>() {
            @Override protected Varargs invoke(LuaState vm, DebugFrame frame, Varargs args) throws LuaError, UnwindThrowable {
                if (isHostRoot(vm.getCurrentThread())) throw new LuaError("cannot yield main thread");
                return Dispatch.invoke(vm, yield, args);
            }
            @Override public Varargs resume(LuaState vm, Void unused, Varargs args) { return args; }
        }).create());
    }

    private boolean isHostRoot(LuaThread thread) {
        if (thread.isMainThread()) return true;
        for (Invocation invocation = active; invocation != null; invocation = invocation.parent) {
            if (thread == invocation.root) return true;
        }
        return false;
    }

    private final class CoroutineResume extends ResumableVarArgFunction<Boolean> {
        private final LuaThread wrapped;

        CoroutineResume(LuaThread wrapped) { this.wrapped = wrapped; }

        @Override protected Varargs invoke(LuaState vm, DebugFrame frame, Varargs args) throws LuaError, UnwindThrowable {
            checkpoint();
            LuaThread thread = wrapped == null ? args.first().checkThread() : wrapped;
            if (abandoned.contains(thread)) {
                LuaError error = new LuaError("cannot resume dead coroutine");
                if (wrapped != null) throw error;
                return varargsOf(FALSE, error.getValue());
            }
            // Also receive errors from wrap, to release the tracking entry before rethrowing.
            frame.flags |= DebugFrame.FLAG_YPCALL;
            if (thread.getStatus() == LuaThread.Status.INITIAL || thread.getStatus() == LuaThread.Status.SUSPENDED) {
                if (active.coroutines == null) active.coroutines = new ArrayDeque<>();
                active.coroutines.addLast(thread);
                frame.state = true;
            }
            try {
                return LuaThread.resume(vm, thread, wrapped == null ? args.subargs(2) : args);
            } catch (LuaError error) {
                return resumeError(vm, (Boolean) frame.state, error);
            }
        }

        @Override public Varargs resume(LuaState vm, Boolean tracking, Varargs args) {
            if (Boolean.TRUE.equals(tracking)) active.coroutines.removeLast();
            checkpoint();
            return wrapped == null ? varargsOf(TRUE, args) : args;
        }

        @Override public Varargs resumeError(LuaState vm, Boolean tracking, LuaError error) throws LuaError {
            DebugFrame frame = DebugState.get(vm).getStackUnsafe();
            frame.flags &= ~DebugFrame.FLAG_YPCALL;
            if (Boolean.TRUE.equals(tracking)) clear(active.coroutines.removeLast());
            checkpoint();
            if (wrapped != null) throw error;
            return varargsOf(FALSE, error.getValue());
        }
    }

    private static final class Invocation {
        final Invocation parent;
        final LuaThread root;
        final boolean timed;
        final long deadline;
        final int depth;
        Deque<LuaThread> coroutines;

        Invocation(Invocation parent, LuaThread root, boolean timed, long deadline) {
            this.parent = parent;
            this.root = root;
            this.timed = timed;
            this.deadline = deadline;
            depth = parent == null ? 1 : parent.depth + 1;
        }
    }

    /** Not an Exception or a VirtualMachineError: protected Lua calls cannot intercept this. */
    private static final class Abort extends Error {
        final LuaError error;

        Abort(LuaError error) {
            super(null, null, false, false);
            this.error = error;
        }
    }

    private LuaTable readOnlyTime() {
        long origin = System.nanoTime();
        LuaTable functions = RegisteredFunction.bind(new RegisteredFunction[]{
                RegisteredFunction.of("clock", vm -> valueOf((System.nanoTime() - origin) / 1e9)),
                RegisteredFunction.of("millis", vm -> valueOf((double) System.currentTimeMillis())),
                RegisteredFunction.of("nanos", vm -> valueOf((double) (System.nanoTime() - origin)))
        });
        LuaTable proxy = new LuaTable(), meta = new LuaTable();
        meta.rawset("__index", functions);
        meta.rawset("__metatable", FALSE);
        meta.rawset("__newindex", RegisteredFunction.ofV("time.__newindex", (vm, args) -> {
            throw new LuaError("spd.time is read-only");
        }).create());
        proxy.setMetatable(state, meta);
        return proxy;
    }

    private final class Print extends ResumableVarArgFunction<Print.Line> {
        private final String modId;

        Print(String modId) { this.modId = modId; }

        @Override protected Varargs invoke(LuaState vm, DebugFrame frame, Varargs args) throws LuaError, UnwindThrowable {
            Line line = new Line(args, env.rawget("tostring"));
            frame.state = line;
            return finish(vm, line);
        }

        @Override public Varargs resume(LuaState vm, Line line, Varargs result) throws LuaError, UnwindThrowable {
            line.append(result.first());
            return finish(vm, line);
        }

        private Varargs finish(LuaState vm, Line line) throws LuaError, UnwindThrowable {
            while (line.position <= line.args.count()) {
                checkpoint();
                line.append(Dispatch.call(vm, line.tostring, line.args.arg(line.position)));
            }
            LuaMods.print(modId, line.text.toString());
            return NONE;
        }

        private final class Line {
            final Varargs args;
            final LuaValue tostring;
            final StringBuilder text = new StringBuilder();
            int position = 1;

            Line(Varargs args, LuaValue tostring) { this.args = args; this.tostring = tostring; }

            void append(LuaValue result) throws LuaError {
                if (!(result instanceof LuaString)) throw new LuaError("tostring must return a string to print");
                if (position++ > 1) text.append('\t');
                text.append(StandardCharsets.UTF_8.decode(((LuaString) result).toBuffer()));
            }
        }
    }

    boolean isCallable(LuaValue value) {
        return value instanceof LuaFunction || value.metatag(state, CALL) instanceof LuaFunction;
    }

    LuaFunction callable(LuaValue value, String problem) throws LuaError {
        if (value instanceof LuaFunction) return (LuaFunction) value;
        if (!isCallable(value)) throw new LuaError(problem);
        // Keep the object, not its current __call function; use ordinary Lua dispatch at invocation.
        return RegisteredFunction.ofFactory("callback", () -> new ResumableVarArgFunction<Void>() {
            @Override protected Varargs invoke(LuaState vm, DebugFrame frame, Varargs args) throws LuaError, UnwindThrowable {
                return Dispatch.invoke(vm, value, args);
            }
            @Override public Varargs resume(LuaState vm, Void unused, Varargs args) { return args; }
        }).create();
    }

    void setMetatable(LuaTable table, LuaTable meta) {
        table.setMetatable(state, meta);
    }

    static LuaString utf8(String value, int maxBytes) throws CharacterCodingException, LuaError {
        if (value == null || value.length() > maxBytes) throw new LuaError("expected a UTF-8 string of at most " + maxBytes + " bytes");
        ByteBuffer encoded = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(value));
        if (encoded.remaining() > maxBytes) throw new LuaError("UTF-8 string exceeds " + maxBytes + " bytes");
        byte[] bytes = new byte[encoded.remaining()];
        encoded.get(bytes);
        return valueOf(bytes);
    }

    static String utf8(LuaValue value, int maxBytes, String label) throws LuaError {
        if (!(value instanceof LuaString) || ((LuaString) value).length() > maxBytes) {
            throw new LuaError(label + " must be a UTF-8 string of at most " + maxBytes + " bytes");
        }
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(((LuaString) value).toBuffer()).toString();
        } catch (CharacterCodingException e) {
            throw new LuaError(label + " is not valid UTF-8");
        }
    }
}
