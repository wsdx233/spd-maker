package dev.spdmaker.mp.discovery;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.*;

public final class BencodeTest {
    @Test
    public void canonicalRoundTripOrdersRawKeysAndPreservesBinaryStrings() {
        byte[] payload = {0, (byte) 255, 'e'};
        Map<Object, Object> sample = new LinkedHashMap<>();
        sample.put(new byte[]{(byte) 255}, payload);
        sample.put("b", Arrays.asList(Long.MIN_VALUE, "x", Long.MAX_VALUE));
        sample.put("a", Collections.emptyMap());
        byte[] encoded = Bencode.encode(sample);
        assertTrue(new String(encoded, StandardCharsets.ISO_8859_1).startsWith("d1:ade1:bli-"));
        Map<?, ?> decoded = (Map<?, ?>) Bencode.decode(encoded);
        assertArrayEquals(new Object[]{"a", "b"}, decoded.keySet().stream().limit(2).toArray());
        assertArrayEquals(encoded, Bencode.encode(decoded));
    }

    @Test
    public void rejectsMalformedNonCanonicalAndIncompleteMessages() {
        for (String malformed : Arrays.asList("", "e", "i-e", "i-0e", "i+1e", "i01e", "ie", "i1",
                "i9223372036854775808e", "01:x", "1:", "999999999:", "0:xyz", "l0:", "di0e0:e",
                "d1:b0:1:a0:e", "d1:a0:1:a0:e")) {
            assertThrows(malformed, IllegalArgumentException.class,
                    () -> Bencode.decode(malformed.getBytes(StandardCharsets.US_ASCII)));
        }
        Map<Object, Object> duplicate = new LinkedHashMap<>();
        duplicate.put("a", 1);
        duplicate.put(new byte[]{'a'}, 2);
        assertThrows(IllegalArgumentException.class, () -> Bencode.encode(duplicate));
    }

    @Test
    public void boundsDepthAndTotalMessageBytesOnReadAndWrite() {
        Object nested = Collections.emptyList();
        for (int i = 1; i < Bencode.MAX_DEPTH; i++) nested = Collections.singletonList(nested);
        byte[] withinDepth = Bencode.encode(nested);
        assertArrayEquals(withinDepth, Bencode.encode(Bencode.decode(withinDepth)));
        final Object tooDeep = Collections.singletonList(nested);
        assertThrows(IllegalArgumentException.class, () -> Bencode.encode(tooDeep));
        byte[] deep = new byte[withinDepth.length + 2];
        deep[0] = 'l';
        deep[deep.length - 1] = 'e';
        System.arraycopy(withinDepth, 0, deep, 1, withinDepth.length);
        assertThrows(IllegalArgumentException.class, () -> Bencode.decode(deep));
        byte[] maximum = Bencode.encode(new byte[Bencode.MAX_BYTES - 6]);
        assertEquals(Bencode.MAX_BYTES, maximum.length);
        assertEquals(Bencode.MAX_BYTES - 6, ((byte[]) Bencode.decode(maximum)).length);
        assertThrows(IllegalArgumentException.class, () -> Bencode.encode(new byte[Bencode.MAX_BYTES]));
        assertThrows(IllegalArgumentException.class, () -> Bencode.decode(new byte[Bencode.MAX_BYTES + 1]));
    }
}
