package dev.spdmaker.bridge.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.SPDAction;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.ScrollPane;
import com.shatteredpixel.shatteredpixeldungeon.ui.StyledButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTextInput;
import com.watabou.input.KeyBindings;
import com.watabou.input.KeyEvent;
import com.watabou.input.PointerEvent;
import com.watabou.noosa.Game;
import com.watabou.noosa.TextInput;
import com.watabou.utils.DeviceCompat;
import dev.spdmaker.api.debug.RemoteDebugServer;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import static dev.spdmaker.bridge.ui.ModsPresentation.*;
import static dev.spdmaker.bridge.ui.ModsWidgets.*;
import static dev.spdmaker.bridge.ui.PlatformHostBridge.Push;

/** Local, unsaved remote-debug settings. Mask the edit field whenever supported. */
final class PushDialog extends Dialog {
    private static final String ALL_INTERFACES = "0.0.0.0";
    private static final String LOOPBACK = "127.0.0.1";

    @FunctionalInterface
    interface Save {
        void apply(PushDialog dialog, Push settings, String key, String previousPassword);
    }

    private final Consumer<Window> show;
    private final Save save;
    private final float bodyTop;
    private final int bodyHeight;
    private final boolean wasEnabled, hadReflection;
    private final String previousBind;
    private final int previousPort;
    private ScrollPane page;
    private boolean development, enabled, reflection;
    private String bind;
    private int port;
    private String savedPassword, key = "";
    private List<String> endpoints;

    PushDialog(Push config, Consumer<Window> show, Save save) {
        super(text("push_title"), TITLE_COLOR);
        this.show = show;
        this.save = save;
        development = config.development;
        wasEnabled = enabled = config.enabled;
        hadReflection = reflection = development && config.reflection;
        previousBind = bind = config.bind == null || config.bind.isEmpty() ? ALL_INTERFACES : config.bind;
        previousPort = port = config.port;
        savedPassword = config.password == null ? "" : config.password;
        endpoints = config.endpoints.isEmpty() ? previewEndpoints() : config.endpoints;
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
        form.note(text("push_lan_warning"), WARNING);
        check(form, "push_development", development, () -> {
            development = !development;
            if (!development) {
                enabled = false;
                reflection = false;
            }
        });
        check(form, "push_enabled", enabled, () -> {
            enabled = !enabled;
            if (enabled) development = true;
        });
        if (development) {
            check(form, "push_reflection", reflection, () -> reflection = !reflection);
            if (reflection) form.note(text("push_reflection_warning"), WARNING);
        }
        form.note(text("push_bind", bind), MUTED);
        pair(form, "push_bind_all", () -> changeAddress(ALL_INTERFACES, port),
                "push_bind_loopback", () -> changeAddress(LOOPBACK, port));
        pair(form, "push_bind_custom", this::editBind, null, null);
        input(form, text("push_port", port), "push_port_title", "push_port_hint", Integer.toString(port), 5, value -> {
            int proposed = port(value.trim());
            if (proposed < 0) feedback("push_port_error", ERROR);
            else changeAddress(bind, proposed);
        });
        form.note(text(!key.isEmpty() ? "push_password_new" : savedPassword.isEmpty()
                ? "push_password_missing" : "push_password_kept"), MUTED);
        pair(form, "push_password_edit", this::editPassword, "push_password_generate", () -> {
            key = RemoteDebugServer.generatePassword();
            layoutForm();
        });
        form.note(text(endpoints.isEmpty() ? "push_endpoints_none" : "push_endpoints"), MUTED);
        for (String endpoint : endpoints) {
            form.pos = label(form, endpoint, 7, Window.WHITE, 4, form.pos, form.inner - 8).bottom() + GAP;
        }
        pair(form, "refresh", () -> changeAddress(bind, port),
                endpoints.isEmpty() ? null : "push_copy_endpoints", () -> copy(false));
        if (!password().isEmpty()) {
            form.note(text("push_clipboard_warning"), WARNING);
            pair(form, "push_copy_credentials", () -> copy(true), null, null);
        }
        page = form.pane(this, 0, bodyTop, bodyHeight);
        page.scrollTo(0, previousScroll);
    }

    private void check(Body form, String name, boolean checked, Runnable change) {
        form.rowCheck(text(name), text(name), checked, () -> {
            change.run();
            layoutForm();
        }, 0, form.pos, form.inner, BUTTON);
        form.pos += BUTTON + GAP;
    }

    private void pair(Body form, String first, Runnable yes, String second, Runnable no) {
        int count = second == null ? 1 : 2;
        form.rowButton(text(first), text(first), null, yes, 0, form.pos, columnWidth(form.inner, 0, count), BUTTON);
        if (second != null) form.rowButton(text(second), text(second), null, no, columnEdge(form.inner, 1, count),
                form.pos, columnWidth(form.inner, 1, count), BUTTON);
        form.pos += BUTTON + GAP;
    }

    private void input(Body form, String label, String title, String help, String initial, int limit, Consumer<String> parsed) {
        form.rowButton(label, text(title), null, () -> textInput(title, help, initial, limit, parsed),
                0, form.pos, form.inner, BUTTON);
        form.pos += BUTTON + GAP;
    }

    private void textInput(String title, String help, String initial, int limit, Consumer<String> parsed) {
        show.accept(new WndTextInput(text(title), text(help), initial, limit, false, text("save"), text("cancel")) {
            @Override public void onSelect(boolean positive, String value) {
                if (positive) Gdx.app.postRunnable(() -> { if (PushDialog.this.parent != null) parsed.accept(value); });
            }
        });
    }

    private void editBind() {
        textInput("push_bind_title", "push_bind_hint", bind, 64, value -> {
            String proposed = value.trim();
            if (!RemoteDebugServer.validateBindAddress(proposed)) feedback("push_bind_error", ERROR);
            else changeAddress(proposed, port);
        });
    }

    private void changeAddress(String address, int listenPort) {
        bind = address;
        port = listenPort;
        endpoints = previewEndpoints();
        layoutForm();
    }

    private List<String> previewEndpoints() {
        if (port < 1 || port > 65535 || !RemoteDebugServer.validateBindAddress(bind)) return Collections.emptyList();
        return RemoteDebugServer.addresses(bind, port);
    }

    private String password() { return key.isEmpty() ? savedPassword : key; }

    private void editPassword() {
        show.accept(new PasswordDialog(password(), value -> {
            key = value.equals(savedPassword) ? "" : value;
            layoutForm();
        }));
    }

    private void copy(boolean credentials) {
        StringBuilder clipboard = new StringBuilder();
        for (String endpoint : endpoints) {
            if (clipboard.length() > 0) clipboard.append('\n');
            clipboard.append(endpoint);
        }
        if (credentials) {
            if (clipboard.length() > 0) clipboard.append("\n\n");
            clipboard.append(text("push_password_copy_value", password()));
        }
        Gdx.app.getClipboard().setContents(clipboard.toString());
        feedback(credentials ? "push_credentials_copied" : "push_endpoints_copied", OK);
    }

    private void feedback(String message, int color) {
        show.accept(new Choice(text("push_title"), text(message), Collections.emptyList(), color,
                text("close"), null, null, null, false));
    }

    private void apply() {
        if (!RemoteDebugServer.validateBindAddress(bind)) { feedback("push_bind_error", ERROR); return; }
        if (port < 1 || port > 65535) { feedback("push_port_error", ERROR); return; }
        if (enabled && !RemoteDebugServer.validatePassword(password())) { feedback("push_password_invalid", ERROR); return; }
        Push settings = new Push(development, enabled, bind, port, reflection, "", Collections.emptyList());
        Runnable persist = () -> save.apply(this, settings, key, savedPassword);
        if (enabled && (!wasEnabled || !bind.equals(previousBind) || port != previousPort || (reflection && !hadReflection))) {
            List<String> details = new ArrayList<>(3);
            details.add(text("push_bind", bind));
            details.add(text("push_port", port));
            if (reflection) details.add(text("push_reflection_warning"));
            show.accept(new Choice(text("push_confirm_title"), text("push_lan_warning"), details, WARNING,
                    text("push_confirm_enable"), persist, text("cancel"), null, false));
        } else {
            persist.run();
        }
    }

    @Override public void destroy() {
        key = savedPassword = "";
        super.destroy();
    }

    private static final class PasswordDialog extends Dialog {
        private final TextInput input;
        private final TextField field;
        private final RenderedTextBlock hint;
        private StyledButton reveal;
        private boolean closing;

        PasswordDialog(String initial, Consumer<String> done) {
            super(text("push_password_title"), TITLE_COLOR);
            input = new TextInput(Chrome.get(Chrome.Type.TOAST_WHITE), false, 9 * PixelScene.defaultZoom) {
                @Override public void enterPressed() { submit(done); }
            };
            field = textField(input);
            if (field != null) {
                field.setPasswordCharacter('*');
                field.setPasswordMode(true);
                field.setOnscreenKeyboard(new TextField.OnscreenKeyboard() {
                    @Override public void show(TextField textField) {
                        Gdx.input.setOnscreenKeyboardVisible(true, Input.OnscreenKeyboardType.Password);
                    }
                    @Override public void close() {
                        Gdx.input.setOnscreenKeyboardVisible(false, Input.OnscreenKeyboardType.Password);
                    }
                });
                field.setOnlyFontChars(false);
            } else {
                row = label(this, text("push_password_unmasked"), 7, WARNING, 2, row, available - 4).bottom() + 4;
            }
            hint = label(this, text("push_password_hint"), 7, MUTED, 2, row, available - 4);
            row = hint.bottom() + 4;
            add(input);
            input.setText(initial);
            float inputTop = row;
            row += BUTTON + GAP;
            int columns = field == null ? 1 : 2;
            if (field != null) {
                reveal = editorButton("push_password_show", 0, columnWidth(available, 0, columns),
                        () -> setRevealed(field.isPasswordMode()));
            }
            int column = columns - 1;
            editorButton("push_password_paste", columnEdge(available, column, columns), columnWidth(available, column, columns), () -> {
                String clipboard = Gdx.app.getClipboard().getContents();
                if (clipboard != null && pasteablePassword(clipboard)) input.setText(clipboard);
                else if (clipboard != null) passwordError("push_password_paste_error");
            });
            row += BUTTON + GAP;
            actions(text("save"), () -> submit(done), text("cancel"), this::hide);
            fit();
            if (!DeviceCompat.hasHardKeyboard()) {
                offset(0, -(int)(Game.height / (4 * camera.zoom)));
                boundOffsetWithMargin(0);
                if (field != null) Gdx.input.setOnscreenKeyboardVisible(true, Input.OnscreenKeyboardType.Password);
            }
            input.setRect(0, inputTop, available, BUTTON);
            PointerEvent.clearKeyboardThisPress = false;
        }

        private static TextField textField(TextInput input) {
            try {
                // Use the field owned by this input, independent of global processors and focus.
                Field field = TextInput.class.getDeclaredField("textField");
                field.setAccessible(true);
                return (TextField) field.get(input);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                return null; // Vanilla editing/paste still work without masking.
            }
        }

        private static boolean pasteablePassword(String value) {
            for (int i = 0; i < value.length(); i++) {
                if (value.charAt(i) < 0x20 || value.charAt(i) > 0x7e) return false;
            }
            return true;
        }

        private StyledButton editorButton(String title, int x, int width, Runnable action) {
            StyledButton button = new StyledButton(Chrome.Type.GREY_BUTTON_TR, text(title), 7) {
                @Override protected void onPointerDown() {
                    super.onPointerDown();
                    PointerEvent.clearKeyboardThisPress = false;
                }
                @Override protected void onPointerUp() {
                    super.onPointerUp();
                    PointerEvent.clearKeyboardThisPress = false;
                }
                @Override protected void onClick() { action.run(); }
            };
            button.multiline = true;
            add(button);
            button.setRect(x, row, width, BUTTON);
            return button;
        }

        private void setRevealed(boolean visible) {
            if (field == null) return;
            field.setPasswordMode(!visible);
            reveal.text(text(visible ? "push_password_hide" : "push_password_show"));
        }

        private void passwordError(String error) {
            setRevealed(false);
            hint.text(text(error));
            hint.hardlight(ERROR);
        }

        private void submit(Consumer<String> done) {
            String value = input.getText();
            if (closing) return;
            closing = true;
            Gdx.app.postRunnable(() -> {
                if (parent == null) return;
                if (!value.isEmpty() && !RemoteDebugServer.validatePassword(value)) {
                    // Keep the uncommitted text available for correction, without echoing it.
                    closing = false;
                    passwordError("push_password_invalid");
                    return;
                }
                hide();
                done.accept(value);
            });
        }

        @Override public boolean onSignal(KeyEvent event) {
            if (event.pressed && (event.code == Input.Keys.ESCAPE
                    || (event.code != Input.Keys.BACKSPACE && KeyBindings.getActionForKey(event) == SPDAction.BACK))) {
                hide();
            }
            return true;
        }

        @Override public void offset(int x, int y) {
            super.offset(x, y);
            if (input != null && input.width() > 0) input.setPos(input.left(), input.top());
        }

        @Override public void destroy() {
            input.setText("");
            super.destroy();
        }
    }
}
