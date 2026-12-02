package dev.spdmaker.mp.discovery;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Bencode byte strings are decoded as byte[]; UTF-8 dictionary keys as String, others as byte[]. */
public final class Bencode {
    public static final int MAX_BYTES = 64 * 1024;
    public static final int MAX_DEPTH = 16;

    private Bencode() { }

    public static byte[] encode(Object value) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        encode(out, value, 0);
        return out.toByteArray();
    }

    public static Object decode(byte[] bytes) {
        return decode(bytes, 0, bytes.length);
    }

    static Object decode(byte[] bytes, int offset, int length) {
        if (offset < 0 || length < 1 || length > MAX_BYTES || offset > bytes.length - length) {
            throw invalid();
        }
        Reader reader = new Reader(bytes, offset, offset + length);
        Object value = reader.value(0);
        if (reader.pos != reader.end) throw invalid();
        return value;
    }

    private static void encode(ByteArrayOutputStream out, Object value, int depth) {
        if (value instanceof String || value instanceof byte[]) {
            bytes(out, stringBytes(value));
        } else if (value instanceof Long || value instanceof Integer
                || value instanceof Short || value instanceof Byte) {
            put(out, 'i');
            put(out, value.toString().getBytes(StandardCharsets.US_ASCII));
            put(out, 'e');
        } else if (value instanceof List<?>) {
            if (depth >= MAX_DEPTH) throw invalid();
            put(out, 'l');
            for (Object child : (List<?>) value) encode(out, child, depth + 1);
            put(out, 'e');
        } else if (value instanceof Map<?, ?>) {
            if (depth >= MAX_DEPTH) throw invalid();
            Map<byte[], Object> sorted = new TreeMap<>(Bencode::compareBytes);
            int keyCost = 2;
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                byte[] key = stringBytes(entry.getKey());
                keyCost += key.length + 4; // lower bound including a minimally encoded child
                if (keyCost > MAX_BYTES - out.size() || entry.getValue() == null
                        || sorted.put(key, entry.getValue()) != null) throw invalid();
            }
            put(out, 'd');
            for (Map.Entry<byte[], Object> entry : sorted.entrySet()) {
                bytes(out, entry.getKey());
                encode(out, entry.getValue(), depth + 1);
            }
            put(out, 'e');
        } else {
            throw invalid();
        }
    }

    private static byte[] stringBytes(Object value) {
        if (value instanceof byte[]) {
            byte[] bytes = (byte[]) value;
            if (bytes.length > MAX_BYTES) throw invalid();
            return bytes;
        }
        if (!(value instanceof String) || ((String) value).length() > MAX_BYTES) throw invalid();
        try {
            ByteBuffer utf8 = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap((String) value));
            byte[] bytes = new byte[utf8.remaining()];
            utf8.get(bytes);
            return bytes;
        } catch (CharacterCodingException badString) {
            throw invalid();
        }
    }

    private static void bytes(ByteArrayOutputStream out, byte[] value) {
        put(out, Integer.toString(value.length).getBytes(StandardCharsets.US_ASCII));
        put(out, ':');
        put(out, value);
    }

    private static void put(ByteArrayOutputStream out, int value) {
        if (out.size() == MAX_BYTES) throw invalid();
        out.write(value);
    }

    private static void put(ByteArrayOutputStream out, byte[] bytes) {
        if (bytes.length > MAX_BYTES - out.size()) throw invalid();
        out.write(bytes, 0, bytes.length);
    }

    private static int compareBytes(byte[] left, byte[] right) {
        for (int i = 0; i < Math.min(left.length, right.length); i++) {
            int diff = (left[i] & 255) - (right[i] & 255);
            if (diff != 0) return diff;
        }
        return left.length - right.length;
    }

    private static boolean digit(int ch) {
        return ch >= '0' && ch <= '9';
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Invalid or over-limit Bencode");
    }

    private static final class Reader {
        final byte[] bytes;
        final int end;
        int pos;

        Reader(byte[] bytes, int pos, int end) {
            this.bytes = bytes;
            this.pos = pos;
            this.end = end;
        }

        int peek() {
            if (pos >= end) throw invalid();
            return bytes[pos] & 255;
        }

        Object value(int depth) {
            int ch = peek();
            if (digit(ch)) return byteString();
            if (ch == 'i') return integer();
            if (depth >= MAX_DEPTH) throw invalid();
            if (ch == 'l') {
                pos++;
                List<Object> list = new ArrayList<>();
                while (peek() != 'e') list.add(value(depth + 1));
                pos++;
                return list;
            }
            if (ch == 'd') {
                pos++;
                Map<Object, Object> map = new LinkedHashMap<>();
                byte[] previous = null;
                while (peek() != 'e') {
                    byte[] key = byteString();
                    if (previous != null && compareBytes(previous, key) >= 0) throw invalid();
                    previous = key;
                    Object decoded = key;
                    try {
                        decoded = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(key)).toString();
                    } catch (CharacterCodingException binaryKey) {
                        // Bencode only requires dictionary keys to be byte strings.
                    }
                    map.put(decoded, value(depth + 1));
                }
                pos++;
                return map;
            }
            throw invalid();
        }

        byte[] byteString() {
            int first = peek();
            if (!digit(first)) throw invalid();
            int length = 0;
            do {
                length = length * 10 + (bytes[pos++] - '0');
                if (length > MAX_BYTES) throw invalid();
            } while (digit(peek()) && first != '0');
            if (peek() != ':') throw invalid();
            pos++;
            if (length > end - pos) throw invalid();
            byte[] result = Arrays.copyOfRange(bytes, pos, pos + length);
            pos += length;
            return result;
        }

        long integer() {
            int start = ++pos;
            boolean negative = peek() == '-';
            if (negative) pos++;
            int first = peek();
            if (!digit(first) || (negative && first == '0')) throw invalid();
            do {
                pos++;
                if (pos - start > 20) throw invalid();
            } while (digit(peek()) && first != '0');
            if (peek() != 'e') throw invalid();
            try {
                return Long.parseLong(new String(bytes, start, pos++ - start, StandardCharsets.US_ASCII));
            } catch (NumberFormatException overflow) {
                throw invalid();
            }
        }
    }
}
