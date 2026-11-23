package dev.spdmaker.android;

/** Android pre-33 implementations for the two byte-range calls in Cobalt's LuaString. */
public final class CobaltArrays {
    private CobaltArrays() { }

    public static boolean equals(byte[] a, int from, int to, byte[] b, int otherFrom, int otherTo) {
        return mismatch(a, from, to, b, otherFrom, otherTo) == -1;
    }

    public static int mismatch(byte[] a, int from, int to, byte[] b, int otherFrom, int otherTo) {
        int length = to - from, otherLength = otherTo - otherFrom;
        int prefix = Math.min(length, otherLength);
        for (int i = 0; i < prefix; i++) {
            if (a[from + i] != b[otherFrom + i]) return i;
        }
        return length == otherLength ? -1 : prefix;
    }
}
