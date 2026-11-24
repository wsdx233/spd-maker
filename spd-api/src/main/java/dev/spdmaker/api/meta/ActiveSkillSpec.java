package dev.spdmaker.api.meta;

import dev.spdmaker.api.Names;
import dev.spdmaker.api.hero.HeroEffects.Cast;
import dev.spdmaker.api.world.ItemHandle;
import dev.spdmaker.api.world.Targeting;

import java.util.Objects;
import java.util.function.Predicate;

/** A shortcut skill registered by ID, optionally restricted to a class, subclass or learned talent. */
public final class ActiveSkillSpec {
    public static final int MAX_COOLDOWN = 1_000_000;
    public static final int MAX_CHARGES = 99;

    /** Mod-local PNG or a qualified vanilla icon ID. */
    public final String icon;
    /** All non-null bindings must match; IDs may refer to vanilla or mod content. */
    public final String heroId, subclassId, talentId;
    /** Turns to restore one charge (zero means no recharge delay). */
    public final int cooldown;
    /** Full and initial charge count. Depleted charges restore one at a time. */
    public final int charges;
    public final Targeting targeting;
    public final Predicate<ItemHandle> itemFilter;
    /** Receives nil/null, the hero, a cell index or an inventory item, and the talent rank (1 if unbound). */
    public final Cast onCast;

    private ActiveSkillSpec(Builder b) {
        icon = b.icon;
        heroId = b.heroId;
        subclassId = b.subclassId;
        talentId = b.talentId;
        cooldown = b.cooldown;
        charges = b.charges;
        targeting = b.targeting;
        itemFilter = b.itemFilter == null ? null : targeting.itemFilter(b.itemFilter);
        onCast = Objects.requireNonNull(b.onCast, "onCast");
    }

    public static final class Builder {
        private String icon, heroId, subclassId, talentId;
        private int cooldown, charges = 1;
        private Targeting targeting = Targeting.NONE;
        private Predicate<ItemHandle> itemFilter;
        private Cast onCast;

        public Builder icon(String v) {
            if (v != null && !(v.startsWith("vanilla:") && Names.isQualifiedId(v))
                    && !(Names.isResourcePath(v) && v.endsWith(".png"))) {
                throw new IllegalArgumentException("Expected a mod-local PNG or a vanilla icon ID: " + v);
            }
            icon = v;
            return this;
        }
        public Builder hero(String id) { heroId = binding(id); return this; }
        public Builder subclass(String id) { subclassId = binding(id); return this; }
        public Builder talent(String id) { talentId = binding(id); return this; }
        public Builder cooldown(int v) {
            if (v < 0 || v > MAX_COOLDOWN) throw new IllegalArgumentException("Invalid skill cooldown: " + v);
            cooldown = v;
            return this;
        }
        public Builder charges(int v) {
            if (v < 1 || v > MAX_CHARGES) throw new IllegalArgumentException("Invalid skill charges: " + v);
            charges = v;
            return this;
        }
        public Builder targeting(Targeting v) { targeting = Objects.requireNonNull(v, "targeting"); return this; }
        public Builder itemFilter(Predicate<ItemHandle> v) { itemFilter = v; return this; }
        public Builder onCast(Cast v) { onCast = v; return this; }
        public ActiveSkillSpec build() { return new ActiveSkillSpec(this); }

        private static String binding(String id) {
            if (id != null && !Names.isQualifiedId(id)) throw new IllegalArgumentException("Invalid skill binding: " + id);
            return id;
        }
    }
}
