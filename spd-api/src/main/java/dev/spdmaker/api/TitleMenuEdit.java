package dev.spdmaker.api;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/** Registration-scope editor. An unqualified ID belongs to the registering mod. */
public final class TitleMenuEdit {
    private final String owner;
    private final Runnable checkOpen;
    private final Set<String> added = new HashSet<>();
    private final List<Consumer<Map<String, TitleMenuItemSpec>>> declarations = new ArrayList<>();
    private final List<Consumer<Map<String, TitleMenuItemSpec>>> patches = new ArrayList<>();

    TitleMenuEdit(String owner, Runnable checkOpen) { this.owner = owner; this.checkOpen = checkOpen; }

    public void add(TitleMenuItemSpec item) {
        checkOpen.run();
        String id = qualify(item.id);
        if (!id.startsWith(owner + ':') || !added.add(id)) throw new IllegalArgumentException("Invalid or duplicate menu entry: " + id);
        TitleMenuItemSpec next = normalize(new TitleMenuItemSpec.Builder(item), id);
        declarations.add(items -> items.putIfAbsent(id, next));
    }

    public void modify(String target, Consumer<TitleMenuItemSpec.Builder> edit) {
        checkOpen.run();
        String id = qualify(target);
        // Capture only the fields the consumer actually writes. Never invoke mod code while resolving.
        TitleMenuItemSpec.Builder patch = new TitleMenuItemSpec.Builder(id);
        edit.accept(patch);
        TitleMenuItemSpec delta = normalize(patch, id);
        int mask = patch.mask;
        append(id, old -> old == null || !editable(id) ? old : patch(old, delta, mask));
    }

    public void replace(String target, TitleMenuItemSpec item) {
        checkOpen.run();
        String id = qualify(target);
        TitleMenuItemSpec next = normalize(new TitleMenuItemSpec.Builder(item), id);
        append(id, old -> old == null || !editable(id) ? old : protectPlay(old, new TitleMenuItemSpec.Builder(next)));
    }

    public void hide(String target) {
        checkOpen.run();
        String id = qualify(target);
        append(id, old -> !editable(id) || id.equals("vanilla:play") ? old : null);
    }

    public void move(String target, TitleMenuItemSpec.Section section, int priority, String before, String after) {
        modify(target, b -> b.section(section).priority(priority).before(before).after(after));
    }

    private void append(String id, UnaryOperator<TitleMenuItemSpec> op) {
        patches.add(items -> items.compute(id, (key, old) -> op.apply(old)));
    }

    void apply(Map<String, TitleMenuItemSpec> items, boolean adding) {
        for (Consumer<Map<String, TitleMenuItemSpec>> op : adding ? declarations : patches) op.accept(items);
    }
    private String qualify(String id) {
        Objects.requireNonNull(id);
        String qualified = id.indexOf(':') < 0 ? owner + ':' + id : id;
        if (!Names.isQualifiedId(qualified)) throw new IllegalArgumentException("Invalid menu ID: " + id);
        return qualified;
    }
    private boolean editable(String id) {
        return !(id.equals("spd_bridge:mods") || id.equals("spd_multiplayer:multiplayer")) || id.startsWith(owner + ':');
    }
    private TitleMenuItemSpec normalize(TitleMenuItemSpec.Builder b, String id) {
        b.id = id;
        b.before = b.before == null ? null : qualify(b.before);
        b.after = b.after == null ? null : qualify(b.after);
        b.iconOwner = owner;
        return b.build();
    }
    private static TitleMenuItemSpec patch(TitleMenuItemSpec old, TitleMenuItemSpec delta, int mask) {
        TitleMenuItemSpec.Builder b = new TitleMenuItemSpec.Builder(old);
        if ((mask & 1) != 0) b.label = delta.label;
        if ((mask & 2) != 0) { b.icon = delta.icon; b.iconOwner = delta.iconOwner; }
        if ((mask & 4) != 0) b.section = delta.section;
        if ((mask & 8) != 0) b.priority = delta.priority;
        if ((mask & 16) != 0) b.before = delta.before;
        if ((mask & 32) != 0) b.after = delta.after;
        if ((mask & 64) != 0) b.badge = delta.badge;
        if ((mask & 128) != 0) b.visibleWhen = delta.visibleWhen;
        if ((mask & 256) != 0) b.enabledWhen = delta.enabledWhen;
        if ((mask & 512) != 0) b.onClick = delta.onClick;
        if ((mask & 1024) != 0) b.onLongClick = delta.onLongClick;
        return protectPlay(old, b);
    }
    private static TitleMenuItemSpec protectPlay(TitleMenuItemSpec previous, TitleMenuItemSpec.Builder b) {
        if (previous.id.equals("vanilla:play")) {
            b.section = TitleMenuItemSpec.Section.PRIMARY;
            b.onClick = previous.onClick;
            b.onLongClick = previous.onLongClick;
            b.visibleWhen = null;
            b.enabledWhen = null;
        }
        return b.build();
    }
}
