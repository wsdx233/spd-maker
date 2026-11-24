package dev.spdmaker.lua;

import org.squiddev.cobalt.Lua;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaNumber;
import org.squiddev.cobalt.LuaState;
import org.squiddev.cobalt.LuaString;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaThread;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.Varargs;
import org.squiddev.cobalt.compiler.CompileException;
import org.squiddev.cobalt.compiler.LoadState;
import org.squiddev.cobalt.debug.DebugFrame;
import org.squiddev.cobalt.debug.DebugHook;
import org.squiddev.cobalt.debug.DebugState;
import org.squiddev.cobalt.function.LuaFunction;
import org.squiddev.cobalt.function.RegisteredFunction;
import org.squiddev.cobalt.lib.BaseLib;
import org.squiddev.cobalt.lib.MathLib;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;

import static org.squiddev.cobalt.Constants.EMPTYSTRING;
import static org.squiddev.cobalt.ValueFactory.valueOf;

/** Owns the Cobalt VM and the host-only instruction hook. */
final class LuaSandbox {
    static final int SOURCE_BYTES = 256 * 1024;
    static final int ENTRY_INSTRUCTIONS = 500_000;
    static final int CALLBACK_INSTRUCTIONS = 30_000;
    private static final int MAX_FRAMES = 128;
    private static final int MAX_VARARGS = 512;
    private static final int MAX_STRING_BYTES = 64 * 1024;
    private static final int STRING_WORK_BYTES = 1024 * 1024;
    private static final int TABLE_SLOTS_PER_CALL = 128 * 1024;

    private final LuaState state = new LuaState();
    final LuaTable env;
    private Budget activeBudget;

    LuaSandbox() throws LuaError {
        BaseLib.add(state);
        MathLib.add(state);
        LuaTable builtins = state.globals();
        env = select(builtins, "_VERSION", "assert", "error", "ipairs", "next", "pairs", "rawequal",
                "rawget", "rawlen", "rawset", "select", "tonumber", "tostring", "type");
        env.rawset("_G", env);
        env.rawset("math", select(builtins.rawget("math").checkTable(), "abs", "ceil", "floor", "max", "min",
                "sqrt", "log", "exp", "fmod", "modf", "pow", "sin", "cos", "tan", "pi"));
        LuaTable strings = RegisteredFunction.bind(new RegisteredFunction[]{
                RegisteredFunction.of("len", (vm, arg) -> valueOf(arg.checkLuaString().length())),
                RegisteredFunction.ofV("sub", (vm, args) -> substring(args))
        });
        env.rawset("string", strings);
        // The method path, e.g. ("x"):sub(1), must use the same allowlist as the global.
        state.stringMetatable = new LuaTable();
        state.stringMetatable.rawset("__index", strings);
    }

    private LuaString substring(Varargs args) throws LuaError {
        LuaString text = args.first().checkLuaString();
        int length = text.length();
        int start = Math.max(1, relative(args.arg(2).checkInteger(), length));
        int end = Math.min(length, relative(args.arg(3).optInteger(-1), length));
        if (start > end) return EMPTYSTRING;
        activeBudget.chargeString(length);
        return text.substringOfEnd(start - 1, end);
    }

    private static int relative(int offset, int length) {
        return offset < 0 ? length + offset + 1 : offset;
    }

    private static LuaTable select(LuaTable source, String... keys) {
        LuaTable selected = new LuaTable(0, keys.length);
        for (String key : keys) selected.rawset(key, source.rawget(key));
        return selected;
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
        // The default Cobalt state has no bytecode format installed, even if a binary header is supplied.
        return LoadState.load(state, new ByteArrayInputStream(bytes, offset, bytes.length - offset), "=" + name, env);
    }

    synchronized Varargs run(LuaFunction function, Varargs args, int instructions) throws LuaError {
        if (activeBudget != null) throw new LuaError("reentrant Lua callback is not allowed");
        DebugState debug = state.getMainThread().getDebugState();
        activeBudget = new Budget(instructions);
        debug.setHook(activeBudget, true, false, false, 1);
        try {
            Varargs result = LuaThread.runMain(state, function, args);
            if (result == null) throw new LuaError("script suspended unexpectedly");
            return result;
        } finally {
            // runMain closes upvalues on an error, but leaves the errored frames on the main thread.
            while (debug.getStack() != null) debug.popInfo();
            debug.inhook = false;
            debug.setHook(null, false, false, false, 0);
            activeBudget = null;
        }
    }

    void chargeWork(int instructions) throws LuaError {
        activeBudget.charge(instructions);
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

    private static final class Budget implements DebugHook {
        private int instructions;
        private int stringBytes = STRING_WORK_BYTES;
        private long tableSlots = TABLE_SLOTS_PER_CALL;

        Budget(int instructions) {
            this.instructions = instructions;
        }

        void charge(int cost) throws LuaError {
            if (cost > instructions) throw new LuaError("Lua instruction limit exceeded");
            instructions -= cost;
        }

        @Override
        public void onCall(LuaState state, DebugState debug, DebugFrame frame) throws LuaError {
            if (debug.getFrame(MAX_FRAMES) != null) throw new LuaError("Lua call depth limit exceeded");
            if (frame.varargs != null && frame.varargs.count() > MAX_VARARGS) throw new LuaError("too many Lua arguments");
        }

        @Override
        public void onCount(LuaState state, DebugState debug, DebugFrame frame) throws LuaError {
            charge(1);
            if (frame.extras != null && frame.extras.count() > MAX_VARARGS) throw new LuaError("too many Lua values");
            int instruction = frame.closure.getPrototype().code[frame.pc];
            switch (Lua.GET_OPCODE(instruction)) {
                case Lua.OP_CONCAT:
                    int bytes = 0;
                    for (int i = Lua.GETARG_B(instruction); i <= Lua.GETARG_C(instruction); i++) {
                        LuaValue operand = frame.stack[i];
                        if (operand instanceof LuaString) bytes += ((LuaString) operand).length();
                        else if (operand instanceof LuaNumber) bytes += 32;
                    }
                    // Concatenation can grow exponentially without using many Lua instructions.
                    chargeString(bytes);
                    break;
                case Lua.OP_NEWTABLE:
                    tableSlots -= tableSize(Lua.GETARG_B(instruction)) + tableSize(Lua.GETARG_C(instruction));
                    break;
                case Lua.OP_SETLIST:
                    int count = Lua.GETARG_B(instruction);
                    tableSlots -= count == 0 ? frame.top - Lua.GETARG_A(instruction) - 1 : count;
                    break;
                default:
                    break;
            }
            if (tableSlots < 0) throw new LuaError("Lua table constructor limit exceeded");
        }

        void chargeString(int bytes) throws LuaError {
            if (bytes > MAX_STRING_BYTES || (stringBytes -= bytes) < 0) throw new LuaError("Lua string work limit exceeded");
        }

        private static long tableSize(int encoded) {
            int exponent = encoded >> 3;
            return exponent == 0 ? encoded : ((encoded & 7) + 8L) << (exponent - 1);
        }
    }
}
