package dev.spdmaker.api;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Declarative title-menu entry. Suppliers and actions execute on the render thread. */
public final class TitleMenuItemSpec {
    public enum Section { PRIMARY, GRID, CORNER }

    public static final class Icon {
        public enum Kind { VANILLA, ITEM, PNG }
        public final Kind kind;
        public final String name;
        public final int image;
        private Icon(Kind kind, String name, int image) { this.kind = kind; this.name = name; this.image = image; }
        public static Icon vanilla(String name) {
            if (name == null || !name.matches("[A-Z][A-Z0-9_]*")) throw new IllegalArgumentException("Invalid vanilla icon");
            return new Icon(Kind.VANILLA, name, 0);
        }
        public static Icon item(int image) {
            if (image < 0) throw new IllegalArgumentException("Invalid item icon");
            return new Icon(Kind.ITEM, null, image);
        }
        public static Icon png(String path) {
            if (!Names.isResourcePath(path) || !path.endsWith(".png")) throw new IllegalArgumentException("Invalid PNG icon path");
            return new Icon(Kind.PNG, path, 0);
        }
    }

    public static final class Badge {
        public final String text;
        public final int color;
        public Badge(String text, int color) { this.text = Objects.requireNonNull(text); this.color = color & 0xffffff; }
    }

    public final String id, before, after, iconOwner;
    public final Section section;
    public final int priority;
    public final Supplier<String> label;
    public final Icon icon;
    public final Supplier<Badge> badge;
    public final BooleanSupplier visibleWhen, enabledWhen;
    public final Runnable onClick, onLongClick;

    private TitleMenuItemSpec(Builder b) {
        id = b.id; iconOwner = b.iconOwner; section = b.section; priority = b.priority;
        before = b.before; after = b.after; label = b.label; icon = b.icon; badge = b.badge;
        visibleWhen = b.visibleWhen; enabledWhen = b.enabledWhen;
        onClick = b.onClick; onLongClick = b.onLongClick;
    }

    public static Builder builder(String id, Runnable onClick) {
        return new Builder(id).onClick(Objects.requireNonNull(onClick));
    }

    public static final class Builder {
        String id, before, after, iconOwner;
        Section section = Section.GRID;
        int priority;
        Supplier<String> label;
        Icon icon;
        Supplier<Badge> badge;
        int mask;
        BooleanSupplier visibleWhen, enabledWhen;
        Runnable onClick, onLongClick;

        Builder(String id) { this.id = id; }
        Builder(TitleMenuItemSpec from) {
            id = from.id; iconOwner = from.iconOwner; before = from.before; after = from.after;
            section = from.section; priority = from.priority; label = from.label; icon = from.icon;
            badge = from.badge; visibleWhen = from.visibleWhen; enabledWhen = from.enabledWhen;
            onClick = from.onClick; onLongClick = from.onLongClick;
        }
        public Builder label(String label) { return label(() -> label); }
        public Builder label(Supplier<String> label) { this.label = label; mask |= 1; return this; }
        public Builder icon(Icon icon) { this.icon = icon; mask |= 2; return this; }
        public Builder section(Section section) { this.section = Objects.requireNonNull(section); mask |= 4; return this; }
        public Builder priority(int priority) { this.priority = priority; mask |= 8; return this; }
        public Builder before(String target) { before = target; mask |= 16; return this; }
        public Builder after(String target) { after = target; mask |= 32; return this; }
        public Builder badge(Supplier<Badge> badge) { this.badge = badge; mask |= 64; return this; }
        public Builder visibleWhen(BooleanSupplier value) { visibleWhen = value; mask |= 128; return this; }
        public Builder enabledWhen(BooleanSupplier value) { enabledWhen = value; mask |= 256; return this; }
        public Builder onClick(Runnable action) { onClick = action; mask |= 512; return this; }
        public Builder onLongClick(Runnable action) { onLongClick = action; mask |= 1024; return this; }
        public TitleMenuItemSpec build() { return new TitleMenuItemSpec(this); }
    }
}
