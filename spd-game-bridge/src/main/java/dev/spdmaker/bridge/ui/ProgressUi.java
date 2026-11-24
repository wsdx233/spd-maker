package dev.spdmaker.bridge.ui;

import com.shatteredpixel.shatteredpixeldungeon.effects.BadgeBanner;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.CheckBox;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.RedButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.ScrollPane;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTitledMessage;
import com.watabou.noosa.Game;
import com.watabou.noosa.Image;
import com.watabou.noosa.ui.Component;
import dev.spdmaker.api.BadgeSpec;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.bridge.ModProgress;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Native widgets shared by the challenge window and the journal's badge tab. */
public final class ProgressUi {
    private ProgressUi() { }

    public static ScrollPane challengeRows(Component rows, List<CheckBox> boxes, List<Runnable> details,
                                           boolean editable, int boxWidth, int rowWidth) {
        return new ScrollPane(rows) {
            @Override public void onClick(float x, float y) {
                int i = (int) y / 17;
                if (x < 0 || x >= rowWidth || y < 0 || i >= boxes.size() || y - i * 17 >= 16) return;
                if (x >= boxWidth) details.get(i).run();
                else if (editable) boxes.get(i).checked(!boxes.get(i).checked());
            }
        };
    }

    public static RedButton galleryButton() {
        RedButton button = new RedButton("Mod badges") {
            @Override protected void onClick() {
                super.onClick();
                Game.scene().addToFront(new Gallery());
            }
        };
        button.icon(Icons.BADGES.get());
        return button;
    }

    private static final class Gallery extends Window {
        private final ScrollPane pane;

        Gallery() {
            super(124, Math.max(34, Math.min(144, PixelScene.uiCamera.height - 24)));
            RenderedTextBlock title = PixelScene.renderTextBlock("Mod badges", 9);
            title.hardlight(TITLE_COLOR);
            title.setPos((width - title.width()) / 2, 2);
            add(title);
            List<Runnable> details = new ArrayList<>();
            Component rows = new Component();
            Set<String> unlocked = ModProgress.unlockedBadges();
            for (Map.Entry<String, BadgeSpec> entry : ModRuntime.badges().entrySet()) {
                String id = entry.getKey();
                BadgeSpec spec = entry.getValue();
                boolean earned = unlocked.contains(id);
                int y = 20 * details.size();
                Image icon = badgeIcon(id, spec, earned);
                icon.x = 1;
                icon.y = y + (20 - icon.height()) / 2;
                rows.add(icon);
                RenderedTextBlock label = PixelScene.renderTextBlock(shortName(spec.name), 6);
                label.maxWidth(width - 23);
                label.hardlight(earned ? TITLE_COLOR : 0xAAAAAA);
                label.setPos(19, y + (20 - label.height()) / 2);
                rows.add(label);
                details.add(() -> Game.scene().addToFront(new WndTitledMessage(badgeIcon(id, spec, earned),
                        spec.name, (earned ? "Unlocked" : "Locked") + " · Tier " + spec.tier + "\n\n" + spec.desc)));
            }
            rows.setSize(width, Math.max(1, 20 * details.size()));
            pane = new ScrollPane(rows) {
                @Override public void onClick(float x, float y) {
                    int i = (int) y / 20;
                    if (y >= 0 && i < details.size()) details.get(i).run();
                }
            };
            add(pane);
            pane.setRect(0, 14, width, height - 14);
        }

        @Override public void offset(int x, int y) {
            super.offset(x, y);
            if (pane != null) pane.setPos(0, 14);
        }
    }

    public static String shortName(String name) {
        String line = name.replace('\n', ' ').replace('\r', ' ');
        int end = line.offsetByCodePoints(0, Math.min(24, line.codePointCount(0, line.length())));
        return end < line.length() ? line.substring(0, end) + "…" : line;
    }

    public static Image fitIcon(Image art, float size) {
        art.scale.set(size / Math.max(art.width, art.height));
        return art;
    }

    private static Image badgeIcon(String id, BadgeSpec spec, boolean earned) {
        Image art = fitIcon(ModProgress.icon(id, spec.icon, BadgeBanner.image(ModProgress.badgeImage(spec.tier))), 16);
        if (!earned) art.brightness(0.4f);
        return art;
    }
}
