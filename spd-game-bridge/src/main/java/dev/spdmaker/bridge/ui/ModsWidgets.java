package dev.spdmaker.bridge.ui;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.messages.Languages;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.CheckBox;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.ScrollPane;
import com.shatteredpixel.shatteredpixeldungeon.ui.StyledButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.watabou.noosa.ColorBlock;
import com.watabou.noosa.Game;
import com.watabou.noosa.Group;
import com.watabou.noosa.Image;
import com.watabou.noosa.NinePatch;
import com.watabou.noosa.PointerArea;
import com.watabou.noosa.audio.Sample;
import com.watabou.noosa.ui.Component;
import java.util.ArrayList;
import java.util.List;

import static dev.spdmaker.bridge.ui.ModsPresentation.*;

/** Pixel widgets shared by the full-screen center and its dialogs. */
final class ModsWidgets {
    private ModsWidgets() { }

    static String text(String key, Object... args) {
        String pattern = ModsPresentation.pattern(Messages.lang() == Languages.CHI_SMPL, key);
        return args.length == 0 ? pattern : Messages.format(pattern, args);
    }

    static RenderedTextBlock label(Group owner, String value, int size, int color, float x, float y, int width) {
        RenderedTextBlock label = PixelScene.renderTextBlock(size);
        label.setHightlighting(false);
        // Use native wrapping, but give unbroken content a safe break at the widest glyphs.
        label.text(breakWords(value, Math.max(1, width / (size + 1))), width);
        label.hardlight(color);
        label.setPos(x, y);
        PixelScene.align(label);
        owner.add(label);
        return label;
    }

    static NinePatch background(Group owner, Chrome.Type type, float x, float y, int width, int height) {
        NinePatch image = Chrome.get(type);
        image.x = x;
        image.y = y;
        image.size(width, height);
        owner.addToBack(image);
        return image;
    }

    static void icon(Group owner, Icons type, float x, float y, int color) {
        Image image = type.get();
        image.x = x;
        image.y = y;
        image.hardlight(color);
        PixelScene.align(image);
        owner.add(image);
    }

    static StyledButton button(Group owner, String name, String help, Icons icon, Runnable action,
                               float x, float y, int width, int height) {
        StyledButton button = new StyledButton(Chrome.Type.GREY_BUTTON_TR, name, 7) {
            @Override protected void onClick() { action.run(); }
            @Override protected String hoverText() { return help; }
        };
        if (icon != null) button.icon(icon.get());
        button.multiline = true;
        owner.add(button);
        button.setRect(x, y, width, height);
        return button;
    }

    static void clickSound() { Sample.INSTANCE.play(Assets.Sounds.CLICK); }

    /** ScrollPane dispatches only taps, so dragging over a checkbox can never toggle a mod. */
    static final class Body extends Component {
        private final List<Hit> hits = new ArrayList<>();
        float pos;
        final int inner;

        Body(int width) { inner = width - 3; } // Reserve the scrollbar lane.

        ScrollPane pane(Group owner, float x, float y, int height) {
            setSize(inner + 3, Math.max(1, pos));
            ScrollPane pane = new ScrollPane(this) {
                @Override public void onClick(float x, float y) {
                    for (Hit hit : hits) {
                        if (hit.control.inside(x, y)) {
                            clickSound();
                            hit.action.run();
                            return;
                        }
                    }
                }
            };
            owner.add(pane);
            pane.setRect(x, y, inner + 3, height);
            return pane;
        }

        void card(float top, Chrome.Type type) {
            background(this, type, 0, top, inner, (int)Math.ceil(pos - top));
            pos = (float)Math.ceil(pos) + GAP;
        }

        void note(String value, int color) {
            float top = pos;
            pos = label(this, value, 7, color, 5, top + 5, inner - 10).bottom() + 5;
            card(top, Chrome.Type.TOAST_TR);
        }

        void rowButton(String name, String help, Icons icon, Runnable action, float x, float y, int width, int height) {
            StyledButton control = new StyledButton(Chrome.Type.GREY_BUTTON_TR, name, 7) {
                { hotArea.blockLevel = PointerArea.NEVER_BLOCK; }
                @Override protected void onPointerDown() { }
                @Override protected String hoverText() { return help; }
            };
            if (icon != null) control.icon(icon.get());
            add(control);
            control.multiline = true;
            control.setRect(x, y, width, height);
            hits.add(new Hit(control, action));
        }

        void rowCheck(String name, String help, boolean checked, Runnable action, float x, float y, int width, int height) {
            CheckBox control = new CheckBox(name) {
                {
                    remove(bg);
                    bg = Chrome.get(Chrome.Type.GREY_BUTTON_TR);
                    addToBack(bg);
                    hotArea.blockLevel = PointerArea.NEVER_BLOCK;
                }
                @Override protected void onClick() { }
                @Override protected void onPointerDown() { }
                @Override protected String hoverText() { return help; }
            };
            control.checked(checked);
            add(control);
            control.setRect(x, y, width, height);
            hits.add(new Hit(control, action));
        }
    }

    private static final class Hit {
        final Component control;
        final Runnable action;
        Hit(Component control, Runnable action) { this.control = control; this.action = action; }
    }

    static int dialogWidth() { return Math.min(PixelScene.landscape() ? 176 : 134, PixelScene.uiCamera.width - 20); }
    static int dialogHeight() { return PixelScene.uiCamera.height - 18; }

    static class Dialog extends Window {
        final int available = dialogWidth();
        float row;

        Dialog(String title, int color) {
            row = label(this, title, 9, color, 2, 2, available - 4).bottom() + 5;
        }

        final void description(String value) {
            row = label(this, value, 7, MUTED, 2, row, available - 4).bottom() + 4;
        }

        final void actions(String first, Runnable yes, String second, Runnable no) {
            int count = second == null ? 1 : 2;
            button(this, first, first, null, yes, 0, row, columnWidth(available, 0, count), BUTTON);
            if (second != null) button(this, second, second, null, no, columnEdge(available, 1, count), row,
                    columnWidth(available, 1, count), BUTTON);
            row += BUTTON;
        }

        final void fit() { resize(available, (int)Math.ceil(row)); }
    }

    static final class Choice extends Dialog {
        private final Runnable reject;
        private final boolean required;

        Choice(String title, String body, List<String> details, int tint, String accept, Runnable yes,
               String cancel, Runnable no, boolean required) {
            super(title, tint);
            this.required = required;
            this.reject = no;
            Body scroll = new Body(available);
            scroll.note(body, details.isEmpty() ? MUTED : WARNING);
            for (String detail : details) scroll.note(detail, WARNING);
            int scrollHeight = Math.max(14, Math.min((int)scroll.pos, dialogHeight() - (int)Math.ceil(row) - BUTTON - GAP));
            float scrollY = row;
            row += scrollHeight + GAP;
            actions(accept, () -> finish(yes), cancel, () -> finish(no));
            fit();
            ScrollPane pane = scroll.pane(this, 0, scrollY, scrollHeight);
            pane.scrollTo(0, 0);
        }

        private void finish(Runnable next) {
            hide();
            if (next != null) next.run();
        }

        @Override public void onBackPressed() { if (!required) finish(reject); }
    }

    static final class Progress extends Dialog {
        private final ColorBlock cursor;
        private float fraction;

        Progress(String title, String body) {
            super(title, TITLE_COLOR);
            description(body);
            background(this, Chrome.Type.TOAST_TR_HEAVY, 0, row, available, 9);
            cursor = new ColorBlock(25, 3, 0xffdcb776);
            cursor.x = 3;
            cursor.y = row + 3;
            add(cursor);
            row += 9;
            fit();
        }

        @Override public void update() {
            super.update();
            fraction = (fraction + Game.elapsed * .7f) % 2;
            cursor.x = PixelScene.align(3 + (available - 31) * (1 - Math.abs(1 - fraction)));
        }

        @Override public void onBackPressed() { /* The platform operation owns the result. */ }
    }
}
