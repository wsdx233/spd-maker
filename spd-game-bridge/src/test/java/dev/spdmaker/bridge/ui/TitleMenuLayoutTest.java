package dev.spdmaker.bridge.ui;

import dev.spdmaker.api.TitleMenuItemSpec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class TitleMenuLayoutTest {
    @Test public void overflowKeepsOfficialAccessAndFitsBothOrientations() {
        check(true, 256, 70, 126);
        check(false, 135, 106, 193);
        check(true, 348, 78, 160);
    }
    private static void check(boolean landscape, int w, int top, int bottom) {
        List<TitleMenuItemSpec> source = new ArrayList<>();
        source.add(item("vanilla:play", TitleMenuItemSpec.Section.PRIMARY));
        source.add(item("spd_multiplayer:multiplayer", TitleMenuItemSpec.Section.PRIMARY));
        for (int i = 0; i < 60; i++) source.add(item("addon:item-" + i, TitleMenuItemSpec.Section.GRID));
        source.add(item("spd_bridge:mods", TitleMenuItemSpec.Section.GRID));
        TitleMenuLayout layout = new TitleMenuLayout(landscape, 3, w - 3, top, bottom, 2);
        List<TitleMenuItemSpec> extra = new ArrayList<>();
        List<TitleMenuItemSpec> main = layout.allocate(source, extra);
        assertTrue(main.contains(source.get(0)));
        assertTrue(main.contains(source.get(1)));
        assertTrue(main.contains(source.get(source.size() - 1)));
        assertFalse(extra.isEmpty());
        assertEquals(layout.primary + layout.slots - 1, main.size());
        List<TitleMenuItemSpec> all = new ArrayList<>(main);
        all.addAll(extra);
        assertEquals(source.size(), new HashSet<>(all).size());
        assertEquals(source.size(), all.size());
        int rows = 1 + layout.slots / layout.columns;
        assertTrue(top + rows * (layout.height + TitleMenuLayout.GAP) - TitleMenuLayout.GAP <= bottom);
        assertTrue(layout.left >= 3 && layout.left + layout.width <= w - 3);
    }
    private static TitleMenuItemSpec item(String id, TitleMenuItemSpec.Section section) {
        return TitleMenuItemSpec.builder(id, () -> { }).section(section).build();
    }
}
