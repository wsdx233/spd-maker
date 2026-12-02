package dev.spdmaker.mp.discovery;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Bounded JSON with deterministic, whitespace-free serialization for NIP-01 event IDs. */
public final class MiniJson {
    public static final int MAX_BYTES = 64 * 1024;
    private static final int MAX_DEPTH = 16;
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private MiniJson() { }

    public static Object parse(String text) throws IOException {
        if (text == null || text.length() > MAX_BYTES || !fitsUtf8(text)) throw new IOException("Invalid JSON size or Unicode");
        Parser p = new Parser(text);
        Object value = p.value(0);
        p.space();
        if (p.pos != text.length()) throw p.invalid();
        return value;
    }

    public static String stringify(Object value) {
        StringBuilder out = new StringBuilder();
        write(value, out, 0);
        String result = out.toString();
        if (!fitsUtf8(result)) throw new IllegalArgumentException("Invalid JSON size or Unicode");
        return result;
    }

    private static boolean fitsUtf8(String text) {
        int bytes = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 0x80) bytes++;
            else if (c < 0x800) bytes += 2;
            else if (Character.isHighSurrogate(c)) {
                if (++i == text.length() || !Character.isLowSurrogate(text.charAt(i))) return false;
                bytes += 4;
            } else if (Character.isLowSurrogate(c)) return false;
            else bytes += 3;
            if (bytes > MAX_BYTES) return false;
        }
        return true;
    }

    private static void write(Object value, StringBuilder out, int depth) {
        if (value == null || value instanceof Boolean) out.append(value);
        else if (value instanceof String) quote((String) value, out);
        else if (value instanceof Long || value instanceof Integer || value instanceof Short || value instanceof Byte
                || value instanceof BigInteger || value instanceof BigDecimal) out.append(value);
        else if (value instanceof Double || value instanceof Float) {
            double number = ((Number) value).doubleValue();
            if (Double.isInfinite(number) || Double.isNaN(number)) throw new IllegalArgumentException("Non-finite JSON number");
            out.append(value);
        } else if (value instanceof List) {
            if (depth == MAX_DEPTH) throw new IllegalArgumentException("JSON nesting exceeds limit");
            out.append('[');
            boolean first = true;
            for (Object item : (List<?>) value) {
                if (!first) out.append(',');
                first = false;
                write(item, out, depth + 1);
            }
            out.append(']');
        } else if (value instanceof Map) {
            if (depth == MAX_DEPTH) throw new IllegalArgumentException("JSON nesting exceeds limit");
            out.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                if (!(entry.getKey() instanceof String)) throw new IllegalArgumentException("JSON object key is not a string");
                if (!first) out.append(',');
                first = false;
                quote((String) entry.getKey(), out);
                out.append(':');
                write(entry.getValue(), out, depth + 1);
            }
            out.append('}');
        } else throw new IllegalArgumentException("Unsupported JSON type: " + value.getClass().getName());
        limit(out);
    }

    private static void quote(String text, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\b': out.append("\\b"); break;
                case '\f': out.append("\\f"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (c < ' ') out.append("\\u00").append(HEX[c >>> 4]).append(HEX[c & 15]);
                    else out.append(c);
            }
            limit(out);
        }
        out.append('"');
    }

    private static void limit(StringBuilder out) {
        if (out.length() > MAX_BYTES) throw new IllegalArgumentException("JSON byte limit exceeded");
    }

    private static final class Parser {
        final String text;
        int pos;

        Parser(String text) { this.text = text; }

        IOException invalid() { return new IOException("Invalid JSON at character " + pos); }

        void space() {
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c != ' ' && c != '\n' && c != '\r' && c != '\t') break;
                pos++;
            }
        }

        boolean take(char c) {
            if (pos == text.length() || text.charAt(pos) != c) return false;
            pos++;
            return true;
        }

        Object value(int depth) throws IOException {
            space();
            if (pos == text.length()) throw invalid();
            char c = text.charAt(pos);
            if (c == '"') return string();
            if (c == '[' || c == '{') {
                if (depth == MAX_DEPTH) throw invalid();
                return c == '[' ? array(depth + 1) : object(depth + 1);
            }
            if (c == 't') { literal("true"); return Boolean.TRUE; }
            if (c == 'f') { literal("false"); return Boolean.FALSE; }
            if (c == 'n') { literal("null"); return null; }
            return number();
        }

        void literal(String expected) throws IOException {
            if (!text.startsWith(expected, pos)) throw invalid();
            pos += expected.length();
        }

        List<Object> array(int depth) throws IOException {
            pos++;
            List<Object> list = new ArrayList<>();
            space();
            if (take(']')) return list;
            do {
                list.add(value(depth));
                space();
                if (take(']')) return list;
            } while (take(','));
            throw invalid();
        }

        Map<String, Object> object(int depth) throws IOException {
            pos++;
            Map<String, Object> map = new LinkedHashMap<>();
            space();
            if (take('}')) return map;
            do {
                space();
                if (pos == text.length() || text.charAt(pos) != '"') throw invalid();
                String key = string();
                space();
                if (map.containsKey(key) || !take(':')) throw invalid();
                map.put(key, value(depth));
                space();
                if (take('}')) return map;
            } while (take(','));
            throw invalid();
        }

        String string() throws IOException {
            pos++;
            StringBuilder out = new StringBuilder();
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == '"') return out.toString();
                if (c < ' ') throw invalid();
                if (c == '\\') c = escape();
                if (Character.isHighSurrogate(c)) {
                    if (pos == text.length()) throw invalid();
                    char next = text.charAt(pos++);
                    if (next == '\\') next = escape();
                    if (!Character.isLowSurrogate(next)) throw invalid();
                    out.append(c).append(next);
                } else {
                    if (Character.isLowSurrogate(c)) throw invalid();
                    out.append(c);
                }
            }
            throw invalid();
        }

        char escape() throws IOException {
            if (pos == text.length()) throw invalid();
            switch (text.charAt(pos++)) {
                case '"': return '"';
                case '\\': return '\\';
                case '/': return '/';
                case 'b': return '\b';
                case 'f': return '\f';
                case 'n': return '\n';
                case 'r': return '\r';
                case 't': return '\t';
                case 'u':
                    int value = 0;
                    for (int i = 0; i < 4; i++) {
                        if (pos == text.length()) throw invalid();
                        char c = text.charAt(pos++);
                        int digit = c >= '0' && c <= '9' ? c - '0' : c >= 'a' && c <= 'f' ? c - 'a' + 10
                                : c >= 'A' && c <= 'F' ? c - 'A' + 10 : -1;
                        if (digit < 0) throw invalid();
                        value = (value << 4) | digit;
                    }
                    return (char) value;
                default: throw invalid();
            }
        }

        boolean digit() {
            if (pos == text.length()) return false;
            char c = text.charAt(pos);
            return c >= '0' && c <= '9';
        }

        void digits() throws IOException {
            if (!digit()) throw invalid();
            do { pos++; } while (digit());
        }

        Number number() throws IOException {
            int start = pos;
            take('-');
            if (!take('0')) digits();
            boolean decimal = take('.');
            if (decimal) digits();
            if (take('e') || take('E')) {
                decimal = true;
                if (!take('+')) take('-');
                digits();
            }
            String n = text.substring(start, pos);
            try {
                if (decimal) return new BigDecimal(n);
                try { return Long.valueOf(n); }
                catch (NumberFormatException tooWide) { return new BigInteger(n); }
            } catch (NumberFormatException malformed) {
                throw invalid();
            }
        }
    }
}
