package dev.spdmaker.bridge.ui;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Properties;

/** Presentation policy shared by the console and its headless checks. */
final class ModsPresentation {
    static final int GAP = 3;
    static final int BUTTON = 20;
    static final int TABS = 20;
    static final int HEADER = 23;
    static final int OK = 0xb5d4a0;
    static final int WARNING = 0xe7c17a;
    static final int ERROR = 0xe59485;
    static final int MUTED = 0xc7c5b9;

    private static final Properties ENGLISH = load("mods_scene.properties", null);
    private static final Properties CHINESE = load("mods_scene_zh_CN.properties", ENGLISH);

    private ModsPresentation() { }

    static String pattern(boolean chinese, String key) {
        String value = (chinese ? CHINESE : ENGLISH).getProperty(key);
        if (value == null) throw new IllegalArgumentException("Unknown ModsScene message: " + key);
        return value;
    }

    static Properties load(String name, Properties defaults) {
        Properties strings = new Properties(defaults);
        try (InputStream in = ModsPresentation.class.getResourceAsStream(name)) {
            if (in == null) throw new IOException("Missing resource: " + name);
            strings.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read ModsScene localization", e);
        }
        return strings;
    }

    static int panelWidth(int safeWidth) { return Math.min(234, safeWidth - 2 * GAP); }
    static int pageTop(boolean tabs) { return HEADER + (tabs ? TABS + GAP : 0); }
    static int pageHeight(int height, boolean tabs) { return height - pageTop(tabs) - BUTTON - GAP; }
    static int columnEdge(int width, int column, int count) { return (width + GAP) * column / count; }
    static int columnWidth(int width, int column, int count) {
        return columnEdge(width, column + 1, count) - columnEdge(width, column, count) - GAP;
    }

    static boolean validId(String id) { return id.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,63}"); }

    static int port(String value) {
        if (!value.matches("[0-9]{1,5}")) return -1;
        int port = Integer.parseInt(value);
        return port >= 1 && port <= 65535 ? port : -1;
    }

    static boolean validKey(String key) { return key.isEmpty() || key.matches("[0-9A-Fa-f]{64}"); }

    static int noticeColor(String line) {
        String value = line.toLowerCase(Locale.ROOT);
        if (value.startsWith("error:")) return ERROR;
        if (value.startsWith("warning:") || value.startsWith("warn:")) return WARNING;
        return OK;
    }

    /** Vanilla text wraps at spaces. Add opportunities in unusually long tokens (IDs, paths, traces). */
    static String breakWords(String value, int maxRun) {
        StringBuilder result = new StringBuilder(value.length());
        int run = 0;
        for (int i = 0; i < value.length();) {
            int codePoint = value.codePointAt(i);
            if (Character.isWhitespace(codePoint)) {
                run = 0;
            } else if (run == maxRun) {
                result.append(' ');
                run = 0;
            }
            result.appendCodePoint(codePoint);
            if (!Character.isWhitespace(codePoint)) run++;
            i += Character.charCount(codePoint);
        }
        return result.toString();
    }
}
