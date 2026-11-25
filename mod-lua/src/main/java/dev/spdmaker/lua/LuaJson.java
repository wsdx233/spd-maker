package dev.spdmaker.lua;

import org.json.JSONObject;
import org.squiddev.cobalt.LuaBoolean;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaNumber;
import org.squiddev.cobalt.LuaString;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.Varargs;
import org.squiddev.cobalt.function.RegisteredFunction;

import java.nio.charset.CharacterCodingException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.regex.Pattern;

import static org.squiddev.cobalt.Constants.NIL;
import static org.squiddev.cobalt.ValueFactory.valueOf;

/** JSON data, with no use of table metamethods and the same grammar on ART and the JVM. */
final class LuaJson {
    private static final int MAX_BYTES = 16 * 1024 * 1024;
    private static final int MAX_DEPTH = 128;
    private static final Pattern NUMBER = Pattern.compile("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?");
    private final Set<LuaTable> arrays = Collections.newSetFromMap(new WeakHashMap<>());
    private final LuaTable nullValue = new LuaTable();
    private final LuaSandbox sandbox;

    private LuaJson(LuaSandbox sandbox) { this.sandbox = sandbox; }

    static LuaTable library(LuaSandbox sandbox) {
        LuaJson json = new LuaJson(sandbox);
        LuaTable api = new LuaTable();
        api.rawset("null", json.nullValue);
        api.rawset("array", RegisteredFunction.of("json.array", (vm, value) -> {
            LuaTable array = value.isNil() ? new LuaTable() : value.checkTable();
            if (array == json.nullValue) throw new LuaError("JSON null cannot be marked as an array");
            json.arrays.add(array);
            return array;
        }).create());
        api.rawset("encode", RegisteredFunction.of("json.encode", (vm, value) -> json.encode(value)).create());
        api.rawset("decode", RegisteredFunction.of("json.decode", (vm, value) -> json.decode(value)).create());
        return api;
    }

    private LuaString encode(LuaValue value) throws LuaError {
        StringBuilder out = new StringBuilder();
        append(out, value, 0, Collections.newSetFromMap(new IdentityHashMap<>()));
        return utf8(out.toString());
    }

    private void append(StringBuilder out, LuaValue value, int depth, Set<LuaTable> active) throws LuaError {
        checkDepth(depth);
        sandbox.checkpoint();
        if (value.isNil() || value == nullValue) {
            out.append("null");
        } else if (value instanceof LuaBoolean) {
            out.append(value.toBoolean());
        } else if (value instanceof LuaNumber) {
            double number = value.toDouble();
            if (!Double.isFinite(number)) throw new LuaError("JSON numbers must be finite");
            out.append(value);
        } else if (value instanceof LuaString) {
            out.append(JSONObject.quote(LuaSandbox.utf8(value, MAX_BYTES, "JSON string")));
        } else if (value instanceof LuaTable) {
            LuaTable table = (LuaTable) value;
            if (!active.add(table)) throw new LuaError("cannot encode a cyclic JSON table");
            int count = 0, maxIndex = 0;
            boolean hasString = false;
            LuaValue key = NIL;
            for (;;) {
                key = table.next(key).first();
                if (key.isNil()) break;
                if ((++count & 4095) == 0) sandbox.checkpoint();
                if (key instanceof LuaString) hasString = true;
                else maxIndex = Math.max(maxIndex, ScriptRuntime.integer(key, 1, Integer.MAX_VALUE, "JSON array index"));
            }
            if (maxIndex != 0 || arrays.contains(table)) {
                if (hasString || count != maxIndex) throw new LuaError("JSON arrays must use dense integer keys starting at 1");
                out.append('[');
                for (int i = 1; i <= count; i++) {
                    if (i != 1) out.append(',');
                    append(out, table.rawget(i), depth + 1, active);
                }
                out.append(']');
            } else {
                out.append('{');
                key = NIL;
                for (int i = 0; i < count; i++) {
                    Varargs entry = table.next(key);
                    key = entry.first();
                    if (i != 0) out.append(',');
                    out.append(JSONObject.quote(LuaSandbox.utf8(key, MAX_BYTES, "JSON object key"))).append(':');
                    append(out, entry.arg(2), depth + 1, active);
                }
                out.append('}');
            }
            active.remove(table);
        } else {
            throw new LuaError("cannot encode " + value.typeName() + " as JSON");
        }
        if (out.length() > MAX_BYTES) throw new LuaError("JSON output exceeds 16 MiB");
    }

    private LuaValue decode(LuaValue value) throws LuaError {
        Reader reader = new Reader(LuaSandbox.utf8(value, MAX_BYTES, "JSON text"));
        LuaValue result = reader.value(0);
        if (reader.peek() != -1) throw reader.invalid();
        return result;
    }

    private static void checkDepth(int depth) throws LuaError {
        if (depth > MAX_DEPTH) throw new LuaError("JSON nesting is too deep");
    }

    private static LuaString utf8(String value) throws LuaError {
        try {
            return LuaSandbox.utf8(value, MAX_BYTES);
        } catch (CharacterCodingException e) {
            throw new LuaError("JSON contains invalid Unicode");
        }
    }

    private final class Reader {
        private final String text;
        private int pos;

        Reader(String text) { this.text = text; }

        LuaValue value(int depth) throws LuaError {
            checkDepth(depth);
            sandbox.checkpoint();
            switch (peek()) {
                case '"': return string();
                case 't': word("true"); return valueOf(true);
                case 'f': word("false"); return valueOf(false);
                case 'n': word("null"); return nullValue;
                case '[': {
                    pos++;
                    LuaTable array = new LuaTable();
                    arrays.add(array);
                    if (!take(']')) {
                        int i = 1;
                        do { array.rawset(i++, value(depth + 1)); } while (take(','));
                        expect(']');
                    }
                    return array;
                }
                case '{': {
                    pos++;
                    LuaTable object = new LuaTable();
                    if (!take('}')) {
                        do {
                            LuaString key = string();
                            expect(':');
                            object.rawset(key, value(depth + 1));
                        } while (take(','));
                        expect('}');
                    }
                    return object;
                }
                default: {
                    int start = pos;
                    while (pos < text.length() && "-+.eE0123456789".indexOf(text.charAt(pos)) >= 0) pos++;
                    if (!NUMBER.matcher(text).region(start, pos).matches()) throw invalid();
                    double number = Double.parseDouble(text.substring(start, pos));
                    if (!Double.isFinite(number)) throw new LuaError("JSON numbers must be finite");
                    return valueOf(number);
                }
            }
        }

        LuaString string() throws LuaError {
            expect('"');
            StringBuilder out = new StringBuilder();
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == '"') return utf8(out.toString());
                if (c < ' ') throw invalid();
                if (c == '\\') {
                    if (pos == text.length()) throw invalid();
                    c = text.charAt(pos++);
                    switch (c) {
                        case '"': case '\\': case '/': break;
                        case 'b': c = '\b'; break;
                        case 'f': c = '\f'; break;
                        case 'n': c = '\n'; break;
                        case 'r': c = '\r'; break;
                        case 't': c = '\t'; break;
                        case 'u':
                            int n = 0;
                            for (int i = 0; i < 4; i++) {
                                if (pos == text.length()) throw invalid();
                                int digit = "0123456789abcdef".indexOf(Character.toLowerCase(text.charAt(pos++)));
                                if (digit < 0) throw invalid();
                                n = n * 16 + digit;
                            }
                            c = (char) n;
                            break;
                        default: throw invalid();
                    }
                }
                out.append(c);
            }
            throw invalid();
        }

        void word(String word) throws LuaError {
            if (!text.startsWith(word, pos)) throw invalid();
            pos += word.length();
        }

        boolean take(char expected) {
            if (peek() != expected) return false;
            pos++;
            return true;
        }

        void expect(char expected) throws LuaError {
            if (!take(expected)) throw invalid();
        }

        int peek() {
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c != ' ' && c != '\t' && c != '\r' && c != '\n') return c;
                pos++;
            }
            return -1;
        }

        LuaError invalid() { return new LuaError("invalid JSON at character " + (pos + 1)); }
    }
}
