package dev.spdmaker.mp.discovery;

import org.junit.Test;
import java.io.IOException;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

public final class MiniJsonTest {
    @Test public void deterministicRoundTripAndCanonicalEscapes() throws IOException {
        String canonical = "{\"name\":\"迷宫/😀\\n\\\\\\\"\",\"list\":[null,true,false,-3,1.25],\"control\":\"\\u0000\\b\\f\\r\\t\"}";
        Object value = MiniJson.parse(" \r\n" + canonical + "\t ");
        assertEquals(canonical, MiniJson.stringify(value));
        assertEquals(value, MiniJson.parse(MiniJson.stringify(value)));
        assertEquals(Arrays.asList("😀", "/"), MiniJson.parse("[\"\\ud83d\\ude00\",\"\\/\"]"));
        assertEquals(new BigInteger("9223372036854775808"), MiniJson.parse("9223372036854775808"));
    }

    @Test public void malformedJsonRejected() {
        for (String malformed : Arrays.asList("", "[1,]", "{\"x\":1,}", "{\"x\":null,\"\\u0078\":true}",
                "{x:1}", "{}junk", "truex", "[01]", "[-]", "+1", "1.", "1e+-2", "1e+", "[١]", "1e9999999999",
                "\"\\v\"", "\"\\u0xx0\"", "\"\\ud800\"", "\"\\udc00\"", "\"\\ud800\\n\"", "\"raw\n\"", "\uFEFFnull")) {
            assertThrows(malformed, IOException.class, () -> MiniJson.parse(malformed));
        }
        assertThrows(IllegalArgumentException.class, () -> MiniJson.stringify(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> MiniJson.stringify("\uD800"));
        assertThrows(IllegalArgumentException.class, () -> MiniJson.stringify(Collections.singletonMap(1, "x")));
    }

    @Test public void nestingAndUtf8SizeLimitsApplyInBothDirections() throws IOException {
        Object nested = null;
        for (int i = 0; i < 16; i++) nested = Collections.singletonList(nested);
        String valid = MiniJson.stringify(nested);
        assertEquals(nested, MiniJson.parse(valid));
        List<?> invalid = Collections.singletonList(nested);
        assertThrows(IllegalArgumentException.class, () -> MiniJson.stringify(invalid));
        assertThrows(IOException.class, () -> MiniJson.parse("[" + valid + "]"));
        String exact = repeat('é', (MiniJson.MAX_BYTES - 2) / 2);
        assertEquals(exact, MiniJson.parse(MiniJson.stringify(exact)));
        String over = exact + 'é';
        assertThrows(IllegalArgumentException.class, () -> MiniJson.stringify(over));
        assertThrows(IOException.class, () -> MiniJson.parse('"' + over + '"'));
        assertThrows(IOException.class, () -> MiniJson.parse(repeat(' ', MiniJson.MAX_BYTES + 1)));
    }

    private static String repeat(char value, int length) {
        char[] chars = new char[length];
        Arrays.fill(chars, value);
        return new String(chars);
    }
}
