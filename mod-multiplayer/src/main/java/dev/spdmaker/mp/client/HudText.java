package dev.spdmaker.mp.client;

import com.shatteredpixel.shatteredpixeldungeon.messages.Languages;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.PropertyResourceBundle;
import java.util.ResourceBundle;

final class HudText {
    private static final ResourceBundle EN = bundle("room_hud.properties");
    private static final ResourceBundle ZH = bundle("room_hud_zh_CN.properties");

    private HudText() { }

    static String text(String key) { return (Messages.lang() == Languages.CHI_SMPL ? ZH : EN).getString(key); }

    static String text(String key, Object... args) { return Messages.format(text(key), args); }

    private static ResourceBundle bundle(String name) {
        try (InputStream stream = HudText.class.getResourceAsStream(name);
                InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return new PropertyResourceBundle(reader);
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }
}
