package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.messages.Languages;
import dev.spdmaker.api.Vfs;

import java.util.ArrayList;
import java.util.List;

/** Resolves mod text before the game's existing vanilla lookup and formatting logic. */
public final class AssetMessages {
    private static volatile String[][] candidates;

    private AssetMessages() { }

    public static String find(String key, Languages language, String[] bundleBases) {
        if (key.indexOf(':') >= 0) return Vfs.findText(key, language.code());
        String[][] paths = candidates;
        if (paths == null) {
            if (!Vfs.hasPropertyOverlays()) return null;
            paths = initialize(bundleBases);
        }
        return Vfs.overlayText(key, paths[language.ordinal()]);
    }

    private static synchronized String[][] initialize(String[] bundleBases) {
        if (candidates != null) return candidates;
        Languages[] languages = Languages.values();
        String[][] paths = new String[languages.length][];
        for (Languages language : languages) {
            List<String> ordered = new ArrayList<>();
            String code = language.code();
            int dialect = code.indexOf('-');
            if (language != Languages.ENGLISH) {
                add(ordered, bundleBases, '_' + code);
                if (dialect > 0) {
                    add(ordered, bundleBases, '_' + code.replace('-', '_'));
                    add(ordered, bundleBases, '_' + code.substring(0, dialect));
                } else if (language == Languages.INDONESIAN) {
                    add(ordered, bundleBases, "_id");
                }
            }
            add(ordered, bundleBases, "_en");
            add(ordered, bundleBases, "");
            paths[language.ordinal()] = ordered.toArray(new String[0]);
        }
        candidates = paths;
        return paths;
    }

    private static void add(List<String> paths, String[] bases, String suffix) {
        for (String base : bases) paths.add(base + suffix + ".properties");
    }
}
