package dev.spdmaker.api;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntConsumer;

/** Title menu resolution and platform-independent native dialog helpers. */
public final class TitleMenu {
    private static volatile Dialogs dialogs;
    private TitleMenu() { }

    public interface Dialogs {
        String language();
        void message(String title, String message);
        void options(String title, String message, List<String> choices, IntConsumer selected);
    }

    public static void installDialogs(Dialogs adapter) { dialogs = Objects.requireNonNull(adapter); }
    public static String text(String qualifiedKey, String fallback) {
        Dialogs adapter = dialogs;
        if (adapter == null) return fallback;
        String text = Vfs.findText(qualifiedKey, adapter.language());
        return text == null ? fallback : text;
    }
    public static void message(String title, String message) { requireDialogs().message(title, message); }
    public static void options(String title, String message, List<String> choices, IntConsumer selected) {
        requireDialogs().options(title, message, new ArrayList<>(choices), selected);
    }
    private static Dialogs requireDialogs() {
        Dialogs adapter = dialogs;
        if (adapter == null) throw new IllegalStateException("Title menu is not active");
        return adapter;
    }

    /** A stable view until a menu contribution is published. */
    public static Object revision() { return ModRuntime.titleMenus(); }

    /** Resolves qualified vanilla defaults plus all registered contributions. */
    public static List<TitleMenuItemSpec> resolve(Collection<TitleMenuItemSpec> defaults) {
        return resolve(defaults, ModRuntime.titleMenus());
    }

    static List<TitleMenuItemSpec> resolve(Collection<TitleMenuItemSpec> defaults, Collection<TitleMenuEdit> editors) {
        Map<String, TitleMenuItemSpec> items = new LinkedHashMap<>();
        for (TitleMenuItemSpec item : defaults) items.put(item.id, item);
        // Publish all declarations before applying patches so dependency registration order is immaterial.
        for (TitleMenuEdit editor : editors) editor.apply(items, true);
        for (TitleMenuEdit editor : editors) editor.apply(items, false);
        List<TitleMenuItemSpec> result = new ArrayList<>(items.size());
        for (TitleMenuItemSpec.Section section : TitleMenuItemSpec.Section.values()) {
            List<TitleMenuItemSpec> pending = new ArrayList<>();
            for (TitleMenuItemSpec item : items.values()) if (item.section == section) pending.add(item);
            pending.sort(Comparator.<TitleMenuItemSpec>comparingInt(item -> item.id.equals("vanilla:play") ? 0 : 1)
                    .thenComparing(Comparator.comparingInt((TitleMenuItemSpec item) -> item.priority).reversed())
                    .thenComparing(item -> item.id));
            Map<String, List<String>> requires = new HashMap<>();
            for (TitleMenuItemSpec item : pending) {
                String id = item.id;
                if (item.before != null && !id.equals(item.before) && !item.before.equals("vanilla:play")) {
                    requires.computeIfAbsent(item.before, key -> new ArrayList<>()).add(id);
                }
                if (item.after != null && !id.equals(item.after) && !id.equals("vanilla:play")) {
                    requires.computeIfAbsent(id, key -> new ArrayList<>()).add(item.after);
                }
            }
            while (!pending.isEmpty()) {
                int chosen = -1;
                for (int i = 0; chosen < 0 && i < pending.size(); i++) {
                    List<String> dependencies = requires.get(pending.get(i).id);
                    if (dependencies == null || pending.stream().noneMatch(p -> dependencies.contains(p.id))) chosen = i;
                }
                // On a cycle, discard the incoming constraints of its highest-ranked entry.
                result.add(pending.remove(chosen < 0 ? 0 : chosen));
            }
        }
        return Collections.unmodifiableList(result);
    }
}
