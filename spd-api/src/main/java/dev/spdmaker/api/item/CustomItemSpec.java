package dev.spdmaker.api.item;

import dev.spdmaker.api.Names;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.HeroHandle;
import dev.spdmaker.api.world.ItemHandle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public final class CustomItemSpec extends ItemSpec {
    @FunctionalInterface public interface Action {
        void run(ActionContext ctx, HeroHandle hero, String action, ItemHandle item, Object target);
    }
    @FunctionalInterface public interface Description { String get(ItemHandle item); }

    public final boolean stackable, unique, upgradable;
    public final String defaultAction;
    public final List<String> actions;
    public final Action onAction;
    public final Effect onPickup, onDrop;
    public final Description descExtra;

    private CustomItemSpec(Builder b) {
        super(Kind.ITEM, b);
        stackable = b.stackable;
        unique = b.unique;
        upgradable = b.upgradable;
        defaultAction = b.defaultAction;
        actions = Collections.unmodifiableList(new ArrayList<>(b.actions));
        if (defaultAction != null && !actions.contains(defaultAction)
                && !"DROP".equals(defaultAction) && !"THROW".equals(defaultAction)) {
            throw new IllegalArgumentException("Default action must be listed in actions: " + defaultAction);
        }
        onAction = b.onAction;
        onPickup = b.onPickup;
        onDrop = b.onDrop;
        descExtra = b.descExtra;
    }

    public static Builder builder() { return new Builder(); }

    public static final class Builder extends ItemSpec.Builder<Builder> {
        private boolean stackable, unique, upgradable;
        private String defaultAction;
        private final LinkedHashSet<String> actions = new LinkedHashSet<>();
        private Action onAction;
        private Effect onPickup, onDrop;
        private Description descExtra;

        @Override protected Builder self() { return this; }
        public Builder stackable(boolean value) { stackable = value; return this; }
        public Builder unique(boolean value) { unique = value; return this; }
        public Builder upgradable(boolean value) { upgradable = value; return this; }
        public Builder defaultAction(String value) { defaultAction = value; return this; }
        public Builder actions(List<String> values) {
            actions.clear();
            LinkedHashSet<String> normalized = new LinkedHashSet<>();
            for (String action : Objects.requireNonNull(values, "actions")) {
                String key = action == null ? null : action.toLowerCase(Locale.ROOT);
                if (!Names.isContentKey(key) || "drop".equals(key) || "throw".equals(key) || !normalized.add(key)) {
                    throw new IllegalArgumentException("Invalid, reserved or duplicate custom action: " + action);
                }
                actions.add(action);
            }
            return this;
        }
        public Builder actions(String... values) { return actions(Arrays.asList(values)); }
        public Builder onAction(Action callback) { onAction = callback; return this; }
        public Builder onPickup(Effect callback) { onPickup = callback; return this; }
        public Builder onDrop(Effect callback) { onDrop = callback; return this; }
        public Builder descExtra(Description callback) { descExtra = callback; return this; }
        public CustomItemSpec build() { return new CustomItemSpec(this); }
    }
}
