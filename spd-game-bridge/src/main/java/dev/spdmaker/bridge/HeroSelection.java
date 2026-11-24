package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.HeroSelectScene;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndOptions;
import com.watabou.noosa.Game;
import com.watabou.noosa.Image;
import dev.spdmaker.api.ModRuntime;

import java.util.ArrayList;
import java.util.List;

/** Paginated custom entries in the original hero picker. No extra enum values per hero. */
public final class HeroSelection {
    private static final int PAGE_SIZE = 4;
    private HeroSelection() { }

    public interface Picker {
        void spdBridge$selectCustomHero(String id);
    }

    public static boolean open() {
        if (NativeHeroSelect.active() || !(Game.scene() instanceof HeroSelectScene)) return false;
        List<String> heroes = new ArrayList<>(ModRuntime.heroes().keySet());
        if (heroes.size() < 2) return false;
        show((HeroSelectScene) Game.scene(), heroes, Math.max(0, heroes.indexOf(HeroArchetypes.selectedId())) / PAGE_SIZE);
        return true;
    }

    private static void show(HeroSelectScene scene, List<String> heroes, int page) {
        int start = page * PAGE_SIZE;
        int count = Math.min(PAGE_SIZE, heroes.size() - start);
        List<String> entries = new ArrayList<>(count + 2);
        for (int i = 0; i < count; i++) entries.add(Messages.titleCase(HeroArchetypes.name(heroes.get(start + i))));
        boolean back = page > 0;
        if (back) entries.add("‹");
        if (start + count < heroes.size()) entries.add("›");
        Window options = new WndOptions("Mods", (page + 1) + " / " + ((heroes.size() + PAGE_SIZE - 1) / PAGE_SIZE),
                entries.toArray(new String[0])) {
            @Override protected boolean hasIcon(int index) {
                return index < count && ModRuntime.hero(heroes.get(start + index)).avatar != null;
            }
            @Override protected Image getIcon(int index) {
                return HeroArchetypes.avatar(heroes.get(start + index));
            }
            @Override protected void onSelect(int index) {
                if (Game.scene() != scene) return;
                if (index < count) ((Picker) scene).spdBridge$selectCustomHero(heroes.get(start + index));
                else show(scene, heroes, index == count && back ? page - 1 : page + 1);
            }
        };
        scene.addToFront(options);
    }
}
