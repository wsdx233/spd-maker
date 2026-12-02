package dev.spdmaker.mp.client;

import com.badlogic.gdx.Gdx;
import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.SPDAction;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.ScrollPane;
import com.shatteredpixel.shatteredpixeldungeon.ui.StyledButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.watabou.input.KeyEvent;
import com.watabou.input.KeyBindings;
import com.watabou.input.PointerEvent;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Group;
import com.watabou.noosa.NinePatch;
import com.watabou.noosa.TextInput;
import com.watabou.noosa.audio.Sample;
import com.watabou.noosa.ui.Component;
import com.watabou.utils.DeviceCompat;
import com.watabou.utils.RectF;
import dev.spdmaker.mp.Multiplayer;

import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Shared styling for the setup and lobby screens and their dialogs. */
final class RoomUi {
    static final String BUNDLE = "dev/spdmaker/mp/messages/room";
    static final int GOLD = 0xffdc90, INK = 0xece7da, MUTED = 0xb3bec0, WARM = 0xffc07c, COOL = 0xc0e3d0;
    static final int BUTTON = 17;

    private RoomUi() { }

    static String t(String key, Object... args) {
        return Messages.get(Multiplayer.ID + ":" + key, args);
    }

    static NinePatch card(Group group, Chrome.Type type, float x, float y, float width, float height) {
        NinePatch box = Chrome.get(type);
        box.x = x;
        box.y = y;
        box.size(width, height);
        group.add(box);
        return box;
    }

    static RenderedTextBlock label(Group group, int size, int color, float x, float y) {
        RenderedTextBlock block = PixelScene.renderTextBlock(size);
        block.setHightlighting(false);
        block.hardlight(color);
        block.setPos(x, y);
        group.add(block);
        return block;
    }

    static RenderedTextBlock line(Group group, String text, int size, int color, float x, float y, float width) {
        RenderedTextBlock label = label(group, size, color, x, y);
        fit(label, text, width);
        return label;
    }

    static void fit(RenderedTextBlock block, String source, float width) {
        String value = RoomScene.display(source, 196);
        block.visible = !value.isEmpty();
        block.text(value);
        if (!block.visible) return;
        int count = value.codePointCount(0, value.length());
        if (block.width() <= width) return;
        int lo = 0, hi = count - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            block.text(value.substring(0, value.offsetByCodePoints(0, mid)) + "…");
            if (block.width() <= width) lo = mid;
            else hi = mid - 1;
        }
        block.text(lo == 0 ? "…" : value.substring(0, value.offsetByCodePoints(0, lo)) + "…");
    }

    /** The vanilla renderer cannot wrap a single wide token, such as an IPv6 URL or chat paste. */
    static void wrapped(RenderedTextBlock text, String value, int width) {
        int maxRun = Math.max(1, width / 7);
        StringBuilder wrapped = new StringBuilder(value.length());
        int run = 0;
        for (int i = 0; i < value.length();) {
            int cp = value.codePointAt(i);
            if (Character.isWhitespace(cp)) run = 0;
            else if (++run > maxRun) {
                wrapped.append('\n');
                run = 1;
            }
            wrapped.appendCodePoint(cp);
            i += Character.charCount(cp);
        }
        text.text(wrapped.toString(), width);
    }

    static Action button(Group group, String title, Icons icon, String tip, Runnable click,
                         float x, float y, float width, float height) {
        Action button = new Action(title, icon, tip, click);
        button.setRect(x, y, width, height);
        group.add(button);
        return button;
    }

    static final class Action extends StyledButton {
        private final String tip;
        private final Runnable click;
        private String fullText;
        private boolean accented;

        Action(String title, Icons icon, String tip, Runnable click) {
            super(Chrome.Type.GREY_BUTTON_TR, "", 7);
            this.tip = tip;
            this.click = click;
            fullText = title;
            text.setHightlighting(false);
            if (icon != null) icon(icon.get());
        }

        @Override protected void layout() {
            if (text != null && fullText != null && width > 0) {
                fit(text, fullText, Math.max(4, width - 6 - (icon == null ? 0 : icon.width() + 2)));
            }
            super.layout();
            if (!active) text.alpha(0.3f);
        }

        @Override public void text(String value) {
            if (value.equals(fullText)) return;
            fullText = value;
            layout();
        }

        void enabled(boolean enabled) {
            if (active == enabled) return;
            enable(enabled);
            if (!enabled) killTooltip();
        }

        void accent(boolean selected) {
            accented = selected;
            textColor(selected ? GOLD : INK);
            bg.hardlight(selected ? 0xead4a4 : 0xffffff);
        }

        @Override protected void onPointerDown() {
            super.onPointerDown();
            PointerEvent.clearKeyboardThisPress = false;
        }

        @Override protected void onPointerUp() {
            super.onPointerUp();
            if (accented) bg.hardlight(0xead4a4);
            PointerEvent.clearKeyboardThisPress = false;
        }

        void insideScroll() {
            if (hotArea != null) hotArea.active = false;
        }

        boolean handleScrollClick(float x, float y) {
            if (!active || !visible || x < left() || x > right() || y < top() || y > bottom()) return false;
            Sample.INSTANCE.play(Assets.Sounds.CLICK);
            onClick();
            return true;
        }

        @Override protected void onClick() { click.run(); }
        @Override protected String hoverText() { return tip == null ? fullText : tip; }
    }

    static class ScrollContent extends Component {
        void clearItems() {
            for (Gizmo item : members) if (item != null) item.destroy();
            clear();
        }

        void deactivateHotAreas() {
            for (Gizmo member : members) {
                if (member instanceof Action) ((Action) member).insideScroll();
                else if (member instanceof ScrollContent) ((ScrollContent) member).deactivateHotAreas();
            }
        }

        boolean dispatchClick(float x, float y) {
            for (int i = members.size() - 1; i >= 0; i--) {
                Gizmo member = members.get(i);
                if (member instanceof Action) {
                    if (((Action) member).handleScrollClick(x, y)) return true;
                } else if (member instanceof ScrollContent && member.visible) {
                    if (((ScrollContent) member).dispatchClick(x, y)) return true;
                }
            }
            return false;
        }
    }

    static ScrollPane scrollPane(ScrollContent body) {
        body.deactivateHotAreas();
        return new ScrollPane(body) {
            @Override public void onClick(float x, float y) {
                body.dispatchClick(x, y);
            }
        };
    }

    static int modalWidth() {
        RectF insets = ((PixelScene) Game.scene()).getCommonInsets();
        return Math.max(80, Math.min(PixelScene.landscape() ? 168 : 145,
                (int) (Camera.main.width - insets.left - insets.right) - 16));
    }

    static int modalHeight() {
        RectF insets = ((PixelScene) Game.scene()).getCommonInsets();
        return (int) (Camera.main.height - insets.top - insets.bottom) - 16;
    }

    static class Modal extends Window {
        @Override public boolean onSignal(KeyEvent key) {
            if (key.pressed && key.code == com.badlogic.gdx.Input.Keys.ESCAPE) {
                onBackPressed();
                return true;
            }
            return super.onSignal(key);
        }
    }

    static final class Settings extends Modal {
        Settings(String title, String[] labels, Runnable[] actions) {
            int w = modalWidth(), row = BUTTON + 2;
            int h = Math.max(row, Math.min(labels.length * row, modalHeight() - 35));
            line(this, title, 9, GOLD, 0, 1, w);
            ScrollContent content = new ScrollContent();
            content.setSize(w, labels.length * row);
            for (int i = 0; i < labels.length; i++) {
                Runnable action = actions[i];
                button(content, labels[i], null, null, () -> { hide(); action.run(); }, 0, i * row, w - 4, BUTTON);
            }
            ScrollPane pane = scrollPane(content);
            add(pane);
            button(this, t("close"), null, null, this::hide, 0, 17 + h, w, BUTTON);
            resize(w, 17 + h + BUTTON);
            pane.setRect(0, 15, w, h);
        }
    }

    static final class Options extends Modal {
        Options(String title, String message, IntConsumer select, String... options) {
            int width = modalWidth();
            RenderedTextBlock heading = line(this, title, 9, GOLD, 0, 1, width);
            float y = heading.bottom() + 4;
            Component content = new Component();
            RenderedTextBlock body = label(content, 6, INK, 0, 0);
            wrapped(body, message, width - 3);
            int bodyHeight = Math.min((int) Math.ceil(body.height()),
                    Math.max(18, modalHeight() - (int) y - options.length * (BUTTON + 2)));
            ScrollPane scroll = null;
            if (bodyHeight < body.height()) {
                content.setSize(width, (float) Math.ceil(body.height()));
                scroll = new ScrollPane(content);
                add(scroll);
            } else {
                body.setPos(0, y);
                add(content);
            }
            float bodyTop = y;
            y += bodyHeight + 2;
            for (int i = 0; i < options.length; i++, y += BUTTON + 2) {
                final int index = i;
                button(this, options[i], null, null, () -> { hide(); select.accept(index); }, 0, y, width, BUTTON);
            }
            resize(width, (int) Math.ceil(y - 2));
            if (scroll != null) scroll.setRect(0, bodyTop, width, bodyHeight);
        }
    }

    static final class Input extends Modal {
        private final TextInput input;
        private final Consumer<String> accept;

        Input(String title, String body, String initial, int maxLength, String submit, Consumer<String> accept) {
            this.accept = accept;
            int width = modalWidth();
            RenderedTextBlock header = line(this, title, 9, GOLD, 0, 1, width);
            float y = header.bottom() + 4;
            if (body != null) {
                RenderedTextBlock hint = label(this, 6, MUTED, 0, y);
                hint.text(body, width);
                y = hint.bottom() + 3;
            }
            input = new TextInput(Chrome.get(Chrome.Type.TOAST_WHITE), false, 9 * PixelScene.defaultZoom) {
                @Override public void enterPressed() { save(); }
            };
            input.setMaxLength(maxLength);
            input.setText(initial);
            add(input);
            float textTop = y;
            button(this, "", Icons.PASTE, t("paste"), () -> {
                String clipboard = Gdx.app.getClipboard().getContents();
                if (clipboard != null && clipboard.length() <= maxLength) input.setText(clipboard.trim());
            }, width - BUTTON, y, BUTTON, BUTTON);
            y += BUTTON + 2;
            int half = (width - 2) / 2;
            button(this, submit, null, null, this::save, 0, y, half, BUTTON).accent(true);
            button(this, t("cancel"), null, null, this::hide, half + 2, y, width - half - 2, BUTTON);
            resize(width, (int) Math.ceil(y + BUTTON));
            if (!DeviceCompat.hasHardKeyboard()) {
                offset(0, -(int) (Game.height / (4 * camera.zoom)));
                boundOffsetWithMargin(0);
            }
            input.setRect(0, textTop, width - BUTTON - 2, BUTTON);
            PointerEvent.clearKeyboardThisPress = false;
        }

        @Override public boolean onSignal(KeyEvent key) {
            // Backspace is bound to BACK by default but belongs to the text editor here.
            if (key.pressed && (key.code == com.badlogic.gdx.Input.Keys.ESCAPE
                    || (key.code != com.badlogic.gdx.Input.Keys.BACKSPACE
                    && KeyBindings.getActionForKey(key) == SPDAction.BACK))) {
                hide();
            }
            return true;
        }

        private void save() {
            String value = input.getText().trim();
            hide();
            accept.accept(value);
        }

        @Override public void offset(int xOffset, int yOffset) {
            super.offset(xOffset, yOffset);
            if (input != null && input.width() > 0) input.setPos(input.left(), input.top());
        }
    }
}
