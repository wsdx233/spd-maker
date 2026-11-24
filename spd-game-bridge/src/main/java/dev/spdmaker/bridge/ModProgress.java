package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Badges;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.GamesInProgress;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.effects.BadgeBanner;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndChallenges;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndJournal;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.Image;
import com.watabou.noosa.Scene;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.BadgeSpec;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.Names;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Mod progress has its own keys, leaving vanilla challenge masks and badge totals unchanged. */
public final class ModProgress {
    private static final String CHALLENGES = "spd_bridge.challenge_settings";
    private static final String BADGES = "spd_bridge.global_badges";
    private static final Map<GamesInProgress.Info, Set<String>> PREVIEWS = new WeakHashMap<>();
    private static final ThreadLocal<Set<String>> PREVIEW = new ThreadLocal<>();

    private ModProgress() { }

    static Set<String> ids(String[] values) {
        if (values == null || values.length == 0) return Collections.emptySet();
        Set<String> result = new LinkedHashSet<>();
        for (String id : values) if (Names.isQualifiedId(id)) result.add(id);
        return Collections.unmodifiableSet(result);
    }

    private static Set<String> read(String key) {
        String encoded = SPDSettings.getString(key, "");
        return encoded.isEmpty() ? Collections.emptySet() : ids(encoded.split("\n"));
    }

    public static Set<String> selectedChallenges() { return read(CHALLENGES); }

    public static void selectChallenges(Map<String, Boolean> changes) {
        Set<String> selected = new LinkedHashSet<>(selectedChallenges());
        for (Map.Entry<String, Boolean> entry : changes.entrySet()) {
            if (entry.getValue()) selected.add(entry.getKey());
            else selected.remove(entry.getKey());
        }
        SPDSettings.put(CHALLENGES, String.join("\n", selected));
    }

    public static void beginRun(ModDataComponent data) {
        if (Authority.active() || !GamePools.moddedRolls() || ModRuntime.challenges().isEmpty()) {
            data.snapshotChallenges(Collections.emptySet());
            return;
        }
        Set<String> selected = new LinkedHashSet<>(selectedChallenges());
        selected.retainAll(ModRuntime.challenges().keySet());
        data.snapshotChallenges(Collections.unmodifiableSet(selected));
    }

    public static Set<String> runChallenges() {
        ModDataComponent data = ModDataComponent.dungeon();
        return data == null ? Collections.emptySet() : data.challenges();
    }

    public static boolean isChallengeActive(String id) { return runChallenges().contains(id); }

    public static Set<String> displayedChallenges(boolean editable, boolean inGame) {
        Set<String> preview = PREVIEW.get();
        return editable ? selectedChallenges() : preview != null ? preview
                : inGame ? runChallenges() : Collections.emptySet();
    }

    public static synchronized void rememberPreview(GamesInProgress.Info info, Bundle saved) {
        if (info != null) PREVIEWS.put(info, saved == null ? runChallenges() : ModDataComponent.readChallenges(saved));
    }

    public static synchronized Set<String> previewChallenges(GamesInProgress.Info info) {
        return PREVIEWS.getOrDefault(info, Collections.emptySet());
    }

    public static WndChallenges previewWindow(int mask, GamesInProgress.Info info) {
        PREVIEW.set(previewChallenges(info));
        try {
            return new WndChallenges(mask, false);
        } finally {
            PREVIEW.remove();
        }
    }

    public static Set<String> unlockedBadges() { return read(BADGES); }

    public static synchronized boolean unlockBadge(String id) {
        if (Authority.active() || !GamePools.authoritative() || Dungeon.dailyReplay || !Dungeon.customSeedText.isEmpty()) return false;
        BadgeSpec spec = ModRuntime.badge(id);
        if (spec == null) return false;
        Set<String> badges = new LinkedHashSet<>(unlockedBadges());
        if (!badges.add(id)) return false;
        SPDSettings.put(BADGES, String.join("\n", badges));
        if (Game.instance != null) Game.runOnRenderThread(() -> showBadge(id, spec));
        return true;
    }

    public static int badgeImage(int tier) {
        return tier == 1 ? Badges.Badge.CHAMPION_1.image
                : tier == 2 ? Badges.Badge.CHAMPION_2.image : Badges.Badge.CHAMPION_3.image;
    }

    public static Image icon(String id, String path, Image fallback) {
        if (path == null) return fallback;
        try {
            Image image = new Image(id.substring(0, id.indexOf(':') + 1) + path);
            if (image.width > 0 && image.height > 0) return image;
        } catch (RuntimeException e) {
            Game.reportException(e);
        }
        return fallback;
    }

    private static void showBadge(String id, BadgeSpec spec) {
        Scene scene = Game.scene();
        Camera camera = PixelScene.uiCamera;
        if (scene == null || camera == null || Camera.main == null) return;
        GLog.h(Messages.get(Badges.class, "new", spec.name));
        GLog.newLine();
        BadgeBanner banner = BadgeBanner.show(badgeImage(spec.tier));
        Image art = icon(id, spec.icon, null);
        if (art != null) ((BadgeArt) banner).spdBridge$replaceArt(art);
        scene.add(banner);
        float stride = BadgeBanner.SIZE * BadgeBanner.DEFAULT_SCALE;
        float left = (camera.width - BadgeBanner.SIZE - stride * (BadgeBanner.showing.size() - 1)) / 2f;
        for (BadgeBanner shown : BadgeBanner.showing) {
            shown.camera = camera;
            shown.x = PixelScene.align(camera, left);
            shown.y = PixelScene.align(camera, camera.height / 2f - shown.height - 16 - Camera.main.centerOffset.y);
            left += stride;
        }
        WndJournal.last_index = 4;
        WndJournal.BadgesTab.global = true;
    }

    public interface BadgeArt {
        void spdBridge$replaceArt(Image art);
    }
}
