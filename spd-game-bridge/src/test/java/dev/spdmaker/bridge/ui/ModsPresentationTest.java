package dev.spdmaker.bridge.ui;

import java.util.Locale;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Test;

import static dev.spdmaker.bridge.ui.ModsPresentation.*;

/** Headless coverage of geometry, translation parity and editable-field presentation rules. */
public final class ModsPresentationTest {
    @Test public void geometry() {
        // Safe dimensions in scene pixels, including narrow portrait and short landscape.
        for (int[] screen : new int[][]{{120, 200}, {135, 240}, {240, 135}, {320, 180}, {640, 360}}) {
            int width = panelWidth(screen[0]);
            check(width <= screen[0] - 2 * GAP, "panel exceeds safe edges");
            int height = screen[1] - GAP;
            for (boolean tabs : new boolean[]{true, false}) {
                check(pageHeight(height, tabs) >= 50, "list is too short");
                check(pageTop(tabs) + pageHeight(height, tabs) + GAP + BUTTON == height, "footer overlaps list");
            }
            for (int count : new int[]{1, 2, 3}) {
                int right = -GAP;
                for (int column = 0; column < count; column++) {
                    int left = columnEdge(width, column, count);
                    int cell = columnWidth(width, column, count);
                    check(left - right == GAP, "adjacent buttons overlap");
                    check(cell >= 33, "button too narrow");
                    right = left + cell;
                }
                check(right == width, "button row does not fill panel");
            }
        }
    }

    @Test public void translations() {
        Properties english = load("mods_scene.properties", null);
        Properties chinese = load("mods_scene_zh_CN.properties", null);
        check(english.stringPropertyNames().equals(chinese.stringPropertyNames()), "translation keys are out of sync");
        for (String key : english.stringPropertyNames()) {
            String en = pattern(false, key);
            String zh = pattern(true, key);
            check(!en.isEmpty() && !zh.isEmpty(), "empty translation: " + key);
            check(signature(en).equals(signature(zh)), "format arguments differ: " + key);
        }
        check(!pattern(false, "trust_title").equals(pattern(true, "trust_title")), "trust prompt fell back to English");
        check(String.format(Locale.ROOT, pattern(true, "save_count"), 7).contains("7"), "save count cannot be formatted");
    }

    private static String signature(String value) {
        Matcher find = Pattern.compile("%[sd]").matcher(value);
        StringBuilder types = new StringBuilder();
        while (find.find()) types.append(find.group());
        return types.toString();
    }

    @Test public void fields() {
        check(validId("Test_01") && validId("a".repeat(64)), "valid instance IDs rejected");
        check(!validId("../one") && !validId("-one") && !validId("a".repeat(65)), "invalid instance IDs accepted");
        check(port("1") == 1 && port("65535") == 65535, "port endpoints rejected");
        check(port("0") < 0 && port("65536") < 0 && port("-1") < 0 && port("abc") < 0, "invalid port accepted");
        check(validKey(""), "blank key must keep the saved key");
        check(validKey("0123456789AbCdEf".repeat(4)), "valid hex key rejected");
        check(!validKey("a".repeat(63)) && !validKey("z".repeat(64)), "invalid secret accepted");
    }

    @Test public void diagnostics() {
        check(noticeColor("Error: read failed") == ERROR, "error color missing");
        check(noticeColor("Warning: incompatible") == WARNING, "warning color missing");
        check(noticeColor("Reloaded") == OK, "success color missing");
        check(breakWords("A😀B🌿C", 2).equals("A😀 B🌿 C"), "wrapping split a supplementary character");
        check(breakWords("ab\ncd ef", 2).equals("ab\ncd ef"), "wrapping changed ordinary text");
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }
}
