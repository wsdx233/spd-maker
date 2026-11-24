package dev.spdmaker.api.hero;

import dev.spdmaker.api.Names;
import dev.spdmaker.api.world.ItemOptions;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/** A selectable class. References are qualified IDs; image paths are relative to the declaring mod. */
public final class HeroSpec {
    public enum Base { WARRIOR, MAGE, ROGUE, HUNTRESS, DUELIST, CLERIC }
    public final Base base;
    public final String spritesheet, splash, avatar;
    public final int color;
    public final Stats stats;
    public final Kit kit;
    /** Null inherits that tier from the base class. An empty list explicitly disables a tier. */
    public final List<String> tier1, tier2, tier3, subclasses, armorAbilities;
    public final HeroEffects.Effect onInit, onLevelUp, onTurn;

    private HeroSpec(Builder b) {
        base = b.base; spritesheet = b.spritesheet; splash = b.splash; avatar = b.avatar;
        color = b.color; stats = b.stats; kit = b.kit;
        tier1 = b.tier1; tier2 = b.tier2; tier3 = b.tier3;
        subclasses = b.subclasses; armorAbilities = b.armorAbilities;
        onInit = b.onInit; onLevelUp = b.onLevelUp; onTurn = b.onTurn;
    }

    public static final class Builder {
        private Base base = Base.WARRIOR;
        private String spritesheet, splash, avatar;
        private int color = 0xFFFFFF;
        private Stats stats = Stats.DEFAULT;
        private Kit kit = Kit.EMPTY;
        private List<String> tier1, tier2, tier3, subclasses, armorAbilities;
        private HeroEffects.Effect onInit, onLevelUp, onTurn;

        public Builder base(Base v) { base = Objects.requireNonNull(v); return this; }
        public Builder spritesheet(String v) { spritesheet = png(v); return this; }
        public Builder splash(String v) { splash = png(v); return this; }
        public Builder avatar(String v) { avatar = png(v); return this; }
        public Builder color(int v) { color = integer(v, 0, 0xFFFFFF, "color"); return this; }
        public Builder stats(Stats v) { stats = Objects.requireNonNull(v); return this; }
        public Builder kit(Kit v) { kit = Objects.requireNonNull(v); return this; }
        public Builder tier1(List<String> v) { tier1 = ids(v, 8); return this; }
        public Builder tier2(List<String> v) { tier2 = ids(v, 8); return this; }
        public Builder tier3(List<String> v) { tier3 = ids(v, 8); return this; }
        public Builder subclasses(List<String> v) { subclasses = ids(v, 16); return this; }
        public Builder armorAbilities(List<String> v) { armorAbilities = ids(v, 16); return this; }
        public Builder onInit(HeroEffects.Effect v) { onInit = v; return this; }
        public Builder onLevelUp(HeroEffects.Effect v) { onLevelUp = v; return this; }
        public Builder onTurn(HeroEffects.Effect v) { onTurn = v; return this; }
        public HeroSpec build() {
            LinkedHashSet<String> slotted = new LinkedHashSet<>();
            for (List<String> tier : java.util.Arrays.asList(tier1, tier2, tier3)) {
                if (tier != null) for (String id : tier) {
                    if (!slotted.add(id)) throw new IllegalArgumentException("Talent repeated across tiers: " + id);
                }
            }
            return new HeroSpec(this);
        }
    }

    public static final class Stats {
        public static final Stats DEFAULT = new Stats(20, 5, 10, 10, 5, 1, 8);
        public final int baseHp, hpPerLevel, baseStr, attackSkill, defenseSkill, viewDistance;
        public final float speed;

        public Stats(int baseHp, int hpPerLevel, int baseStr, int attackSkill, int defenseSkill, float speed, int viewDistance) {
            this.baseHp = integer(baseHp, 1, 10_000, "baseHp");
            this.hpPerLevel = integer(hpPerLevel, 0, 1_000, "hpPerLevel");
            this.baseStr = integer(baseStr, 1, 1_000, "baseStr");
            this.attackSkill = integer(attackSkill, 0, 10_000, "attackSkill");
            this.defenseSkill = integer(defenseSkill, 0, 10_000, "defenseSkill");
            if (!(speed >= 0.01f && speed <= 100)) throw new IllegalArgumentException("Invalid speed");
            this.speed = speed;
            this.viewDistance = integer(viewDistance, 1, 32, "viewDistance");
        }
    }

    public static final class Kit {
        public static final Kit EMPTY = new Kit(null, null, null, List.of(), List.of());
        /** Null fields preserve base equipment. */
        public final Entry weapon, armor, artifact;
        public final List<Entry> items;
        public final List<String> identified;

        public Kit(Entry weapon, Entry armor, Entry artifact, List<Entry> items, List<String> identified) {
            this.weapon = weapon; this.armor = armor; this.artifact = artifact;
            this.items = List.copyOf(items);
            if (items.size() > 64) throw new IllegalArgumentException("Too many starting items");
            this.identified = ids(identified, 64);
            if (identified == null) throw new NullPointerException("identified");
            for (Entry entry : new Entry[] {weapon, armor, artifact}) {
                if (entry != null && entry.options.quantity != 1) throw new IllegalArgumentException("Starting equipment cannot stack");
            }
        }
    }

    public static final class Entry {
        public final String id;
        public final ItemOptions options;
        public Entry(String id, ItemOptions options) {
            this.id = qualified(id);
            this.options = Objects.requireNonNull(options);
        }
    }

    static String qualified(String id) {
        if (!Names.isQualifiedId(id)) throw new IllegalArgumentException("Invalid qualified ID: " + id);
        return id;
    }

    static List<String> ids(List<String> ids, int cap) {
        if (ids == null) return null;
        if (ids.size() > cap) throw new IllegalArgumentException("Too many IDs (max " + cap + ")");
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String id : ids) if (!unique.add(qualified(id))) throw new IllegalArgumentException("Duplicate ID: " + id);
        return List.copyOf(unique);
    }

    static String png(String path) {
        if (path != null && (!Names.isResourcePath(path) || !path.endsWith(".png"))) {
            throw new IllegalArgumentException("Expected a mod-local PNG: " + path);
        }
        return path;
    }

    static String icon(String key) {
        if (key == null || Names.isQualifiedId(key) && key.startsWith("vanilla:")) return key;
        return png(key);
    }

    static int integer(int value, int min, int max, String field) {
        if (value < min || value > max) throw new IllegalArgumentException("Invalid " + field + ": " + value);
        return value;
    }
}
