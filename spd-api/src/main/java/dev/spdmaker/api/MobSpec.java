package dev.spdmaker.api;

import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ActorHandle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Immutable definition for an enemy using dungeon mob AI. */
public final class MobSpec {
    public enum Property { BOSS, MINIBOSS, UNDEAD, DEMONIC, INORGANIC, IMMOVABLE, FIERY, ICY, ELECTRIC, ACIDIC }
    public enum Vfx { MAGIC_BOLT, FIRE, FROST, SHADOW, NONE }

    public static final class Ranged {
        public final int range;
        public final Vfx vfx;
        public final Integer color;
        public Ranged(int range, Vfx vfx, Integer color) {
            if (range < 1 || range > 64 || color != null && (color < 0 || color > 0xFFFFFF)) {
                throw new IllegalArgumentException("Invalid ranged attack range or RGB color");
            }
            this.range = range;
            this.vfx = Objects.requireNonNull(vfx, "vfx");
            this.color = color;
        }
    }

    public static final class Loot {
        public final String itemId;
        public final float chance;
        public Loot(String itemId, float chance) {
            if ((!Names.isQualifiedId(itemId) && !Names.isContentKey(itemId)) || !Float.isFinite(chance) || chance < 0 || chance > 1) {
                throw new IllegalArgumentException("Invalid mob loot item or chance");
            }
            this.itemId = itemId;
            this.chance = chance;
        }
    }

    @FunctionalInterface public interface Lifecycle { void run(ActionContext context, ActorHandle self); }
    @FunctionalInterface public interface Combat { void run(ActionContext context, ActorHandle self, ActorHandle target); }
    @FunctionalInterface public interface DamageTaken { void run(ActionContext context, ActorHandle self, int damage); }
    @FunctionalInterface public interface CanAttack { boolean test(ActionContext context, ActorHandle self, ActorHandle target); }

    public static final class Phase {
        public final float hpRatio;
        public final Lifecycle onEnter;
        public Phase(float hpRatio, Lifecycle onEnter) {
            if (!Float.isFinite(hpRatio) || hpRatio <= 0 || hpRatio >= 1) throw new IllegalArgumentException("Invalid boss phase HP ratio");
            this.hpRatio = hpRatio;
            this.onEnter = Objects.requireNonNull(onEnter, "onEnter");
        }
    }

    public final String id;
    public final int health, accuracy, defense, minDamage, maxDamage, minDr, maxDr, exp, maxLevel, viewDistance;
    public final float attackDelay, speed;
    public final boolean flying;
    public final SpriteSpec sprite;
    public final Ranged ranged;
    public final Set<Property> properties;
    public final List<String> immunities, resistances, guaranteedLoot;
    public final List<Loot> loot;
    public final List<Phase> bossPhases;
    public final Lifecycle onSpawn, onTurn, onDeath;
    public final Combat onAttack, onZap;
    public final DamageTaken onDamageTaken;
    public final CanAttack canAttack;

    public MobSpec(String id, int health, int accuracy, int defense, int minDamage, int maxDamage) {
        this(id, builder(health, accuracy, defense, minDamage, maxDamage));
    }

    private MobSpec(String id, Builder b) {
        this.id = id;
        health = b.health;
        accuracy = b.accuracy;
        defense = b.defense;
        minDamage = b.minDamage;
        maxDamage = b.maxDamage;
        minDr = b.minDr;
        maxDr = b.maxDr;
        exp = b.exp;
        maxLevel = b.maxLevel;
        viewDistance = b.viewDistance;
        attackDelay = b.attackDelay;
        speed = b.speed;
        flying = b.flying;
        sprite = b.sprite;
        ranged = b.ranged;
        EnumSet<Property> tags = b.properties.clone();
        if (!b.bossPhases.isEmpty()) tags.add(Property.BOSS);
        properties = Collections.unmodifiableSet(tags);
        immunities = ids(b.immunities);
        resistances = ids(b.resistances);
        guaranteedLoot = ids(b.guaranteedLoot);
        loot = frozen(b.loot);
        ArrayList<Phase> phases = new ArrayList<>(b.bossPhases);
        phases.sort(Comparator.comparingDouble((Phase phase) -> phase.hpRatio).reversed());
        for (int i = 1; i < phases.size(); i++) if (phases.get(i - 1).hpRatio == phases.get(i).hpRatio) {
            throw new IllegalArgumentException("Duplicate boss phase HP ratio");
        }
        bossPhases = Collections.unmodifiableList(phases);
        onSpawn = b.onSpawn;
        onTurn = b.onTurn;
        onDeath = b.onDeath;
        onAttack = b.onAttack;
        onZap = b.onZap;
        onDamageTaken = b.onDamageTaken;
        canAttack = b.canAttack;
    }

    private MobSpec(String id, MobSpec spec) {
        this.id = id;
        health = spec.health;
        accuracy = spec.accuracy;
        defense = spec.defense;
        minDamage = spec.minDamage;
        maxDamage = spec.maxDamage;
        minDr = spec.minDr;
        maxDr = spec.maxDr;
        exp = spec.exp;
        maxLevel = spec.maxLevel;
        viewDistance = spec.viewDistance;
        attackDelay = spec.attackDelay;
        speed = spec.speed;
        flying = spec.flying;
        sprite = spec.sprite;
        ranged = spec.ranged;
        properties = spec.properties;
        immunities = spec.immunities;
        resistances = spec.resistances;
        guaranteedLoot = spec.guaranteedLoot;
        loot = spec.loot;
        bossPhases = spec.bossPhases;
        onSpawn = spec.onSpawn;
        onTurn = spec.onTurn;
        onDeath = spec.onDeath;
        onAttack = spec.onAttack;
        onZap = spec.onZap;
        onDamageTaken = spec.onDamageTaken;
        canAttack = spec.canAttack;
    }

    private static List<String> ids(List<String> input) {
        for (String id : input) if (!Names.isQualifiedId(id) && !Names.isContentKey(id)) throw new IllegalArgumentException("Invalid content id: " + id);
        return frozen(input);
    }
    private static <T> List<T> frozen(List<T> input) {
        for (T value : input) Objects.requireNonNull(value);
        return Collections.unmodifiableList(new ArrayList<>(input));
    }

    public MobSpec withId(String id) {
        if (!Names.isQualifiedId(id)) throw new IllegalArgumentException("Invalid mob id: " + id);
        return id.equals(this.id) ? this : new MobSpec(id, this);
    }

    public static Builder builder(int health, int accuracy, int defense, int minDamage, int maxDamage) {
        return new Builder(health, accuracy, defense, minDamage, maxDamage);
    }

    public static final class Builder {
        private final int health, accuracy, defense, minDamage, maxDamage;
        private int minDr, maxDr, exp = 1, maxLevel = 29, viewDistance = 8;
        private float attackDelay = 1, speed = 1;
        private boolean flying;
        private SpriteSpec sprite;
        private Ranged ranged;
        private final EnumSet<Property> properties = EnumSet.noneOf(Property.class);
        private final List<String> immunities = new ArrayList<>(), resistances = new ArrayList<>(), guaranteedLoot = new ArrayList<>();
        private final List<Loot> loot = new ArrayList<>();
        private final List<Phase> bossPhases = new ArrayList<>();
        private Lifecycle onSpawn, onTurn, onDeath;
        private Combat onAttack, onZap;
        private DamageTaken onDamageTaken;
        private CanAttack canAttack;

        private Builder(int health, int accuracy, int defense, int minDamage, int maxDamage) {
            if (health < 1 || accuracy < 1 || defense < 0 || minDamage < 0 || maxDamage < minDamage) {
                throw new IllegalArgumentException("Invalid mob stats");
            }
            this.health = health;
            this.accuracy = accuracy;
            this.defense = defense;
            this.minDamage = minDamage;
            this.maxDamage = maxDamage;
        }

        public Builder dr(int min, int max) {
            if (min < 0 || max < min) throw new IllegalArgumentException("Invalid mob DR");
            minDr = min; maxDr = max; return this;
        }
        public Builder exp(int value) { if (value < 0) throw new IllegalArgumentException("Negative EXP"); exp = value; return this; }
        public Builder maxLevel(int value) { if (value < 0 || value > Integer.MAX_VALUE - 2) throw new IllegalArgumentException("Invalid maximum level"); maxLevel = value; return this; }
        public Builder viewDistance(int value) { if (value < 0 || value > 64) throw new IllegalArgumentException("Invalid view distance"); viewDistance = value; return this; }
        public Builder attackDelay(float value) { checkPositive(value, "attack delay"); attackDelay = value; return this; }
        public Builder speed(float value) { checkPositive(value, "speed"); speed = value; return this; }
        private static void checkPositive(float value, String field) { if (!Float.isFinite(value) || value < 0.01f || value > 100) throw new IllegalArgumentException("Invalid " + field); }
        public Builder flying(boolean value) { flying = value; return this; }
        public Builder sprite(SpriteSpec value) { sprite = value; return this; }
        public Builder ranged(Ranged value) { ranged = value; return this; }
        public Builder properties(Property... values) { properties.addAll(Arrays.asList(values)); return this; }
        public Builder immunities(String... ids) { immunities.addAll(Arrays.asList(ids)); return this; }
        public Builder resistances(String... ids) { resistances.addAll(Arrays.asList(ids)); return this; }
        public Builder guaranteedLoot(String... ids) { guaranteedLoot.addAll(Arrays.asList(ids)); return this; }
        public Builder loot(Loot value) { loot.add(Objects.requireNonNull(value)); return this; }
        public Builder bossPhase(Phase value) { bossPhases.add(Objects.requireNonNull(value)); return this; }
        public Builder onSpawn(Lifecycle callback) { onSpawn = callback; return this; }
        public Builder onTurn(Lifecycle callback) { onTurn = callback; return this; }
        public Builder onDeath(Lifecycle callback) { onDeath = callback; return this; }
        public Builder onAttack(Combat callback) { onAttack = callback; return this; }
        public Builder onZap(Combat callback) { onZap = callback; return this; }
        public Builder onDamageTaken(DamageTaken callback) { onDamageTaken = callback; return this; }
        public Builder canAttack(CanAttack callback) { canAttack = callback; return this; }
        public MobSpec build() { return new MobSpec(null, this); }
    }
}
