package dev.spdmaker.api;

/** Cross-platform game callbacks. Listeners run on the thread that performs the operation. */
public final class Events {
    private Events() { }

    public interface Event { }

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
        public final ModData data;

        public LevelReady(int depth, int branch, boolean restored, ModData data) {
            this.depth = depth;
            this.branch = branch;
            this.restored = restored;
            this.data = data;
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

    public static final class ItemPickedUp implements Event {
        public final Actor hero;
        public final String contentId;
        public final int cell;

        public ItemPickedUp(Actor hero, String contentId, int cell) {
            this.hero = hero;
            this.contentId = contentId;
            this.cell = cell;
        }
    }

    /** Generator output, not notification of a successful drop on the ground. */
    public static final class LootRolled implements Event {
        public final int tier;
        public final String contentId;

        public LootRolled(int tier, String contentId) {
            this.tier = tier;
            this.contentId = contentId;
        }
    }

    /** Emitted for the base level mob pool before placement. */
    public static final class MobRolled implements Event {
        public final int depth;
        public final String contentId;

        public MobRolled(int depth, String contentId) {
            this.depth = depth;
            this.contentId = contentId;
        }
    }

    public static final class SceneCreated implements Event {
        public final String sceneName;

        public SceneCreated(String sceneName) {
            this.sceneName = sceneName;
        }
    }
}
