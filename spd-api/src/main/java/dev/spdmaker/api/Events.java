package dev.spdmaker.api;

import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ActorHandle;
import dev.spdmaker.api.world.ItemHandle;
import dev.spdmaker.api.world.World;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

/** Cross-platform game callbacks. Listeners run on the thread that performs the operation. */
public final class Events {
    private Events() { }

    private static volatile Supplier<World> worlds;
    private static volatile Function<String, ActionContext> contexts;

    /** Host integration; event objects do not capture a world snapshot. */
    public static void installWorldProvider(Supplier<World> world, Function<String, ActionContext> context) {
        worlds = world;
        contexts = context;
    }

    public interface Event {
        default World world() {
            Supplier<World> provider = worlds;
            return provider == null ? null : provider.get();
        }
        default ActionContext context(String modId) {
            Function<String, ActionContext> provider = contexts;
            return provider == null ? null : provider.apply(modId);
        }
    }

    public static final class GameInit implements Event { }

    /** Fires once before drawing each scene frame on the render thread; not a simulation callback. */
    public static final class FrameTick implements Event {
        public final HudFrame frame;

        public FrameTick(HudFrame frame) { this.frame = frame; }

        @Override public World world() { return null; }
        @Override public ActionContext context(String modId) { return null; }
    }

    public interface Cancellable extends Event {
        boolean cancelled();
        void cancel();
    }

    /** A view of an actor in the current run. Retain its ID, not the view, across callbacks. */
    public interface Actor {
        int id();
        int cell();
        int health();
        int maxHealth();
        String contentId();
        boolean isHero();
        boolean applyBuff(String qualifiedBuffId);
        /** Live world handle when this view is backed by the game. */
        default ActorHandle handle() { return this instanceof ActorHandle ? (ActorHandle) this : null; }
    }

    /** Shared implementation; cancellation cannot be undone by a later handler. */
    public abstract static class Cancellation implements Cancellable {
        private boolean cancelled;
        @Override public final boolean cancelled() { return cancelled; }
        @Override public final void cancel() { cancelled = true; }
    }

    public static final class DungeonReady implements Event {
        public final boolean restored;
        public final int depth;
        public final Actor hero;
        public final ModData dungeonData;
        public final ModData heroData;

        public DungeonReady(boolean restored, int depth, Actor hero, ModData dungeonData, ModData heroData) {
            this.restored = restored;
            this.depth = depth;
            this.hero = hero;
            this.dungeonData = dungeonData;
            this.heroData = heroData;
        }
    }

    public static final class LevelReady implements Event {
        public final int depth;
        public final int branch;
        public final boolean restored;
        public final String levelId;
        public final ModData levelData;
        public final ModData data;

        public LevelReady(int depth, int branch, boolean restored, ModData data) {
            this(depth, branch, null, restored, data);
        }

        public LevelReady(int depth, int branch, String levelId, boolean restored, ModData data) {
            this.depth = depth;
            this.branch = branch;
            this.restored = restored;
            this.data = data;
            this.levelId = levelId;
            this.levelData = data;
        }
    }

    /** Before the scheduler calls a hero, mob or buff. Not a rendering callback. */
    public static final class ActorTurn implements Event {
        public enum Kind { HERO, MOB, BUFF }
        public final Kind kind;
        public final float time;
        public final Actor actor;
        /** Null for vanilla actors and buffs. */
        public final String contentId;

        public ActorTurn(Kind kind, float time, Actor actor, String contentId) {
            this.kind = kind;
            this.time = time;
            this.actor = actor;
            this.contentId = contentId;
        }
    }

    /** After a melee hit, before dodge-independent on-hit effects are applied to the target. */
    public static final class MeleeDamage implements Cancellable {
        public final Actor attacker;
        public final Actor defender;
        public final String weaponId;
        private int damage;
        private boolean cancelled;

        public MeleeDamage(Actor attacker, Actor defender, String weaponId, int damage) {
            this.attacker = attacker;
            this.defender = defender;
            this.weaponId = weaponId;
            this.damage = damage;
        }

        public int damage() { return damage; }

        public void setDamage(int damage) {
            if (damage < 0) throw new IllegalArgumentException("Negative melee damage");
            this.damage = damage;
        }

        @Override public boolean cancelled() { return cancelled; }
        @Override public void cancel() { cancelled = true; }
    }

    /** Before pickup; cancel to leave the item in its original location. */
    public static final class ItemPickedUp extends Cancellation {
        public final Actor hero;
        public final String contentId;
        public final ItemHandle item;
        public final int cell;

        public ItemPickedUp(Actor hero, String contentId, int cell) {
            this(hero, contentId, cell, null);
        }

        public ItemPickedUp(Actor hero, String contentId, int cell, ItemHandle item) {
            this.hero = hero;
            this.contentId = contentId;
            this.cell = cell;
            this.item = item;
        }
    }

    /** Generator output, not notification of a successful drop on the ground. */
    public static final class LootRolled implements Event {
        public final String category;
        private String itemId;
        public final int tier;
        public final String contentId;

        public LootRolled(int tier, String contentId) {
            this(null, tier, contentId, contentId);
        }

        public LootRolled(String category, int tier, String itemId, String contentId) {
            this.category = category;
            this.itemId = itemId;
            this.tier = tier;
            this.contentId = contentId;
        }

        public String itemId() { return itemId; }
        public void setItemId(String itemId) { this.itemId = itemId; }
    }

    /** Emitted for the base level mob pool before placement. */
    public static final class MobRolled implements Event {
        public final int branch;
        private String mobId;
        public final int depth;
        public final String contentId;

        public MobRolled(int depth, String contentId) {
            this(depth, 0, contentId, contentId);
        }

        public MobRolled(int depth, int branch, String mobId, String contentId) {
            this.branch = branch;
            this.mobId = mobId;
            this.depth = depth;
            this.contentId = contentId;
        }

        public String mobId() { return mobId; }
        public void setMobId(String mobId) { this.mobId = mobId; }
    }

    public static final class SceneCreated implements Event {
        public final String sceneName;

        public SceneCreated(String sceneName) {
            this.sceneName = sceneName;
        }
    }

    public static final class LevelTransition extends Cancellation {
        public final Actor hero;
        public final int fromDepth, fromBranch;
        private int toDepth, toBranch;
        public LevelTransition(Actor hero, int fromDepth, int fromBranch, int toDepth, int toBranch) {
            this.hero = hero;
            this.fromDepth = fromDepth;
            this.fromBranch = fromBranch;
            this.toDepth = toDepth;
            this.toBranch = toBranch;
        }
        public int toDepth() { return toDepth; }
        public void setToDepth(int depth) { toDepth = nonnegative(depth); }
        public int toBranch() { return toBranch; }
        public void setToBranch(int branch) { toBranch = nonnegative(branch); }
    }

    public static final class HeroMove extends Cancellation {
        public final Actor hero;
        public final int fromCell, toCell;
        public HeroMove(Actor hero, int fromCell, int toCell) {
            this.hero = hero;
            this.fromCell = fromCell;
            this.toCell = toCell;
        }
    }

    public static final class HeroLevelUp implements Event {
        public final Actor hero;
        public final int newLevel;
        public HeroLevelUp(Actor hero, int newLevel) { this.hero = hero; this.newLevel = newLevel; }
    }

    public static final class TalentUpgraded implements Event {
        public final Actor hero;
        public final String talentId;
        public final int newPoints;
        public TalentUpgraded(Actor hero, String talentId, int newPoints) {
            this.hero = hero;
            this.talentId = talentId;
            this.newPoints = newPoints;
        }
    }

    public static final class SubclassChosen implements Event {
        public final Actor hero;
        public final String subClassId;
        public SubclassChosen(Actor hero, String subClassId) { this.hero = hero; this.subClassId = subClassId; }
    }

    public static final class ArmorAbilityChosen implements Event {
        public final Actor hero;
        public final String abilityId;
        public ArmorAbilityChosen(Actor hero, String abilityId) { this.hero = hero; this.abilityId = abilityId; }
    }

    public static final class AttackRoll implements Event {
        public final Actor attacker, defender;
        public final String weaponId;
        private float accuracy, evasion;
        private Boolean hit;
        public AttackRoll(Actor attacker, Actor defender, String weaponId, float accuracy, float evasion) {
            this.attacker = attacker;
            this.defender = defender;
            this.weaponId = weaponId;
            this.accuracy = accuracy;
            this.evasion = evasion;
        }
        public float accuracy() { return accuracy; }
        public void setAccuracy(float accuracy) { this.accuracy = nonnegative(accuracy); }
        public float evasion() { return evasion; }
        public void setEvasion(float evasion) { this.evasion = nonnegative(evasion); }
        /** Null leaves the outcome to the (possibly modified) vanilla roll. */
        public Boolean hit() { return hit; }
        public void setHit(Boolean hit) { this.hit = hit; }
    }

    public abstract static class MutableDamage extends Cancellation {
        private int damage;
        MutableDamage(int damage) { this.damage = damage; }
        public final int damage() { return damage; }
        public final void setDamage(int damage) { this.damage = nonnegative(damage); }
    }

    public static final class RangedDamage extends MutableDamage {
        public final Actor attacker, defender;
        public final String itemId;
        public RangedDamage(Actor attacker, Actor defender, String itemId, int damage) {
            super(damage);
            this.attacker = attacker;
            this.defender = defender;
            this.itemId = itemId;
        }
    }

    public static final class MagicDamage extends MutableDamage {
        public final Actor attacker, defender;
        public final String sourceId;
        public MagicDamage(Actor attacker, Actor defender, String sourceId, int damage) {
            super(damage);
            this.attacker = attacker;
            this.defender = defender;
            this.sourceId = sourceId;
        }
    }

    public static final class DamageTaken extends MutableDamage {
        public final Actor target, source;
        public final String damageType;
        public DamageTaken(Actor target, Actor source, String damageType, int damage) {
            super(damage);
            this.target = target;
            this.source = source;
            this.damageType = damageType;
        }
    }

    public static final class CharHeal extends Cancellation {
        public final Actor actor;
        private int amount;
        public CharHeal(Actor actor, int amount) { this.actor = actor; this.amount = amount; }
        public int amount() { return amount; }
        public void setAmount(int amount) { this.amount = nonnegative(amount); }
    }

    public static final class CharDeath extends Cancellation {
        public final Actor victim, killer;
        public final String cause;
        public CharDeath(Actor victim, Actor killer, String cause) {
            this.victim = victim;
            this.killer = killer;
            this.cause = cause;
        }
    }

    public static final class BuffApplied extends Cancellation {
        public final Actor actor;
        public final String buffId;
        private float duration;
        /** Permanent and non-timed vanilla buffs use positive infinity. */
        public BuffApplied(Actor actor, String buffId, float duration) {
            this.actor = actor;
            this.buffId = buffId;
            this.duration = duration;
        }
        public float duration() { return duration; }
        public void setDuration(float duration) { this.duration = nonnegative(duration); }
    }

    public static final class BuffRemoved implements Event {
        public final Actor actor;
        public final String buffId;
        public BuffRemoved(Actor actor, String buffId) { this.actor = actor; this.buffId = buffId; }
    }

    public static final class ItemDropped implements Event {
        public final Actor hero;
        public final ItemHandle item;
        public final int cell;
        public ItemDropped(Actor hero, ItemHandle item, int cell) { this.hero = hero; this.item = item; this.cell = cell; }
    }

    public static final class ItemEquipped extends Cancellation {
        public final Actor hero;
        public final ItemHandle item;
        public ItemEquipped(Actor hero, ItemHandle item) { this.hero = hero; this.item = item; }
    }

    public static final class ItemUnequipped extends Cancellation {
        public final Actor hero;
        public final ItemHandle item;
        public ItemUnequipped(Actor hero, ItemHandle item) { this.hero = hero; this.item = item; }
    }

    public static final class ItemUsed extends Cancellation {
        public final Actor hero;
        public final ItemHandle item;
        public final String action;
        public ItemUsed(Actor hero, ItemHandle item, String action) { this.hero = hero; this.item = item; this.action = action; }
    }

    public static final class ItemUpgraded implements Event {
        public final Actor hero;
        public final ItemHandle item;
        public final int newLevel;
        public ItemUpgraded(Actor hero, ItemHandle item, int newLevel) { this.hero = hero; this.item = item; this.newLevel = newLevel; }
    }

    public static final class ItemIdentified implements Event {
        public final Actor hero;
        public final ItemHandle item;
        public ItemIdentified(Actor hero, ItemHandle item) { this.hero = hero; this.item = item; }
    }

    public static final class ItemCrafted implements Event {
        public final Actor hero;
        public final List<ItemHandle> inputs;
        public final ItemHandle output;
        public ItemCrafted(Actor hero, List<ItemHandle> inputs, ItemHandle output) {
            this.hero = hero;
            this.inputs = Collections.unmodifiableList(new ArrayList<>(inputs));
            this.output = output;
        }
    }

    public static final class ShopBuy extends Cancellation {
        public final Actor hero;
        public final ItemHandle item;
        private int price;
        public ShopBuy(Actor hero, ItemHandle item, int price) { this.hero = hero; this.item = item; this.price = price; }
        public int price() { return price; }
        public void setPrice(int price) { this.price = nonnegative(price); }
    }

    public static final class MobSpawned implements Event {
        public final Actor mob;
        public final int cell;
        public MobSpawned(Actor mob, int cell) { this.mob = mob; this.cell = cell; }
    }

    public static final class TrapTriggered extends Cancellation {
        public final String trapId;
        public final int cell;
        public final Actor actor;
        public TrapTriggered(String trapId, int cell, Actor actor) { this.trapId = trapId; this.cell = cell; this.actor = actor; }
    }

    public static final class PlantTriggered extends Cancellation {
        public final String plantId;
        public final int cell;
        public final Actor actor;
        public PlantTriggered(String plantId, int cell, Actor actor) { this.plantId = plantId; this.cell = cell; this.actor = actor; }
    }

    public static final class SearchUsed implements Event {
        public final Actor hero;
        public final int cell, radius;
        public SearchUsed(Actor hero, int cell, int radius) { this.hero = hero; this.cell = cell; this.radius = radius; }
    }

    private static int nonnegative(int value) {
        if (value < 0) throw new IllegalArgumentException("Negative event value");
        return value;
    }

    private static float nonnegative(float value) {
        if (!(value >= 0)) throw new IllegalArgumentException("Invalid event value");
        return value;
    }
}
