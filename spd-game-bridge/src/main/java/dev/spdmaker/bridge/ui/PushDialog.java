package dev.spdmaker.bridge.ui;

import com.badlogic.gdx.Gdx;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.ScrollPane;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTextInput;
import java.util.Arrays;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static dev.spdmaker.bridge.ui.ModsPresentation.*;
import static dev.spdmaker.bridge.ui.ModsWidgets.*;
import static dev.spdmaker.bridge.ui.PlatformHostBridge.Push;

/** An unsaved settings draft. The configured key is neither fetched nor displayed. */
final class PushDialog extends Dialog {
    private final Consumer<Window> show;
    private final BiConsumer<Push, String> save;
    private final float bodyTop;
    private final int bodyHeight;
    private ScrollPane page;
    private boolean development, enabled;
    private String bind;
    private int port;
    private String key = "";
    private String problem;

    PushDialog(Push config, Consumer<Window> show, BiConsumer<Push, String> save) {
        super(text("push_title"), TITLE_COLOR);
        this.show = show;
        this.save = save;
        development = config.development;
        enabled = config.enabled;
        bind = config.bind;
        port = config.port;
        bodyTop = row;
        bodyHeight = Math.min(152, dialogHeight() - (int)Math.ceil(bodyTop) - BUTTON - GAP);
        row += bodyHeight + GAP;
        actions(text("save"), this::apply, text("cancel"), this::hide);
        fit();
        layoutForm();
    }

    private void layoutForm() {
        float previousScroll = 0;
        if (page != null) {
            previousScroll = page.content().camera.scroll.y;
            erase(page);
            page.destroy();
        }
        Body form = new Body(available);
        String dev = text("push_development"), push = text("push_enabled");
        form.rowCheck(dev, dev, development, () -> {
            development = !development;
            if (!development) enabled = false;
            changed();
        }, 0, form.pos, form.inner, BUTTON);
        form.pos += BUTTON + GAP;
        form.rowCheck(push, push, enabled, () -> {
            enabled = !enabled;
            if (enabled) development = true;
            changed();
        }, 0, form.pos, form.inner, BUTTON);
        form.pos += BUTTON + GAP;
        field(form, text("push_bind", bind.isEmpty() ? text("not_set") : bind), "push_bind_title",
                "push_bind_hint", bind, 45, value -> { bind = value.trim(); changed(); });
        field(form, text("push_port", port), "push_port_title", "push_port_hint", Integer.toString(port), 5,
                value -> {
                    int proposed = port(value.trim());
                    if (proposed < 0) invalid("push_port_error");
                    else { port = proposed; changed(); }
                });
        String keyLabel = text(key.isEmpty() ? "push_key_kept" : "push_key_new");
        form.rowButton(keyLabel, text("push_key_edit"), Icons.SEED, () -> show.accept(new KeyDialog(key, value -> {
            key = value;
            changed();
        })), 0, form.pos, form.inner, BUTTON);
        form.pos += BUTTON + GAP;
        form.note(text("push_note"), MUTED);
        if (problem != null) form.note(text(problem), ERROR);
        page = form.pane(this, 0, bodyTop, bodyHeight);
        page.scrollTo(0, problem == null ? previousScroll : form.pos);
    }

    private void field(Body form, String label, String title, String help, String initial, int limit, Consumer<String> parsed) {
        form.rowButton(breakWords(label, form.inner / 5), text(title), null, () -> show.accept(new WndTextInput(text(title), text(help), initial,
                limit, false, text("save"), text("cancel")) {
            @Override public void onSelect(boolean positive, String value) {
                if (positive) Gdx.app.postRunnable(() -> { if (PushDialog.this.parent != null) parsed.accept(value); });
            }
            @Override public void onBackPressed() { hide(); }
        }), 0, form.pos, form.inner, BUTTON);
        form.pos += BUTTON + GAP;
    }

    private void changed() {
        problem = null;
        layoutForm();
    }

    private void invalid(String message) {
        problem = message;
        layoutForm();
    }

    private void apply() {
        if (enabled && bind.isEmpty()) { invalid("push_bind_error"); return; }
        String candidate = key;
        Push settings = new Push(development, enabled, bind, port);
        hide();
        save.accept(settings, candidate); // The empty string means to keep the existing key.
    }

    @Override public void destroy() {
        key = "";
        super.destroy();
    }

    /** Native masked hex keypad. No copy button, text widget, or secret on-screen. */
    private static final class KeyDialog extends Dialog {
        private final char[] digits = new char[64];
        private final Consumer<String> done;
        private final RenderedTextBlock status;
        private int length;

        KeyDialog(String draft, Consumer<String> done) {
            super(text("push_key_title"), TITLE_COLOR);
            this.done = done;
            draft.getChars(0, draft.length(), digits, 0);
            length = draft.length();
            description(text("push_key_hint"));
            // A separate fixed-height status slot keeps the keypad stationary while entering a key.
            status = label(this, text("push_key_count", length), 7, OK, 2, row, available - 4);
            row += 12;
            int columns = available >= 158 ? 8 : 4;
            int cellHeight = 16;
            for (int i = 0; i < 16; i++) {
                char digit = "0123456789ABCDEF".charAt(i);
                int col = i % columns;
                button(this, Character.toString(digit), null, null, () -> enter(Character.toLowerCase(digit)),
                        columnEdge(available, col, columns), row + i / columns * (cellHeight + GAP),
                        columnWidth(available, col, columns), cellHeight);
            }
            row += (16 / columns) * (cellHeight + GAP);
            utility("push_key_paste", this::paste, 0);
            utility("push_key_erase", this::eraseLast, 1);
            utility("push_key_clear", this::clearDigits, 2);
            row += BUTTON + GAP;
            actions(text("save"), this::apply, text("cancel"), this::hide);
            fit();
        }

        private void utility(String name, Runnable action, int column) {
            button(this, text(name), text(name), null, action, columnEdge(available, column, 3), row,
                    columnWidth(available, column, 3), BUTTON);
        }

        private void status(boolean error) {
            status.text(text(error ? "push_key_invalid" : "push_key_count", length));
            status.hardlight(error ? ERROR : OK);
        }

        private void enter(char digit) {
            if (length < digits.length) digits[length++] = digit;
            status(false);
        }

        private void eraseLast() {
            if (length > 0) digits[--length] = '\0';
            status(false);
        }

        private void clearDigits() {
            Arrays.fill(digits, '\0');
            length = 0;
            status(false);
        }

        private void paste() {
            String data = Gdx.app.getClipboard().getContents();
            if (data == null) { status(true); return; }
            data = data.trim();
            if (data.isEmpty() || !validKey(data)) { status(true); return; }
            data.getChars(0, data.length(), digits, 0);
            length = data.length();
            status(false);
        }

        private void apply() {
            if (length != 0 && length != digits.length) { status(true); return; }
            String draft = new String(digits, 0, length);
            hide();
            done.accept(draft);
        }

        @Override public void destroy() {
            Arrays.fill(digits, '\0');
            super.destroy();
        }
    }
}
