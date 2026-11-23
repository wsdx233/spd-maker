package dev.spdmaker.bridge.ui;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.TitleScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.ui.IconButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.ScrollPane;
import com.shatteredpixel.shatteredpixeldungeon.ui.StyledButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndOptions;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTitledMessage;
import com.watabou.input.PointerEvent;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.Group;
import com.watabou.noosa.Image;
import com.watabou.noosa.audio.Sample;
import com.watabou.noosa.ui.Component;
import com.watabou.utils.DeviceCompat;
import com.watabou.utils.RectF;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.TitleMenu;
import dev.spdmaker.api.TitleMenuItemSpec;
import dev.spdmaker.api.TitleMenuItemSpec.Section;
import dev.spdmaker.lua.LuaMods;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntConsumer;

/** The upstream title and its specialized buttons still own vanilla behavior. */
public final class TitleMenuView extends Group {
    private static final String[] VANILLA = {"play", "support", "rankings", "journal", "news", "changes", "settings", "about"};
    private final TitleScene scene;
    private final Image title;
    private final IconButton fadeButton;
    private final Map<String, StyledButton> originals = new LinkedHashMap<>();
    private final List<TitleMenuItemSpec> defaults = new ArrayList<>();
    private Group owned;
    private final Map<TitleMenuItemSpec, Component> widgets = new IdentityHashMap<>();
    private final Map<StyledButton, String> fittedLabels = new IdentityHashMap<>();
    private final List<TitleMenuItemSpec> overflow = new ArrayList<>();
    private List<TitleMenuItemSpec> resolved, shown;
    private Object revision;
    private float alpha = 1f;
    private float refresh;

    public static void registerBuiltins() {
        TitleMenu.installDialogs(new TitleMenu.Dialogs() {
            @Override public String language() { return Messages.lang().code(); }
            @Override public void message(String title, String message) {
                if (Game.scene() instanceof TitleScene) Game.scene().addToFront(new WndTitledMessage(Icons.INFO.get(), title, message));
            }
            @Override public void options(String title, String message, List<String> choices, IntConsumer selected) {
                if (Game.scene() instanceof TitleScene) Game.scene().addToFront(new WndOptions(title, message, choices.toArray(new String[0])) {
                    @Override protected void onSelect(int index) { safe(() -> selected.accept(index)); }
                });
            }
        });
        ModRuntime.load("spd_bridge", context -> {
            context.messages("en", "title_en.properties");
            context.messages("zh", "title_zh.properties");
            context.titleMenu().add(TitleMenuItemSpec.builder("mods", () -> ShatteredPixelDungeon.switchNoFade(ModsScene.class))
                    .label(() -> Messages.get("spd_bridge:mods")).icon(TitleMenuItemSpec.Icon.vanilla("BACKPACK_LRG"))
                    .priority(100).badge(TitleMenuView::modsBadge).build());
        }, path -> TitleMenuView.class.getResourceAsStream(path));
    }

    private static TitleMenuItemSpec.Badge modsBadge() {
        for (String line : LuaMods.notices()) if (line.startsWith("Error:")) return new TitleMenuItemSpec.Badge("!", 0xffad75);
        int count = LuaMods.activeCount();
        return count == 0 ? null : new TitleMenuItemSpec.Badge(Integer.toString(count), 0xa5d4bc);
    }

    public TitleMenuView(TitleScene scene, Image title, IconButton fadeButton, StyledButton... originals) {
        this.scene = scene;
        this.title = title;
        this.fadeButton = fadeButton;
        for (int i = 0; i < VANILLA.length; i++) {
            String id = "vanilla:" + VANILLA[i];
            StyledButton button = originals[i];
            this.originals.put(id, button);
            defaults.add(TitleMenuItemSpec.builder(id, () -> ((MenuAccess.Action) button).spdBridge$titleClick())
                    .section(i == 0 ? Section.PRIMARY : Section.GRID).priority(40 - i).build());
        }
        refresh(true);
    }

    @Override public synchronized void update() {
        Object latest = TitleMenu.revision();
        if (latest != revision || (refresh -= Game.elapsed) <= 0f) {
            refresh = 0.25f;
            refresh(latest != revision);
        }
        super.update();
    }

    private void refresh(boolean changed) {
        if (changed) {
            revision = TitleMenu.revision();
            resolved = TitleMenu.resolve(defaults);
        }
        List<TitleMenuItemSpec> visible = new ArrayList<>();
        for (TitleMenuItemSpec item : resolved) if (visible(item)) visible.add(item);
        if (changed || !visible.equals(shown)) rebuild(visible);
        for (Map.Entry<TitleMenuItemSpec, Component> entry : widgets.entrySet()) {
            if (entry.getValue() instanceof Entry) ((Entry) entry.getValue()).refreshLabel();
            else if (entry.getValue() instanceof StyledButton) fitOriginal((StyledButton) entry.getValue());
        }
        fade(alpha);
    }

    private void rebuild(List<TitleMenuItemSpec> visible) {
        shown = visible;
        for (StyledButton button : originals.values()) { button.visible = false; button.active = false; button.killTooltip(); }
        if (owned != null) {
            remove(owned);
            owned.destroy();
        }
        Group menu = new Group();
        add(menu);
        overflow.clear();
        widgets.clear();
        fittedLabels.clear();
        RectF insets = scene.getCommonInsets();
        int top = (int) Math.ceil(title.y + title.height()) + 3;
        int primaries = 0;
        for (TitleMenuItemSpec item : visible) if (item.section == Section.PRIMARY) primaries++;
        TitleMenuLayout layout = new TitleMenuLayout(PixelScene.landscape(), (int) Math.ceil(insets.left),
                (int) (Camera.main.width - insets.right), top, (int) fadeButton.top() - 3, primaries);
        List<TitleMenuItemSpec> main = layout.allocate(visible, overflow);
        int p = 0, g = 0, c = 0;
        for (TitleMenuItemSpec item : main) {
            boolean primary = item.section == Section.PRIMARY && p < layout.primary;
            boolean corner = item.section == Section.CORNER && c < layout.corners;
            StyledButton original = originals.get(item.id);
            Component widget;
            if (corner) widget = corner(item, original);
            else if (original != null && item == defaults.get(java.util.Arrays.asList(VANILLA).indexOf(item.id.substring(8)))) widget = original;
            else widget = new Entry(item, original, false);
            widgets.put(item, widget);
            if (widget != original) menu.add(widget);
            widget.visible = true;
            if (corner) {
                widget.setRect(layout.left + c++ * 16, fadeButton.top(), 16, 16);
            } else if (primary) {
                position(widget, layout, 0, p++, layout.primary);
            } else {
                position(widget, layout, (layout.primary > 0 ? 1 : 0) + g / layout.columns, g % layout.columns, layout.columns);
                g++;
            }
        }
        if (!overflow.isEmpty()) {
            TitleMenuItemSpec more = TitleMenuItemSpec.builder("spd_bridge:more", () -> scene.addToFront(new MoreWindow(new ArrayList<>(overflow))))
                    .label(() -> Messages.get("spd_bridge:more")).icon(TitleMenuItemSpec.Icon.vanilla("PLUS")).build();
            Component widget;
            if (layout.slots == 0) {
                widget = corner(more, null);
                widget.setRect(fadeButton.left() - 18, fadeButton.top(), 16, 16);
            } else {
                widget = new Entry(more, null, false);
                position(widget, layout, (layout.primary > 0 ? 1 : 0) + g / layout.columns, g % layout.columns, layout.columns);
            }
            widgets.put(more, widget);
            menu.add(widget);
        }
        // The previous custom group is gone; keep the current group for the next refresh.
        owned = menu;
    }

    private void fitOriginal(StyledButton button) {
        RenderedTextBlock label = ((MenuAccess.Label) button).spdBridge$titleLabel();
        String value = label.text();
        if (Objects.equals(value, fittedLabels.put(button, value))) return;
        float zoom = 1f / Math.round(PixelScene.defaultZoom * DeviceCompat.getRealPixelScaleX());
        label.zoom(zoom);
        float space = Math.max(1, button.width() - 5 - (button.icon() == null ? 0 : button.icon().width() + 2));
        if (label.width() > space) label.zoom(zoom * space / label.width());
        button.setPos(button.left(), button.top());
    }

    private static void position(Component widget, TitleMenuLayout layout, int row, int col, int columns) {
        int pitch = layout.width + TitleMenuLayout.GAP;
        int x = pitch * col / columns;
        int width = pitch * (col + 1) / columns - x - TitleMenuLayout.GAP;
        widget.setRect(layout.left + x, layout.top + row * (layout.height + TitleMenuLayout.GAP), width, layout.height);
    }

    public void fade(float opacity) {
        alpha = Math.max(0f, Math.min(1f, opacity));
        for (Map.Entry<TitleMenuItemSpec, Component> entry : widgets.entrySet()) {
            Component view = entry.getValue();
            boolean enabled = alpha > 0f && enabled(entry.getKey());
            if (view instanceof Entry) ((Entry) view).applyFade(alpha, enabled);
            else if (view instanceof StyledButton) {
                ((StyledButton) view).enable(enabled);
                ((StyledButton) view).alpha(alpha);
            } else if (view instanceof IconButton) {
                IconButton icon = (IconButton) view;
                icon.enable(enabled);
                if (icon.icon() != null) icon.icon().alpha(alpha * (enabled ? 1f : 0.3f));
                if (!enabled) icon.killTooltip();
            }
        }
        // updateFade operates on the originals, including the vanilla fade-reset input sentinel.
        for (StyledButton original : originals.values()) if (!original.visible) original.active = false;
        StyledButton play = originals.get("vanilla:play");
        if (!play.visible) play.active = alpha > 0f;
    }

    private static IconButton corner(TitleMenuItemSpec item, StyledButton fallback) {
        Image sprite = icon(item, fallback);
        return new IconButton(sprite == null ? Icons.INFO.get() : sprite) {
            @Override protected String hoverText() { return label(item, fallback); }
            @Override protected void onClick() { safe(item.onClick); }
            @Override protected boolean onLongClick() { return longClick(item, fallback); }
        };
    }

    private static String label(TitleMenuItemSpec item, StyledButton fallback) {
        String text = null;
        if (item.label != null) try { text = item.label.get(); } catch (RuntimeException e) { report(e); }
        if (text == null || text.trim().isEmpty()) text = fallback == null ? item.id.substring(item.id.indexOf(':') + 1) : fallback.text();
        text = text.replace('\n', ' ').replace('\r', ' ');
        return text.length() <= 100 ? text : text.substring(0, 100);
    }

    private static boolean visible(TitleMenuItemSpec item) {
        try { return item.visibleWhen == null || item.visibleWhen.getAsBoolean(); }
        catch (RuntimeException e) { report(e); return false; }
    }

    private static boolean enabled(TitleMenuItemSpec item) {
        try { return item.enabledWhen == null || item.enabledWhen.getAsBoolean(); }
        catch (RuntimeException e) { report(e); return false; }
    }

    private static Image icon(TitleMenuItemSpec item, StyledButton fallback) {
        Image image = fallback == null || fallback.icon() == null ? null : new Image(fallback.icon());
        try {
            if (item.icon != null) switch (item.icon.kind) {
                case VANILLA: image = Icons.valueOf(item.icon.name).get(); break;
                case ITEM: image = new ItemSprite(item.icon.image); break;
                case PNG: image = new Image(item.iconOwner + ':' + item.icon.name); break;
            }
        } catch (RuntimeException e) { report(e); }
        if (image != null && Math.max(image.width(), image.height()) > 16f) image.scale.set(16f / Math.max(image.width(), image.height()));
        return image;
    }

    private static boolean longClick(TitleMenuItemSpec item, StyledButton fallback) {
        if (item.onLongClick != null) { safe(item.onLongClick); return true; }
        return fallback != null && ((MenuAccess.Action) fallback).spdBridge$titleLongClick();
    }

    private static void safe(Runnable action) {
        if (action != null) try { action.run(); } catch (RuntimeException e) { report(e); }
    }

    private static void report(RuntimeException error) { Game.reportException(error); }

    private static final class Entry extends StyledButton {
        private final TitleMenuItemSpec item;
        private final StyledButton fallback;
        private final RenderedTextBlock badge;
        private String full;
        private int color;

        Entry(TitleMenuItemSpec item, StyledButton fallback, boolean scroll) {
            super(Chrome.Type.GREY_BUTTON_TR, label(item, fallback), 8);
            this.item = item;
            this.fallback = fallback;
            text.setHightlighting(false);
            icon(TitleMenuView.icon(item, fallback));
            badge = PixelScene.renderTextBlock(6);
            badge.setHightlighting(false);
            badge.visible = false;
            add(badge);
            refreshLabel();
            if (scroll) hotArea.kill();
        }

        void refreshLabel() {
            String label = label(item, fallback);
            TitleMenuItemSpec.Badge value = null;
            if (item.badge != null) try { value = item.badge.get(); } catch (RuntimeException e) { report(e); }
            boolean reposition = !Objects.equals(full, label);
            full = label;
            String mark = value == null ? "" : value.text;
            if (mark.length() > 3) mark = mark.substring(0, 3);
            if (!Objects.equals(mark, badge.text())) { badge.text(mark); reposition = true; }
            badge.visible = !mark.isEmpty();
            if (value != null && color != value.color) badge.hardlight(color = value.color);
            if (reposition && width() > 0) layout();
        }

        @Override protected void layout() {
            if (full != null && width() > 0f) {
                float space = width() - 7 - (icon == null ? 0 : icon.width() + 2) - (badge.visible ? badge.width() + 2 : 0);
                text.text(full);
                if (text.width() > space) {
                    int end = full.length();
                    do { end = full.offsetByCodePoints(end, -1); text.text(full.substring(0, end) + "…"); }
                    while (end > 0 && text.width() > space);
                }
            }
            super.layout();
            if (badge != null && badge.visible) {
                badge.setPos(right() - badge.width() - 3, top() + 2);
                float limit = badge.left() - 2;
                if (text.right() > limit) {
                    float shift = text.right() - limit;
                    text.setPos(text.left() - shift, text.top());
                    if (icon != null) icon.x -= shift;
                }
                PixelScene.align(badge);
            }
        }

        void applyFade(float alpha, boolean enabled) {
            enable(enabled);
            bg.alpha(alpha);
            text.alpha(alpha * (enabled ? 1f : 0.3f));
            if (icon != null) icon.alpha(alpha * (enabled ? 1f : 0.3f));
            badge.alpha(alpha * (enabled ? 1f : 0.3f));
            if (!enabled) killTooltip();
        }

        @Override protected String hoverText() { return full; }
        @Override protected void onClick() { safe(item.onClick); }
        @Override protected boolean onLongClick() { return longClick(item, fallback); }
    }

    private final class MoreWindow extends Window {
        MoreWindow(List<TitleMenuItemSpec> items) {
            Object openedRevision = TitleMenu.revision();
            int width = Math.min(176, Camera.main.width - 24);
            int viewport = Math.max(22, Math.min(items.size() * 21, Camera.main.height - 50));
            resize(width, viewport + 16);
            RenderedTextBlock heading = PixelScene.renderTextBlock(Messages.get("spd_bridge:more"), 9);
            heading.hardlight(TITLE_COLOR);
            heading.setPos(2, 1);
            add(heading);
            Component content = new Component();
            List<Entry> rows = new ArrayList<>();
            ScrollPane pane = new ScrollPane(content) {
                private long down;
                @Override protected void createChildren() {
                    super.createChildren();
                    controller.destroy();
                    remove(controller);
                    controller = new PointerController() {
                        @Override protected void onPointerDown(PointerEvent event) { down = System.nanoTime(); }
                    };
                    addToFront(controller);
                }
                @Override public void onClick(float x, float y) {
                    int i = (int) y / 21;
                    if (x < 0 || x >= width - 3 || y < 0 || i >= rows.size() || y - i * 21 >= 19) return;
                    TitleMenuItemSpec item = items.get(i);
                    if (openedRevision != TitleMenu.revision() || !visible(item) || !enabled(item)) return;
                    boolean hold = System.nanoTime() - down >= 500_000_000L && (item.onLongClick != null || originals.containsKey(item.id));
                    Sample.INSTANCE.play(Assets.Sounds.CLICK);
                    hide();
                    if (!hold || !rows.get(i).onLongClick()) rows.get(i).onClick();
                }
            };
            for (int i = 0; i < items.size(); i++) {
                TitleMenuItemSpec item = items.get(i);
                Entry row = new Entry(item, originals.get(item.id), true);
                content.add(row);
                row.setRect(0, 21 * i, width - 3, 19);
                row.applyFade(1f, enabled(item));
                rows.add(row);
            }
            content.setSize(width, items.size() * 21);
            add(pane);
            pane.setRect(0, 15, width, viewport);
        }
    }
}
