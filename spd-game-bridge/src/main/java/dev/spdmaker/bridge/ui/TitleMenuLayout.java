package dev.spdmaker.bridge.ui;

import java.util.ArrayList;
import java.util.List;
import dev.spdmaker.api.TitleMenuItemSpec;

/** Geometry in title camera pixels, independent of GL. */
final class TitleMenuLayout {
    static final int GAP = 2;
    final int left, top, width, height, primary, columns, slots, corners;

    TitleMenuLayout(boolean landscape, int safeLeft, int safeRight, int top, int bottom, int primaryCount) {
        int available = Math.max(0, safeRight - safeLeft);
        width = Math.min(available, landscape ? 258 : 158);
        left = safeLeft + (available - width) / 2;
        this.top = top;
        height = bottom - top >= 86 ? 20 : 18;
        primary = Math.min(primaryCount, landscape && width >= 198 ? 3 : 2);
        columns = landscape && width >= 252 && bottom - top < 4 * (height + GAP) ? 4 : width >= 168 ? 3 : 2;
        int rows = Math.max(0, Math.min(5, (bottom - top + GAP) / (height + GAP) - (primary > 0 ? 1 : 0)));
        slots = rows * columns;
        corners = Math.min(3, Math.max(0, (width - 44) / 16));
    }

    List<TitleMenuItemSpec> allocate(List<TitleMenuItemSpec> source, List<TitleMenuItemSpec> overflow) {
        List<TitleMenuItemSpec> main = new ArrayList<>();
        List<TitleMenuItemSpec> grid = new ArrayList<>();
        int primaryLeft = primary, cornerLeft = corners;
        for (TitleMenuItemSpec item : source) {
            if (item.section == TitleMenuItemSpec.Section.PRIMARY && primaryLeft > 0) {
                main.add(item);
                primaryLeft--;
            } else if (item.section == TitleMenuItemSpec.Section.CORNER && cornerLeft > 0) {
                main.add(item);
                cornerLeft--;
            } else grid.add(item);
        }
        if (grid.size() > slots) {
            int visible = Math.max(0, slots - 1);
            // Never let a flood of high-priority third-party entries push official access out.
            for (int i = 0; i < visible; i++) {
                if (grid.get(i).id.startsWith("vanilla:")) continue;
                for (int j = visible; j < grid.size(); j++) {
                    if (grid.get(j).id.equals("spd_bridge:mods") || grid.get(j).id.equals("spd_multiplayer:multiplayer")) {
                        java.util.Collections.swap(grid, i, j);
                        break;
                    }
                }
            }
            overflow.addAll(grid.subList(visible, grid.size()));
            main.addAll(grid.subList(0, visible));
        } else main.addAll(grid);
        return main;
    }
}
