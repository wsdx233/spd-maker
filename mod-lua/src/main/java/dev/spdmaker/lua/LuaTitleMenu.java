package dev.spdmaker.lua;

import dev.spdmaker.api.Names;
import dev.spdmaker.api.TitleMenu;
import dev.spdmaker.api.TitleMenuEdit;
import dev.spdmaker.api.TitleMenuItemSpec;
import dev.spdmaker.api.TitleMenuItemSpec.Badge;
import dev.spdmaker.api.TitleMenuItemSpec.Builder;
import dev.spdmaker.api.TitleMenuItemSpec.Icon;
import dev.spdmaker.api.TitleMenuItemSpec.Section;
import org.squiddev.cobalt.LuaBoolean;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaString;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.Varargs;
import org.squiddev.cobalt.function.LuaFunction;
import org.squiddev.cobalt.function.RegisteredFunction;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

import static org.squiddev.cobalt.Constants.NIL;
import static org.squiddev.cobalt.Constants.NONE;
import static org.squiddev.cobalt.ValueFactory.valueOf;

/** Entry-script declarations and restricted UI callbacks for one Lua revision. */
final class LuaTitleMenu {
    private static final int MAX_EDITS = 1024;
    private static final int MAX_OPTIONS = 128;
    private static final int SHORT_TEXT_BYTES = 1024;
    private static final int DIALOG_BODY_BYTES = 16 * 1024;
    private static final int BADGE_BYTES = 128;
    private static final Set<String> FIELDS = Set.of("label", "icon", "section", "priority", "before", "after",
            "badge", "visible_when", "enabled_when", "on_click", "on_long_click");
    private static final Set<String> MOVE_FIELDS = Set.of("section", "priority", "before", "after");
    private static final Set<String> ICON_FIELDS = Set.of("vanilla", "item", "png");
    private static final Set<String> TEXT_FIELDS = Set.of("key", "fallback");
    private static final Set<String> BADGE_FIELDS = Set.of("text", "color");

    private final String modId;
    private final LuaSandbox sandbox;
    private final List<Consumer<TitleMenuEdit>> edits = new ArrayList<>();
    private volatile boolean retired;
    // Only read/written while running Lua on the sandbox monitor.
    private Action activeAction;

    LuaTitleMenu(String modId, LuaSandbox sandbox) {
        this.modId = modId;
        this.sandbox = sandbox;
    }

    void apply(TitleMenuEdit editor) {
        for (Consumer<TitleMenuEdit> edit : edits) edit.accept(editor);
    }

    void retire() {
        retired = true;
    }

    LuaTable library(EntryCheck entryCheck, Set<String> resources) {
        LuaTable api = new LuaTable();
        for (Edit edit : Edit.values()) {
            String key = edit.name().toLowerCase(Locale.ROOT);
            String name = "title_menu." + key;
            api.rawset(key, RegisteredFunction.ofV(name, (state, args) -> {
                entryCheck.check(name, args, edit.arity);
                if (edits.size() == MAX_EDITS) throw new LuaError("too many title menu edits");
                declare(edit, args, resources);
                return NONE;
            }).create());
        }
        api.rawset("message", RegisteredFunction.ofV("title_menu.message", (state, args) -> {
            checkDialogCall("message", args, 2);
            Supplier<String> title = text(args.first(), SHORT_TEXT_BYTES, false, "message title");
            Supplier<String> body = text(args.arg(2), DIALOG_BODY_BYTES, true, "message body");
            activeAction.dialog = () -> TitleMenu.message(title.get(), body.get());
            return NONE;
        }).create());
        api.rawset("options", RegisteredFunction.ofV("title_menu.options", (state, args) -> {
            checkDialogCall("options", args, 4);
            Supplier<String> title = text(args.first(), SHORT_TEXT_BYTES, false, "options title");
            Supplier<String> body = text(args.arg(2), DIALOG_BODY_BYTES, true, "options body");
            LuaTable choices = table(args.arg(3), "options choices");
            LuaFunction select = function(args.arg(4), "options callback");
            int count = 0, last = 0;
            LuaValue key = NIL;
            for (;;) {
                key = choices.next(key).first();
                if (key.isNil()) break;
                last = Math.max(last, ScriptRuntime.integer(key, 1, MAX_OPTIONS, "option index"));
                count++;
            }
            if (count == 0 || count != last) throw new LuaError("options choices must be a nonempty dense array");
            List<Supplier<String>> labels = new ArrayList<>(count);
            for (int i = 1; i <= count; i++) {
                labels.add(text(choices.rawget(i), SHORT_TEXT_BYTES, false, "option label"));
            }
            String id = activeAction.id;
            activeAction.dialog = () -> {
                List<String> options = new ArrayList<>(labels.size());
                for (Supplier<String> label : labels) options.add(label.get());
                TitleMenu.options(title.get(), body.get(), options, new IntConsumer() {
                    private boolean selected;

                    @Override public synchronized void accept(int index) {
                        if (selected || index < 0 || index >= options.size()) return;
                        selected = true;
                        runAction(id, "option selected", select, valueOf(index + 1));
                    }
                });
            };
            return NONE;
        }).create());
        return api;
    }

    private void declare(Edit edit, Varargs args, Set<String> resources) throws LuaError {
        String id = id(args.first());
        switch (edit) {
            case HIDE:
                edits.add(editor -> editor.hide(id));
                break;
            case MOVE:
                LuaTable position = fields(args.arg(2), MOVE_FIELDS, "move position");
                Section section = section(position.rawget("section"));
                Integer priority = priority(position.rawget("priority"));
                String before = optionalId(position.rawget("before"));
                String after = optionalId(position.rawget("after"));
                edits.add(editor -> editor.move(id, section, priority == null ? 0 : priority, before, after));
                break;
            case ADD:
            case MODIFY:
            case REPLACE:
                if (edit == Edit.ADD && !id.startsWith(modId + ':')) throw new LuaError("added title items must belong to " + modId);
                Patch patch = patch(id, args.arg(2), resources);
                if (edit != Edit.MODIFY && (patch.label == null || patch.onClick == null)) {
                    throw new LuaError("title item requires label and on_click");
                }
                if (edit == Edit.ADD) edits.add(editor -> editor.add(patch.item(id)));
                else if (edit == Edit.REPLACE) edits.add(editor -> editor.replace(id, patch.item(id)));
                else edits.add(editor -> editor.modify(id, patch::apply));
                break;
        }
    }

    private Patch patch(String id, LuaValue value, Set<String> resources) throws LuaError {
        LuaTable spec = fields(value, FIELDS, "title item");
        Patch patch = new Patch();
        LuaValue label = spec.rawget("label");
        if (sandbox.isCallable(label)) {
            patch.label = reader(id, "label", function(label, "label"), out -> checkedText(out, SHORT_TEXT_BYTES, false, "label"), id);
        } else if (!label.isNil()) {
            patch.label = text(label, SHORT_TEXT_BYTES, false, "label");
        }
        LuaValue icon = spec.rawget("icon");
        patch.setIcon = !icon.isNil();
        if (patch.setIcon && !isFalse(icon)) patch.icon = icon(icon, resources);
        LuaValue section = spec.rawget("section");
        if (!section.isNil()) patch.section = section(section);
        patch.priority = priority(spec.rawget("priority"));
        LuaValue before = spec.rawget("before"), after = spec.rawget("after");
        patch.setBefore = !before.isNil();
        patch.before = optionalId(before);
        patch.setAfter = !after.isNil();
        patch.after = optionalId(after);
        LuaValue badge = spec.rawget("badge");
        patch.setBadge = !badge.isNil();
        if (sandbox.isCallable(badge)) {
            patch.badge = reader(id, "badge", function(badge, "badge"), out -> out.isNil() ? null : badge(out), null);
        } else if (patch.setBadge && !isFalse(badge)) {
            Badge fixed = badge(badge);
            patch.badge = () -> fixed;
        }
        patch.visible = condition(id, "visible_when", spec.rawget("visible_when"));
        patch.enabled = condition(id, "enabled_when", spec.rawget("enabled_when"));
        LuaValue click = spec.rawget("on_click"), longClick = spec.rawget("on_long_click");
        if (!click.isNil()) patch.onClick = action(id, "on_click", click);
        patch.setLongClick = !longClick.isNil();
        if (patch.setLongClick && !isFalse(longClick)) patch.onLongClick = action(id, "on_long_click", longClick);
        return patch;
    }

    private Supplier<Boolean> condition(String id, String name, LuaValue value) throws LuaError {
        if (value.isNil()) return null;
        if (value instanceof LuaBoolean) {
            boolean fixed = value.toBoolean();
            return () -> fixed;
        }
        return reader(id, name, function(value, name), out -> {
            if (!(out instanceof LuaBoolean)) throw new LuaError(name + " must return a boolean");
            return out.toBoolean();
        }, false);
    }

    private Icon icon(LuaValue value, Set<String> resources) throws LuaError {
        if (value instanceof LuaString) return vanillaIcon(value);
        LuaTable spec = fields(value, ICON_FIELDS, "icon");
        LuaValue vanilla = spec.rawget("vanilla"), item = spec.rawget("item"), png = spec.rawget("png");
        if ((vanilla.isNil() ? 0 : 1) + (item.isNil() ? 0 : 1) + (png.isNil() ? 0 : 1) != 1) {
            throw new LuaError("icon requires exactly one of vanilla, item or png");
        }
        if (!vanilla.isNil()) return vanillaIcon(vanilla);
        if (!item.isNil()) return Icon.item(ScriptRuntime.integer(item, 0, Integer.MAX_VALUE, "item icon"));
        String path = ScriptRuntime.path(png);
        if (!path.endsWith(".png")) throw new LuaError("title icon must end in .png");
        resources.add(path);
        return Icon.png(path);
    }

    private static Icon vanillaIcon(LuaValue value) throws LuaError {
        String name = checkedText(value, SHORT_TEXT_BYTES, false, "vanilla icon").toUpperCase(Locale.ROOT);
        if (!name.matches("[A-Z][A-Z0-9_]*")) throw new LuaError("invalid vanilla icon name");
        return Icon.vanilla(name);
    }

    private Badge badge(LuaValue value) throws LuaError {
        LuaTable spec = fields(value, BADGE_FIELDS, "badge");
        String text = checkedText(spec.rawget("text"), BADGE_BYTES, false, "badge text");
        return new Badge(text, ScriptRuntime.integer(spec.rawget("color"), 0, 0xffffff, "badge color"));
    }

    private String id(LuaValue value) throws LuaError {
        String text = LuaSandbox.utf8(value, 256, "title item id");
        if (text.indexOf(':') < 0) return modId + ':' + ScriptRuntime.localId(value);
        if (!Names.isQualifiedId(text)) throw new LuaError("invalid title item id: " + text);
        return text;
    }

    private String optionalId(LuaValue value) throws LuaError {
        return value.isNil() || isFalse(value) ? null : id(value);
    }

    private static Section section(LuaValue value) throws LuaError {
        String name = checkedText(value, 12, false, "section").toUpperCase(Locale.ROOT);
        try {
            return Section.valueOf(name);
        } catch (IllegalArgumentException e) {
            throw new LuaError("section must be primary, grid or corner");
        }
    }

    private static Integer priority(LuaValue value) throws LuaError {
        return value.isNil() ? null : ScriptRuntime.integer(value, Integer.MIN_VALUE, Integer.MAX_VALUE, "priority");
    }

    private Supplier<String> text(LuaValue value, int limit, boolean multiline, String label) throws LuaError {
        if (value instanceof LuaTable) {
            LuaTable spec = fields(value, TEXT_FIELDS, label + " translation");
            String key = modId + ':' + ScriptRuntime.localId(spec.rawget("key"));
            String fallback = checkedText(spec.rawget("fallback"), limit, multiline, label + " fallback");
            return () -> {
                String translated = TitleMenu.text(key, fallback);
                return validText(translated, limit, multiline) ? translated : fallback;
            };
        }
        String literal = checkedText(value, limit, multiline, label);
        return () -> literal;
    }

    private static String checkedText(LuaValue value, int limit, boolean multiline, String label) throws LuaError {
        String text = LuaSandbox.utf8(value, limit, label);
        if (!validText(text, limit, multiline)) throw new LuaError(label + " contains control characters or is blank");
        return text;
    }

    private static boolean validText(String value, int limit, boolean multiline) {
        if (value == null) return false;
        boolean content = multiline;
        for (int i = 0; i < value.length();) {
            int cp = value.codePointAt(i);
            i += Character.charCount(cp);
            if ((Character.isISOControl(cp) && !(multiline && cp == '\n'))
                    || cp == 0x2028 || cp == 0x2029 || (cp >= 0xd800 && cp <= 0xdfff)) return false;
            limit -= cp <= 0x7f ? 1 : cp <= 0x7ff ? 2 : cp <= 0xffff ? 3 : 4;
            if (limit < 0) return false;
            if (!content) content = !Character.isWhitespace(cp);
        }
        return content;
    }

    private static LuaTable table(LuaValue value, String label) throws LuaError {
        if (!(value instanceof LuaTable)) throw new LuaError(label + " must be a table");
        return (LuaTable) value;
    }

    private LuaTable fields(LuaValue value, Set<String> allowed, String label) throws LuaError {
        LuaTable table = table(value, label);
        LuaValue key = NIL;
        for (;;) {
            key = table.next(key).first();
            if (key.isNil()) return table;
            String field = key instanceof LuaString && ((LuaString) key).length() <= 128 ? key.toString() : null;
            if (field == null || !allowed.contains(field)) {
                LuaMods.warn(modId + " title menu", "unknown " + label + " field: "
                        + (field == null ? "<" + key.typeName() + " key>" : field));
            }
        }
    }

    private static boolean isFalse(LuaValue value) {
        return value instanceof LuaBoolean && !value.toBoolean();
    }

    private LuaFunction function(LuaValue value, String label) throws LuaError {
        return sandbox.callable(value, label + " must be a Lua function or callable value");
    }

    private void checkDialogCall(String name, Varargs args, int arity) throws LuaError {
        String api = "spd.title_menu." + name;
        if (activeAction == null || activeAction.depth != sandbox.depth()) {
            throw new LuaError(api + " is only allowed in menu action callbacks");
        }
        if (args.count() != arity) throw new LuaError(api + " expects " + arity + " arguments");
        if (activeAction.dialog != null) throw new LuaError("only one dialog is allowed per menu action");
    }

    private Runnable action(String id, String name, LuaValue value) throws LuaError {
        LuaFunction callback = function(value, name);
        return () -> runAction(id, name, callback, NONE);
    }

    private void runAction(String id, String name, LuaFunction callback, Varargs args) {
        try {
            Runnable dialog;
            synchronized (sandbox) {
                if (retired || !sandbox.callbacksAllowed()) return;
                Action previous = activeAction;
                Action action = new Action(id, sandbox.depth() + 1);
                activeAction = action;
                try {
                    sandbox.run(callback, args, LuaSandbox.CALLBACK_TIMEOUT_MS);
                    dialog = action.dialog;
                } finally {
                    activeAction = previous;
                }
            }
            // Only open a window after Lua returns successfully, and never call the host from inside the VM.
            if (dialog != null && !retired && sandbox.callbacksAllowed()) dialog.run();
        } catch (LuaError | RuntimeException e) {
            report(id, name, e);
        }
    }

    private <T> Supplier<T> reader(String id, String name, LuaFunction callback, Result<T> reader, T fallback) {
        return new Supplier<T>() {
            private boolean failed;

            @Override public T get() {
                try {
                    synchronized (sandbox) {
                        if (retired || failed || !sandbox.callbacksAllowed()) return fallback;
                        try {
                            Varargs result = sandbox.run(callback, NONE, LuaSandbox.CALLBACK_TIMEOUT_MS);
                            if (result.count() > 1) throw new LuaError(name + " must return at most one value");
                            return reader.read(result.first());
                        } catch (LuaError | RuntimeException e) {
                            failed = true; // Avoid repeatedly running a broken UI query every frame.
                            throw e;
                        }
                    }
                } catch (LuaError | RuntimeException e) {
                    report(id, name, e);
                    return fallback;
                }
            }
        };
    }

    private void report(String id, String name, Exception error) {
        LuaMods.report(modId + " title menu " + id + ' ' + name, error);
    }

    private static final class Action {
        final String id;
        final int depth;
        Runnable dialog;

        Action(String id, int depth) { this.id = id; this.depth = depth; }
    }

    @FunctionalInterface
    interface EntryCheck {
        void check(String name, Varargs args, int arity) throws LuaError;
    }

    @FunctionalInterface
    private interface Result<T> {
        T read(LuaValue result) throws LuaError;
    }

    private enum Edit {
        ADD(2), MODIFY(2), REPLACE(2), HIDE(1), MOVE(2);
        final int arity;
        Edit(int arity) { this.arity = arity; }
    }

    private static final class Patch {
        Supplier<String> label;
        Icon icon;
        Section section;
        Integer priority;
        boolean setIcon, setBefore, setAfter, setBadge, setLongClick;
        String before, after;
        Supplier<Badge> badge;
        Supplier<Boolean> visible, enabled;
        Runnable onClick, onLongClick;

        TitleMenuItemSpec item(String id) {
            Builder builder = TitleMenuItemSpec.builder(id, onClick);
            apply(builder);
            return builder.build();
        }

        void apply(Builder builder) {
            if (label != null) builder.label(label);
            if (setIcon) builder.icon(icon);
            if (section != null) builder.section(section);
            if (priority != null) builder.priority(priority);
            if (setBefore) builder.before(before);
            if (setAfter) builder.after(after);
            if (setBadge) builder.badge(badge);
            if (visible != null) builder.visibleWhen(visible::get);
            if (enabled != null) builder.enabledWhen(enabled::get);
            if (onClick != null) builder.onClick(onClick);
            if (setLongClick) builder.onLongClick(onLongClick);
        }
    }
}
