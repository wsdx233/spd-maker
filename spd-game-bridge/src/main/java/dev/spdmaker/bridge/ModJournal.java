package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.ui.ScrollingGridPane;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndJournal;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndJournalItem;
import com.watabou.noosa.Image;
import com.watabou.utils.Bundle;
import com.watabou.utils.FileUtils;
import dev.spdmaker.api.MobSpec;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.WeaponSpec;

import java.io.IOException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Discovery keys are stable IDs, separate from vanilla's Class-keyed catalog and badge totals. */
public final class ModJournal {
    private static final String KEY = "spd_bridge.discovered";
    private static final Set<String> seen = new HashSet<>();
    private static boolean dirty;

    private ModJournal() { }

    public static synchronized void discover(String kind, String id) {
        if (Authority.active()) return;
        dirty |= seen.add(kind + '/' + id);
    }

    private static synchronized boolean seen(String kind, String id) {
        return seen.contains(kind + '/' + id);
    }

    public static synchronized boolean dirty() { return dirty; }

    public static synchronized void restore(Bundle bundle) {
        if (bundle.contains(KEY)) {
            String[] ids = bundle.getStringArray(KEY);
            if (ids != null) Collections.addAll(seen, ids);
        }
    }

    public static synchronized void save(String path, Bundle bundle) throws IOException {
        if (!seen.isEmpty()) bundle.put(KEY, seen.toArray(new String[seen.size()]));
        FileUtils.bundleToFile(path, bundle);
        dirty = false;
    }

    public static void append(ScrollingGridPane grid, int tab) {
        if (tab == 0 && !ModRuntime.weapons().isEmpty()) {
            grid.addHeader("Mods");
            for (WeaponSpec spec : ModRuntime.weapons()) {
                RegisteredWeapon item = new RegisteredWeapon(spec.id);
                boolean seen = seen("weapon", spec.id);
                grid.addItem(new Entry(new ItemSprite(item), seen, seen ? item.name() : "???",
                        seen ? item.desc() : Messages.get(WndJournal.CatalogTab.class, "not_seen_item")));
            }
        } else if (tab == 2 && !ModRuntime.mobs().isEmpty()) {
            grid.addHeader("Mods");
            for (MobSpec spec : ModRuntime.mobs()) {
                RegisteredMob mob = new RegisteredMob(spec);
                boolean seen = seen("mob", spec.id);
                grid.addItem(new Entry(mob.sprite(), seen, seen ? mob.name() : "???",
                        seen ? mob.description() : Messages.get(WndJournal.CatalogTab.class, "not_seen_enemy")));
            }
        }
    }

    private static final class Entry extends ScrollingGridPane.GridItem {
        private final String title;
        private final String description;

        Entry(Image image, boolean seen, String title, String description) {
            super(image);
            this.title = title;
            this.description = description;
            if (!seen) {
                image.lightness(0);
                hardLightBG(2f, 1f, 2f);
            }
        }

        @Override public boolean onClick(float x, float y) {
            if (!inside(x, y)) return false;
            WndJournalItem detail = new WndJournalItem(new Image(icon), title, description);
            if (ShatteredPixelDungeon.scene() instanceof GameScene) GameScene.show(detail);
            else ShatteredPixelDungeon.scene().addToFront(detail);
            return true;
        }
    }
}
