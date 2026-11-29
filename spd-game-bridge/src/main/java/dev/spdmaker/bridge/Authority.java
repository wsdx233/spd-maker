package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.QuickSlot;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Ghoul;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Golem;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.ShadowCaster;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.GhoulSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.GolemSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.GooSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Goo;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.DM300;
import com.shatteredpixel.shatteredpixeldungeon.sprites.DM300Sprite;
import com.shatteredpixel.shatteredpixeldungeon.ui.ActionIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.QuickSlotButton;
import com.watabou.noosa.Game;
import com.watabou.noosa.particles.Emitter;
import com.watabou.utils.Callback;
import com.watabou.utils.PathFinder;
import com.watabou.utils.Random;
import com.watabou.utils.SparseArray;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.function.Predicate;

/** Scoped adapter for vanilla's singleton fields on the render or headless simulation owner. */
public final class Authority {
    private static final ThreadLocal<Authority> CURRENT = new ThreadLocal<>();
    private static Authority lease;
    private static volatile Thread renderThread;

    private final Thread thread = Thread.currentThread();
    private final AuthorityStatics statics = new AuthorityStatics();
    private boolean batching, entered;
    private final Scope leaveRoot = this::exit;
    private final Scope leaveBatch = this::endBatch;
    private final RoomEffects effects = new RoomEffects();
    private final RoomShadow shadow = new RoomShadow();
    private final ModDataComponent dungeonModData = new ModDataComponent();
    private final Iterable<? extends Member> members;
    private final int partySize;
    private PartyBalance.Generation balanceGeneration;
    private final Emitter emitter = new Emitter() {
        @Override public void startDelayed(Factory factory, float interval, int quantity, float delay) { }
    };
    private Mob boss;
    private boolean bossBleeding;
    private Floor floor;
    private Member currentMember;
    // Follows the hero across floors; delayed prompts are independently bound to their level.
    private final IdentityHashMap<Hero, ActionIndicator.Action> indicators = new IdentityHashMap<>();
    private NotesState notesExchange;
    private NotesState routedNotes;
    private RandomState randomExchange;
    private PathState pathExchange;
    private boolean[] noVisualFov;
    private Runnable semanticWin;
    private TravelHandler travel;
    private TransitHandler transit;
    private final ArrayDeque<Callback> actorImpacts = new ArrayDeque<>();

    public interface ActorAccess {
        int authorityPriority();
        float authorityTime();
        void authorityShiftTime(float delta);
        void authoritySetNow(float value);
        void authorityBegin();
        void authorityEnd();
        boolean authorityAct();
        int authorityNextId();
        void authoritySwapActors(ActorState state);
        void authorityUnregister();
        Actor authorityNextNonHero(float horizon);
        Actor authorityNextMatching(float horizon, Predicate<Actor> filter);
        void authorityShiftMatching(float delta, Predicate<Actor> filter);
    }

    public interface ItemAccess {
        void authorityExecute(Hero hero, String action);
    }

    /** The scheduler's static fields travel together; a floor is swapped only between actor turns. */
    public static final class ActorState {
        public HashSet<Actor> all = new HashSet<>();
        public HashSet<Char> chars = new HashSet<>();
        public SparseArray<Actor> ids = new SparseArray<>();
        public int nextId;
        public float now;

        public ActorState(int nextId) { this.nextId = nextId; }
    }

    public static final class NotesState {
        public ArrayList<Notes.Record> records = new ArrayList<>();
        public int nextCustomId;
    }

    public static final class RandomState {
        public ArrayDeque<java.util.Random> generators = new ArrayDeque<>(1);

        public RandomState(long seed) { generators.push(new java.util.Random(seed)); }
    }
    /** Geometry, offsets and scratch buffers borrowed by vanilla pathfinding during a floor scope. */
    public static final class PathState {
        public int size, width;
        public int[] distance, maxVal, queue, dir, dirLR, neighbours4, neighbours8, neighbours9, circle4, circle8;
        public boolean[] goals, queued;
    }


    public static final class Floor {
        private final Iterable<? extends Member> members;
        private Mob boss;
        private boolean bossBleeding;
        private PartyBalance.RewardStreams rewards;

        public Floor(Iterable<? extends Member> members) { this.members = members; }
    }

    public interface MobAccess {
        boolean authorityEnemySeen();
        void authorityForgetEnemy(Char character);
        Char authorityEnemy();
        boolean authorityCanAttack(Char enemy);
    }

    public interface Member {
        Hero hero();
        QuickSlot quickslot();
        boolean[] fov();
        default boolean[] directFov() { return fov(); }
        boolean[] visited();
        boolean[] mapped();
        Char lastTarget();
        void lastTarget(Char target);
        default NotesState notes() { return null; }
    }

    public interface Scope extends AutoCloseable {
        @Override void close();
    }

    public enum Travel { FALL, JUMP, PASSAGE, SCRIPTED }

    @FunctionalInterface
    public interface TravelHandler {
        /** Returns a rejection message, or null when the migration was queued. */
        String request(Hero hero, Travel travel, int cell);
    }

    @FunctionalInterface
    public interface TransitHandler {
        /** A rejection message, or null when the migration was queued. */
        String request(Hero hero, int depth, int branch, int cell);
    }

    public static void markRenderThread(Game game) {
        if (Game.instance == game) renderThread = Thread.currentThread();
    }

    static void checkRenderLane() { AuthorityStatics.checkLane(renderThread); }

    /** Retire the idle vanilla scheduler before joining or hosting from the lobby. */
    public static void prepareLobby() { AuthorityStatics.stopSoloActor(renderThread); }

    public static synchronized Authority acquire(Iterable<? extends Member> members) {
        return acquire(members, 1);
    }

    public static synchronized Authority acquire(Iterable<? extends Member> members, int partySize) {
        if (partySize < 1) throw new IllegalArgumentException("Empty starting party");
        if (lease != null) throw new IllegalStateException("The process already hosts a dungeon authority");
        AuthorityStatics.checkLane(renderThread);
        return lease = new Authority(members, partySize);
    }

    private Authority(Iterable<? extends Member> members, int partySize) {
        this.members = members;
        this.partySize = partySize;
    }

    public synchronized void release() {
        checkThread();
        synchronized (Authority.class) {
            if (lease != this || active() || batching) throw new IllegalStateException("Authority is still scoped");
            boss = null;
            indicators.clear();
            lease = null;
        }
    }

    private void checkThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("Wrong dungeon thread");
    }

    /** Borrow the root across consecutive, synchronous owner operations. An idle tick never mounts it.
     * Floor, scheduler and member scopes still close at every operation boundary. */
    public Scope batch() {
        checkThread();
        if (batching || active()) throw new IllegalStateException("Nested authority batch");
        batching = true;
        return leaveBatch;
    }

    /** A synchronous transport callback must see foreground statics, not even the room root. */
    public void suspendBatch() {
        checkThread();
        if (entered) throw new IllegalStateException("Cannot suspend an entered authority scope");
        if (batching && CURRENT.get() == this) unmountRoot();
    }

    private void endBatch() {
        suspendBatch();
        batching = false;
    }

    public Scope enter() {
        checkThread();
        Authority current = CURRENT.get();
        if (entered || current != null && (current != this || !batching)) throw new IllegalStateException("Nested authority root");
        if (current == null) {
            AuthorityStatics.checkLane(renderThread);
            statics.mount();
            CURRENT.set(this);
        }
        entered = true;
        return leaveRoot;
    }

    private void exit() {
        checkThread();
        if (!entered || CURRENT.get() != this) throw new IllegalStateException("Authority is not entered");
        entered = false;
        if (!batching) unmountRoot();
    }

    private void unmountRoot() {
        try { statics.unmount(); }
        finally { CURRENT.remove(); }
    }

    public static boolean active() { return CURRENT.get() != null; }

    static ModDataComponent dungeonModData() {
        Authority authority = CURRENT.get();
        return authority == null ? null : authority.dungeonModData;
    }

    /** Starting seats, not the current floor roster, connected seats, or surviving heroes. */
    public static int partySize() {
        Authority authority = CURRENT.get();
        return authority == null ? 1 : authority.partySize;
    }

    public Scope generateFloorBalance() {
        if (CURRENT.get() != this || balanceGeneration != null) throw new IllegalStateException("Invalid generation scope");
        if (partySize == 1) return () -> { };
        balanceGeneration = new PartyBalance.Generation(partySize);
        return () -> balanceGeneration = null;
    }

    static PartyBalance.Generation balanceGeneration() {
        Authority authority = CURRENT.get();
        return authority == null ? null : authority.balanceGeneration;
    }

    static PartyBalance.RewardStreams rewardStreams() {
        Floor floor = CURRENT.get().floor;
        if (floor == null) throw new IllegalStateException("Party rewards require a mounted floor");
        if (floor.rewards == null) floor.rewards = new PartyBalance.RewardStreams(Dungeon.seedCurDepth());
        return floor.rewards;
    }

    /** Keep an animation's native impact in the current actor turn, after launch bookkeeping. */
    public static void afterActorLaunch(Callback impact) {
        CURRENT.get().actorImpacts.addLast(impact);
    }

    public static void finishActorLaunches(boolean resolve) {
        Authority room = CURRENT.get();
        if (room == null) return;
        try {
            if (resolve) {
                while (!room.actorImpacts.isEmpty()) room.actorImpacts.removeFirst().call();
            }
        } finally {
            room.actorImpacts.clear();
        }
    }

    public static RoomEffects effects() {
        Authority authority = CURRENT.get();
        return authority == null || authority.floor == null ? null : authority.effects;
    }

    /** Owner-thread queue check; looking for new effects must not mount the dungeon. */
    public boolean hasPendingEffects(Member viewer) {
        checkThread();
        return effects.hasPending(viewer);
    }

    public static Member currentMember() {
        Authority authority = CURRENT.get();
        return authority == null ? null : authority.currentMember;
    }

    /** Brackets a direct intent, excluding automatic actor turns and legacy smoke commands. */
    public static Scope semanticIntent(Runnable requestWin) {
        Authority authority = CURRENT.get();
        if (authority == null || authority.semanticWin != null) throw new IllegalStateException("Invalid intent scope");
        authority.semanticWin = requestWin;
        return () -> authority.semanticWin = null;
    }

    public static void requirePresentation(String message) {
        Authority authority = CURRENT.get();
        if (authority != null && authority.semanticWin != null) throw new PresentationRequired(message);
    }

    public static void endExpedition() {
        Authority authority = CURRENT.get();
        if (authority != null && authority.semanticWin != null) authority.semanticWin.run();
    }

    /** Includes automatic actor turns: a trap or expiring levitation can force a fall. */
    public Scope travelWith(TravelHandler handler) {
        if (CURRENT.get() != this || travel != null) throw new IllegalStateException("Invalid travel scope");
        travel = handler;
        return () -> travel = null;
    }

    public static String requestTravel(Hero hero, Travel kind, int cell) {
        Authority authority = CURRENT.get();
        return authority == null || authority.travel == null ? "Floor travel is unavailable"
                : authority.travel.request(hero, kind, cell);
    }

    public Scope transitWith(TransitHandler handler) {
        if (CURRENT.get() != this || transit != null) throw new IllegalStateException("Invalid transit scope");
        transit = handler;
        return () -> transit = null;
    }

    public static String requestTransit(Hero hero, int depth, int branch, int cell) {
        Authority authority = CURRENT.get();
        return authority == null || authority.transit == null ? "Floor transit is unavailable now"
                : authority.transit.request(hero, depth, branch, cell);
    }

    public static final class PresentationRequired extends RuntimeException {
        private PresentationRequired(String message) { super(message, null, false, false); }
    }

    public static Emitter emitter() { return CURRENT.get().emitter; }
    public static Iterable<? extends Member> members() {
        Authority authority = CURRENT.get();
        return authority.floor == null ? authority.members : authority.floor.members;
    }

    public static boolean roomTeammates(Char first, Char second) {
        if (!active() || !(first instanceof Hero) || !(second instanceof Hero) || first == second) return false;
        boolean firstFound = false, secondFound = false;
        for (Member member : members()) {
            firstFound |= member.hero() == first;
            secondFound |= member.hero() == second;
            if (firstFound && secondFound) return true;
        }
        return false;
    }

    public static void boss(Mob mob) {
        Authority authority = CURRENT.get();
        if (authority.floor == null) {
            if (authority.boss != mob) authority.bossBleeding = false;
            authority.boss = mob;
        } else {
            if (authority.floor.boss != mob) authority.floor.bossBleeding = false;
            authority.floor.boss = mob;
        }
    }

    public static Mob assignedBoss() {
        Authority authority = CURRENT.get();
        Mob boss = authority.floor == null ? authority.boss : authority.floor.boss;
        return boss != null && boss.isAlive() && Dungeon.level != null && Dungeon.level.mobs.contains(boss) ? boss : null;
    }

    public static boolean bossAssigned() { return assignedBoss() != null; }

    public static void bossBleeding(boolean value) {
        Authority authority = CURRENT.get();
        if (authority.floor == null) authority.bossBleeding = value;
        else authority.floor.bossBleeding = value;
    }

    public static boolean bossBleeding() {
        Authority authority = CURRENT.get();
        return (authority.floor == null ? authority.bossBleeding : authority.floor.bossBleeding) && bossAssigned();
    }

    public Scope floor(Floor next) {
        if (CURRENT.get() != this || floor != null) throw new IllegalStateException("Cannot nest floor scopes");
        floor = next;
        return () -> floor = null;
    }

    // Reset hooks are an AOT-safe entry to exchange package-private vanilla statics. Normal
    // resets are untouched, including resets made by dungeon initialization while scoped.
    public static NotesState notesExchange() {
        Authority authority = CURRENT.get();
        return authority == null ? null : authority.notesExchange;
    }

    public static RandomState randomExchange() {
        Authority authority = CURRENT.get();
        return authority == null ? null : authority.randomExchange;
    }

    public void swapRandom(RandomState state) {
        if (CURRENT.get() != this) throw new IllegalStateException("Authority scope required");
        randomExchange = state;
        try { Random.resetGenerators(); }
        finally { randomExchange = null; }
    }

    public static PathState pathExchange() {
        Authority authority = CURRENT.get();
        return authority == null ? null : authority.pathExchange;
    }

    public void swapPathfinder(PathState state) {
        if (CURRENT.get() != this) throw new IllegalStateException("Authority scope required");
        pathExchange = state;
        try { PathFinder.setMapSize(0, 0); }
        finally { pathExchange = null; }
    }

    public interface HeroAccess {
        void authorityClearFloorState();
        int authorityInterrupts();
        void authorityContinueAction();
        /** Remaining native steps; read only while the authoritative floor is mounted. */
        PathFinder.Path authorityPath();
    }

    private void routeNotes(NotesState notes) {
        if (routedNotes == notes) return;
        if (routedNotes != null) swapNotes(routedNotes);
        if (notes != null) swapNotes(notes);
        routedNotes = notes;
    }

    private void swapNotes(NotesState state) {
        notesExchange = state;
        try { Notes.reset(); }
        finally { notesExchange = null; }
    }
    public static Scope routeMember(Member member) { return CURRENT.get().route(member); }

    public static void castSight(Level level, int x, int y, int width, boolean[] visible, boolean[] blocking, int radius) {
        Authority authority = CURRENT.get();
        if (authority == null || authority.floor == null || level != Dungeon.level) {
            ShadowCaster.castShadow(x, y, width, visible, blocking, radius);
            return;
        }
        long start = FrameTrace.begin();
        try {
            boolean hit = false;
            if (blocking == level.losBlocking) hit = authority.shadow.cast(x, y, width, visible, blocking, radius);
            else ShadowCaster.castShadow(x, y, width, visible, blocking, radius);
            if (start != 0) FrameTrace.add(hit ? FrameTrace.Value.SHADOW_CACHE_HITS : FrameTrace.Value.SHADOW_CASTS, 1);
        } finally {
            FrameTrace.end(FrameTrace.Phase.HOST_SHADOWCAST, start);
        }
    }

    public static boolean[] noVisualFov(int length) {
        Authority authority = CURRENT.get();
        if (authority.noVisualFov == null || authority.noVisualFov.length != length) {
            authority.noVisualFov = new boolean[length];
        }
        return authority.noVisualFov;
    }

    /** Routes vanilla set/clear to the buff owner, even inside another member's turn. */
    public static boolean indicatorChanged(ActionIndicator.Action action, boolean set) {
        Authority authority = CURRENT.get();
        if (authority == null) return false;
        Char owner = action instanceof Buff ? ((Buff) action).target : Dungeon.hero;
        if (!(owner instanceof Hero)) return true;
        Hero hero = (Hero) owner;
        if (set && action != null) authority.indicators.put(hero, action);
        else if (action == null || authority.indicators.get(hero) == action) authority.indicators.remove(hero);
        if (hero == Dungeon.hero) ActionIndicator.action = authority.indicators.get(hero);
        return true;
    }

    /** Bind one member for all synchronous calls, including item and mod callbacks. */
    public Scope route(Member member) {
        if (CURRENT.get() != this) throw new IllegalStateException("Authority scope required");
        Hero hero = Dungeon.hero;
        QuickSlot quickslot = Dungeon.quickslot;
        Char lastTarget = QuickSlotButton.lastTarget;
        Level level = Dungeon.level;
        boolean[] fov = level == null ? null : level.heroFOV;
        boolean[] visited = level == null ? null : level.visited;
        boolean[] mapped = level == null ? null : level.mapped;
        NotesState previousNotes = routedNotes;
        Member previousMember = currentMember;
        routeNotes(member.notes());
        currentMember = member;
        Dungeon.hero = member.hero();
        ActionIndicator.action = indicators.get(Dungeon.hero);
        Dungeon.quickslot = member.quickslot();
        QuickSlotButton.lastTarget = member.lastTarget();
        boolean[] direct = member.directFov();
        if (level != null && direct != null && direct.length == level.length()) {
            level.heroFOV = direct;
            level.visited = member.visited();
            level.mapped = member.mapped();
            Dungeon.hero.fieldOfView = level.heroFOV;
        }
        return () -> {
            currentMember = previousMember;
            member.lastTarget(QuickSlotButton.lastTarget);
            routeNotes(previousNotes);
            if (level != null) {
                level.heroFOV = fov;
                level.visited = visited;
                level.mapped = mapped;
            }
            QuickSlotButton.lastTarget = lastTarget;
            Dungeon.quickslot = quickslot;
            Dungeon.hero = hero;
            ActionIndicator.action = indicators.get(hero);
        };
    }

    public static Hero nearest(Mob mob, boolean visibleOnly) {
        Hero closest = null;
        int bestDistance = Integer.MAX_VALUE;
        for (Member member : members()) {
            Hero hero = member.hero();
            if (hero == null || !hero.isAlive() || !hero.isActive()) continue;
            if (visibleOnly && (hero.invisible > 0 || mob.isCharmedBy(hero)
                    || mob.fieldOfView == null || !mob.fieldOfView[hero.pos])) continue;
            int distance = Dungeon.level.distance(mob.pos, hero.pos);
            if (distance < bestDistance) {
                bestDistance = distance;
                closest = hero;
            }
        }
        return closest;
    }

    public static void bind(Char character) {
        if (character.sprite != null) return;
        CharSprite sprite;
        if (character instanceof Hero) {
            if (Dungeon.hero != character) throw new IllegalStateException("Bind the hero in its member scope");
            sprite = new SimulationHeroSprite();
        } else {
            sprite = character instanceof Goo ? new GooSprite()
                    : character instanceof DM300 ? new SimulationDM300Sprite()
                    : character instanceof Ghoul ? new GhoulSprite()
                    : character instanceof Golem ? new GolemSprite() : new CharSprite();
        }
        sprite.ch = character;
        character.sprite = sprite;
        // Keep synchronous AI branches independent from whether one client happens to see a mob.
        sprite.visible = false;
    }

    // Native pylon transitions cast their sprite even when no player can see the boss.
    private static final class SimulationDM300Sprite extends DM300Sprite {
        @Override public void texture(Object asset) { }
        @Override public void updateChargeState(boolean enraged) { }
        @Override public void charge() { }
    }

    // Retain HeroSprite's type for upstream movement and armor calls without loading
    // a texture, attaching a camera, or waiting for rendering to complete a move.
    private static final class SimulationHeroSprite extends HeroSprite {
        @Override public void texture(Object asset) { }
        @Override public void link(Char character) { ch = character; }
        @Override public void updateArmor() { }
        @Override public void disguise(HeroClass ignored) { }
        @Override public void sprint(float speed) { }
        @Override public void idle() { }
        @Override public void place(int cell) { }
        @Override public void move(int from, int to) {
            RoomEffects.move(ch, from, to);
            ch.onMotionComplete();
        }
        @Override public void jump(int from, int to, float height, float duration, Callback done) {
            RoomEffects.jump(ch, from, to, height, duration);
            if (done != null) done.call();
        }
        @Override public synchronized void read() {
            RoomEffects.read(ch);
            ch.onOperateComplete();
        }
    }

    public static void bind(Heap heap) {
        if (heap.sprite == null) {
            heap.sprite = new ItemSprite();
            heap.sprite.link(heap);
        }
    }
}
