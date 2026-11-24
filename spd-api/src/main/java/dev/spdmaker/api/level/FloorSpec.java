package dev.spdmaker.api.level;

import dev.spdmaker.api.Names;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.HeroHandle;
import dev.spdmaker.api.world.LevelEditor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

/** An immutable registration for one or more depths of a dungeon route. */
public final class FloorSpec {
    public static final int MAX_DEPTH = 100;
    // Dungeon persists depth + 1000 * branch in an int.
    public static final int MAX_BRANCH = (Integer.MAX_VALUE - MAX_DEPTH) / 1000;
    public enum Theme { SEWER, PRISON, CAVES, CITY, HALLS, MINING, VAULT }
    public enum Layout { DEFAULT, LOOP, LINE, BRANCHES, ARENA, CUSTOM }
    public enum Feeling { NONE, CHASM, WATER, GRASS, DARK, LARGE, TRAPS, SECRETS }

    public final int branch;
    public final String branchId;
    public final Set<Integer> depths;
    public final boolean replace;
    public final double chance;
    public final int connectAfterDepth;
    public final Entry entry;
    public final Theme baseTheme;
    public final Layout builder;
    public final String tilesTexture, waterTexture, music;
    public final Range standardRooms, specialRooms, secretRooms;
    public final Map<Feeling, Integer> feelings;
    public final int mobLimit;
    public final float respawnCooldown;
    public final List<Weighted> mobs, traps, plants;
    public final List<Loot> guaranteedLoot;
    public final Boss boss;
    public final BiPredicate<ActionContext, LevelEditor> onBuildMap;
    public final BiConsumer<ActionContext, LevelEditor> onPopulate;
    public final BiConsumer<ActionContext, HeroHandle> onEnter, onExit;

    private FloorSpec(Builder b) {
        branch = b.branch;
        branchId = b.branchId;
        depths = Collections.unmodifiableSet(new TreeSet<>(b.depths));
        replace = b.replace;
        chance = b.chance;
        connectAfterDepth = b.connectAfterDepth;
        entry = b.entry;
        baseTheme = b.baseTheme;
        builder = b.builder;
        tilesTexture = b.tilesTexture;
        waterTexture = b.waterTexture;
        music = b.music;
        standardRooms = b.standardRooms;
        specialRooms = b.specialRooms;
        secretRooms = b.secretRooms;
        feelings = Collections.unmodifiableMap(new LinkedHashMap<>(b.feelings));
        mobLimit = b.mobLimit;
        respawnCooldown = b.respawnCooldown;
        mobs = List.copyOf(b.mobs);
        traps = List.copyOf(b.traps);
        plants = List.copyOf(b.plants);
        guaranteedLoot = List.copyOf(b.guaranteedLoot);
        boss = b.boss;
        onBuildMap = b.onBuildMap;
        onPopulate = b.onPopulate;
        onEnter = b.onEnter;
        onExit = b.onExit;
    }

    /** Stable across registration order and installs; colliding names must use explicit numeric branches. */
    public static int branchNumber(String qualifiedId) {
        if (!Names.isQualifiedId(qualifiedId)) throw new IllegalArgumentException("Expected a qualified branch ID: " + qualifiedId);
        long hash = 0xcbf29ce484222325L;
        for (int i = 0; i < qualifiedId.length(); ++i) hash = (hash ^ qualifiedId.charAt(i)) * 0x100000001b3L;
        // Keep commonly used explicit branches separate from automatically assigned branches.
        return 1000 + (int) Math.floorMod(hash, MAX_BRANCH - 999L);
    }

    public static Builder builder() { return new Builder(); }

    public static final class Entry {
        public final int fromDepth, fromBranch;
        public final String room;
        private Entry(int fromDepth, int fromBranch, String room) {
            this.fromDepth = depth(fromDepth);
            this.fromBranch = branchIndex(fromBranch);
            this.room = Objects.requireNonNull(room, "room").toLowerCase(Locale.ROOT);
            if (!Set.of("special", "portal").contains(this.room)) throw new IllegalArgumentException("Unsupported entry room: " + room);
        }
    }

    public static final class Range {
        public final int min, max;
        private Range(int min, int max, int smallest) {
            if (min < smallest || min > max || max > 30) throw new IllegalArgumentException("Invalid room count range: " + min + ".." + max);
            this.min = min;
            this.max = max;
        }
    }

    public static final class Weighted {
        public final String id;
        public final int weight;
        private Weighted(String id, int weight) {
            if (weight <= 0) throw new IllegalArgumentException("Weight must be positive");
            this.id = id;
            this.weight = weight;
        }
    }

    public static final class Loot {
        public final String id;
        public final int count;
        private Loot(String id, int count) {
            if (count <= 0) throw new IllegalArgumentException("Loot count must be positive");
            this.id = id;
            this.count = count;
        }
    }

    public static final class Boss {
        public final String mob;
        public final boolean sealOnEnter, unsealOnBossDeath;
        public final Set<Integer> enabledDepths;
        private Boss(String mob, boolean sealOnEnter, boolean unsealOnBossDeath, Set<Integer> depths) {
            this.mob = mob;
            this.sealOnEnter = sealOnEnter;
            this.unsealOnBossDeath = unsealOnBossDeath;
            enabledDepths = Collections.unmodifiableSet(depths);
        }
    }

    public static final class Builder {
        private Set<Integer> depths = Set.of();
        private int branch;
        private String branchId;
        private boolean replace;
        private double chance = 1;
        private int connectAfterDepth = -1;
        private Entry entry;
        private Theme baseTheme = Theme.SEWER;
        private Layout builder = Layout.DEFAULT;
        private String tilesTexture, waterTexture, music;
        private Range standardRooms = new Range(6, 9, 1);
        private Range specialRooms = new Range(1, 2, 0);
        private Range secretRooms;
        private final Map<Feeling, Integer> feelings = new LinkedHashMap<>();
        private int mobLimit = -1;
        private float respawnCooldown = -1;
        private final List<Weighted> mobs = new ArrayList<>(), traps = new ArrayList<>(), plants = new ArrayList<>();
        private final List<Loot> guaranteedLoot = new ArrayList<>();
        private Boss boss;
        private BiPredicate<ActionContext, LevelEditor> onBuildMap;
        private BiConsumer<ActionContext, LevelEditor> onPopulate;
        private BiConsumer<ActionContext, HeroHandle> onEnter, onExit;


        public Builder branch(int value) { branch = branchIndex(value); branchId = null; return this; }
        public Builder branch(String value) { branchId = content(value); branch = branchNumber(branchId); return this; }
        public Builder branchId(String value) { return branch(value); }
        public Builder depths(int... value) { depths = depthSet(value); return this; }
        public Builder replace(boolean value) { replace = value; return this; }
        public Builder chance(double value) {
            if (!(value >= 0 && value <= 1)) throw new IllegalArgumentException("Chance must be between 0 and 1");
            chance = value; return this;
        }
        public Builder connectAfterDepth(int value) { connectAfterDepth = depth(value); return this; }
        public Builder entry(int fromDepth, int fromBranch) { return entry(fromDepth, fromBranch, "special"); }
        public Builder entry(int fromDepth, int fromBranch, String room) { entry = new Entry(fromDepth, fromBranch, room); return this; }
        public Builder baseTheme(String value) { return baseTheme(Theme.valueOf(value.toUpperCase(Locale.ROOT))); }
        public Builder baseTheme(Theme value) { baseTheme = Objects.requireNonNull(value); return this; }
        public Builder builder(String value) { return builder(Layout.valueOf(value.toUpperCase(Locale.ROOT))); }
        public Builder builder(Layout value) { builder = Objects.requireNonNull(value); return this; }
        public Builder tilesTexture(String value) { tilesTexture = asset(value, ".png"); return this; }
        public Builder waterTexture(String value) { waterTexture = asset(value, ".png"); return this; }
        public Builder music(String value) { music = asset(value, ".ogg"); return this; }
        public Builder standardRooms(int min, int max) { standardRooms = new Range(min, max, 1); return this; }
        public Builder specialRooms(int min, int max) { specialRooms = new Range(min, max, 0); return this; }
        public Builder secretRooms(int min, int max) { secretRooms = new Range(min, max, 0); return this; }
        public Builder feeling(String name, int weight) { return feeling(Feeling.valueOf(name.toUpperCase(Locale.ROOT)), weight); }
        public Builder feeling(Feeling value, int weight) {
            if (weight <= 0) throw new IllegalArgumentException("Feeling weight must be positive");
            feelings.put(Objects.requireNonNull(value), weight); return this;
        }
        public Builder mobLimit(int value) {
            if (value < 0) throw new IllegalArgumentException("Mob limit must be nonnegative");
            mobLimit = value; return this;
        }
        public Builder respawnCooldown(float value) {
            if (!(value > 0) || !Float.isFinite(value)) throw new IllegalArgumentException("Respawn cooldown must be finite and positive");
            respawnCooldown = value; return this;
        }
        public Builder mob(String id, int weight) { mobs.add(new Weighted(content(id), weight)); return this; }
        public Builder trap(String id, int weight) { traps.add(new Weighted(content(id), weight)); return this; }
        public Builder plant(String id, int weight) { plants.add(new Weighted(content(id), weight)); return this; }
        public Builder guaranteedLoot(String id, int count) { guaranteedLoot.add(new Loot(content(id), count)); return this; }
        public Builder boss(String mob, boolean sealOnEnter, boolean unsealOnBossDeath, int... depths) {
            boss = new Boss(content(mob), sealOnEnter, unsealOnBossDeath, depthSet(depths)); return this;
        }
        public Builder onBuildMap(BiPredicate<ActionContext, LevelEditor> cb) { onBuildMap = cb; return this; }
        public Builder onPopulate(BiConsumer<ActionContext, LevelEditor> cb) { onPopulate = cb; return this; }
        public Builder onEnter(BiConsumer<ActionContext, HeroHandle> cb) { onEnter = cb; return this; }
        public Builder onExit(BiConsumer<ActionContext, HeroHandle> cb) { onExit = cb; return this; }

        public FloorSpec build() {
            if (depths.isEmpty()) throw new IllegalArgumentException("A floor must declare at least one depth");
            int first = depths.iterator().next();
            if (entry != null && (branch < 2 || entry.fromBranch == branch))
                throw new IllegalArgumentException("An entry must link another branch to a custom branch");
            if (connectAfterDepth != -1 && (branch != 0 || connectAfterDepth >= first))
                throw new IllegalArgumentException("Continuation must link an earlier main-route floor");
            if (boss != null && (boss.enabledDepths.isEmpty() || !depths.containsAll(boss.enabledDepths)))
                throw new IllegalArgumentException("Boss depths must belong to the registered floor");
            return new FloorSpec(this);
        }

        private static String content(String value) {
            if (!Names.isQualifiedId(value)) throw new IllegalArgumentException("Expected a qualified content ID: " + value);
            return value;
        }

        private static String asset(String value, String extension) {
            if (!Names.isResourcePath(value) || !value.endsWith(extension))
                throw new IllegalArgumentException("Invalid " + extension + " resource path: " + value);
            return value;
        }
    }

    private static Set<Integer> depthSet(int[] values) {
        Set<Integer> result = new TreeSet<>();
        for (int value : values) result.add(depth(value));
        return result;
    }
    private static int depth(int value) {
        if (value < 1 || value > MAX_DEPTH) throw new IllegalArgumentException("Floor depth out of range: " + value);
        return value;
    }
    private static int branchIndex(int value) {
        if (value < 0 || value > MAX_BRANCH) throw new IllegalArgumentException("Floor branch out of range: " + value);
        return value;
    }
}
