package dev.spdmaker.mp;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.regex.Pattern;

public final class RoomRules {
    public static final long PACK_DEADLINE_NANOS = 60_000_000_000L;
    public static final long RECONNECT_NANOS = 300_000_000_000L;
    public static final long IDLE_NANOS = 20_000_000_000L;
    public static final int PACK_WINDOW = 4;
    private static final Pattern TOKEN = Pattern.compile("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}");

    private RoomRules() { }

    public static String gameVersion(String version) {
        if (version == null) return "";
        return version.endsWith("-INDEV") ? version.substring(0, version.length() - 6) : version;
    }

    public static boolean name(String value) {
        return !value.isEmpty() && value.getBytes(StandardCharsets.UTF_8).length <= 96 && safeText(value);
    }

    public static boolean chat(String value) {
        return !value.isEmpty() && value.getBytes(StandardCharsets.UTF_8).length <= 512 && safeText(value);
    }

    private static boolean safeText(String value) {
        for (int i = 0; i < value.length();) {
            int c = value.codePointAt(i);
            int type = Character.getType(c);
            if (type == Character.CONTROL || type == Character.FORMAT || type == Character.SURROGATE
                    || type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR) return false;
            i += Character.charCount(c);
        }
        return true;
    }

    public static boolean token(String value) {
        return TOKEN.matcher(value).matches();
    }

    public static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }
}
