package dev.spdmaker.mp.server;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.Badges;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.GamesInProgress;
import com.shatteredpixel.shatteredpixeldungeon.QuickSlot;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Amok;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.AscensionChallenge;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.SmokeScreen;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Awareness;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Blindness;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Cripple;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Dread;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Frost;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Light;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicalSight;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MindVision;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Paralysis;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.RevealedArea;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Shadows;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Terror;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.TimeStasis;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroAction;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.cleric.PowerOfMany;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.huntress.SpiritHawk;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.DivineSense;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Goo;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mimic;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Blacksmith;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Ghost;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Imp;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Wandmaker;
import com.shatteredpixel.shatteredpixeldungeon.items.Amulet;
import com.shatteredpixel.shatteredpixeldungeon.items.ArcaneResin;
import com.shatteredpixel.shatteredpixeldungeon.items.BrokenSeal;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.EquipableItem;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.KingsCrown;
import com.shatteredpixel.shatteredpixeldungeon.items.LiquidMetal;
import com.shatteredpixel.shatteredpixeldungeon.items.LostBackpack;
import com.shatteredpixel.shatteredpixeldungeon.items.Stylus;
import com.shatteredpixel.shatteredpixeldungeon.items.TengusMask;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClassArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.AlchemistsToolkit;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.EtherealChains;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HolyTome;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.LloydsBeacon;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.MasterThievesArmband;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.TalismanOfForesight;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.TimekeepersHourglass;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.MagicalHolster;
import com.shatteredpixel.shatteredpixeldungeon.items.bombs.Bomb;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.CrystalKey;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.IronKey;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.WornKey;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.EscapeCrystal;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.Pickaxe;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.InventoryScroll;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfEnchantment;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfPassage;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfSirensSong;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.BeaconOfReturning;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.InventorySpell;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.Spell;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.TargetedSpell;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.InventoryStone;
import com.shatteredpixel.shatteredpixeldungeon.items.trinkets.EyeOfNewt;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfRegrowth;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfWarding;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.SpiritBow;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MagesStaff;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MeleeWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.Dart;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.TippedDart;
import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import com.shatteredpixel.shatteredpixeldungeon.levels.CityLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.CavesLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.HallsBossLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.MiningLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.RegularLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.VaultLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.Chasm;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.Room;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.secret.SecretRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.PitRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.SpecialRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.WeakFloorRoom;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.watabou.noosa.Game;
import com.watabou.utils.Bundlable;
import com.watabou.utils.Bundle;
import com.watabou.utils.PathFinder;
import com.watabou.utils.Point;
import com.watabou.utils.Random;
import com.watabou.utils.SparseArray;
import dev.spdmaker.api.Events;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.BuffHooks;
import dev.spdmaker.bridge.ContentBundles;
import dev.spdmaker.bridge.FloorRoutes;
import dev.spdmaker.bridge.FloorTransition;
import dev.spdmaker.bridge.FrameTrace;
import dev.spdmaker.bridge.GameEvents;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.bridge.ItemRoomConfirmations;
import dev.spdmaker.bridge.ModDataComponent;
import dev.spdmaker.bridge.RegisteredLevel;
import dev.spdmaker.bridge.RoomActionIndicator;
import dev.spdmaker.bridge.RoomAscension;
import dev.spdmaker.bridge.RoomAlchemy;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RoomPrompts;
import dev.spdmaker.bridge.RoomVault;
import dev.spdmaker.bridge.RoomVisuals;
import dev.spdmaker.mp.protocol.Wire;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;

/** In-memory co-op dungeon. All methods belong to the dedicated world thread. */
public final class DungeonWorld implements AutoCloseable {
    public enum CombatMode { FLOW, SYNC }

    private static final int MAX_ACTS_PER_RESOLUTION = 8192;
    private static final long AUTO_STEP_INTERVAL = TimeUnit.MILLISECONDS.toNanos(100);
    private static final long COMBAT_IDLE_NANOS = TimeUnit.SECONDS.toNanos(8);
    private static final int COMBAT_BUBBLE_RANGE = 8;
    private static final float MAX_COMBO_CREDIT = 1.0f;
    private static final int REVIVAL_TURNS = 10;
    private static final float REVIVAL_HP_RATIO = 0.25f;
    private static final float REVIVAL_CRIPPLE_TURNS = 10f;
    private static final float REVIVAL_PARALYSIS_TURNS = 5f;
    private static final Comparator<Actor> TURN_ORDER = Comparator
            .comparingDouble((Actor actor) -> access(actor).authorityTime())
            .thenComparingInt(actor -> -access(actor).authorityPriority())
            .thenComparingInt(Actor::id);

    public static final class Seat {
        public final int id;
        public String name;
        public final int heroClass, color;

        public Seat(int id, String name, int heroClass) {
            this(id, name, heroClass, Math.floorMod(id - 1, Wire.MAX_PLAYERS));
        }

        Seat(int id, String name, int heroClass, int color) {
            this.id = id;
            this.name = name;
            this.heroClass = heroClass;
            this.color = color;
        }
    }

    private static final class Fog {
        final boolean[] fov, direct, visited, mapped;
        final byte[] remembered;
        final WorldMirror.Statics statics = new WorldMirror.Statics();
        final WorldMirror.Metadata metadata = new WorldMirror.Metadata();

        Fog(Level level) {
            fov = new boolean[level.length()];
            direct = new boolean[level.length()];
            visited = new boolean[level.length()];
            mapped = level.mapped.clone();
            remembered = new byte[level.length()];
            Arrays.fill(remembered, (byte) 255);
        }

        void rememberTerrain(Level level, boolean refreshedSight) {
            for (int cell = 0; cell < remembered.length; cell++) {
                if (fov[cell] && (refreshedSight || !visited[cell])) {
                    visited[cell] = true;
                    remembered[cell] = (byte) WorldMirror.revealedTerrain(level.map[cell]);
                } else if (visited[cell] || mapped[cell]) {
                    if (remembered[cell] == (byte) 255) {
                        remembered[cell] = (byte) WorldMirror.revealedTerrain(level.map[cell]);
                    }
                } else if (remembered[cell] != (byte) 255) {
                    // Native effects such as WarpingTrap can erase a seat's exploration.
                    remembered[cell] = (byte) 255;
                }
            }
        }
    }

    static final class Player implements Authority.Member {
        final Seat seat;
        QuickSlot quickslot = new QuickSlot();
        Hero hero;
        LevelWorldContext floor;
        Fog fog;
        String arrival = "NONE";
        final Authority.NotesState notes;
        final Map<LevelWorldContext, Fog> memories;
        Char target;
        int highestAscent;
        final IdentityHashMap<Item, Integer> ids = new IdentityHashMap<>();
        final IdentityHashMap<Item, Boolean> seenItems = new IdentityHashMap<>();
        int nextItem = 1;
        final WorldMirror.PlayerSections sections = new WorldMirror.PlayerSections();
        int[] mirrorItemIds = new int[0];
        int[] itemIdScratch = new int[32];
        PendingPrompt prompt;
        long giftGeneration;
        AutoAction automatic;
        Wire.Action queuedStep;
        Grave grave;
        long lastActionAt;
        long combatEnteredAt;
        float comboCredit = MAX_COMBO_CREDIT;

        Player(Seat seat, boolean split) {
            this.seat = seat;
            notes = split ? new Authority.NotesState() : null;
            memories = new IdentityHashMap<>();
        }
        @Override public Hero hero() { return hero; }
        @Override public QuickSlot quickslot() { return quickslot; }
        @Override public boolean[] fov() { return fog == null ? null : fog.fov; }
        @Override public boolean[] directFov() { return fog == null ? null : fog.direct; }
        @Override public boolean[] visited() { return fog == null ? null : fog.visited; }
        @Override public boolean[] mapped() { return fog == null ? null : fog.mapped; }
        @Override public Authority.NotesState notes() { return notes; }
        @Override public Char lastTarget() { return target; }
        @Override public void lastTarget(Char target) { this.target = target; }
        boolean alive() { return hero != null && hero.isAlive(); }
    }

    private static final class Grave {
        final Player owner;
        final int cell;

        Grave(Player owner) {
            this(owner, owner.hero.pos);
        }

        Grave(Player owner, int cell) {
            this.owner = owner;
            this.cell = cell;
        }
    }

    enum WalkPace { CLOCK, REPLAYING, LANDED }

    private static final class AutoAction {
        final HeroAction cellAction;
        final int target;
        final Heap heap;
        final Heap.Type heapType;
        final Item heapItem;
        final int terrain;
        final Grave grave;
        final Player follow;
        final boolean gotoCell;
        int turnsLeft;
        long nextStepAt;
        int interrupts, pos, hp;

        AutoAction(HeroAction cellAction, int target, Heap heap, int terrain) {
            this.cellAction = cellAction;
            this.target = target;
            this.heap = heap;
            this.heapType = heap == null ? null : heap.type;
            this.heapItem = heap == null || cellAction instanceof HeroAction.OpenChest ? null : heap.peek();
            this.terrain = terrain;
            this.grave = null;
            this.follow = null;
            this.gotoCell = false;
        }

        AutoAction(int gotoTarget) {
            this.cellAction = new HeroAction.Move(gotoTarget);
            this.target = gotoTarget;
            this.heap = null;
            this.heapType = null;
            this.heapItem = null;
            this.terrain = 0;
            this.grave = null;
            this.follow = null;
            this.gotoCell = true;
        }

        AutoAction(Grave grave, boolean approach) {
            this.cellAction = null;
            this.target = approach ? grave.cell : grave.owner.seat.id;
            this.heap = null;
            this.heapType = null;
            this.heapItem = null;
            this.terrain = 0;
            this.grave = grave;
            this.follow = null;
            this.gotoCell = false;
            this.turnsLeft = approach ? -1 : REVIVAL_TURNS;
        }

        AutoAction(Player follow) {
            this.cellAction = null;
            this.target = follow.hero.pos;
            this.heap = null;
            this.heapType = null;
            this.heapItem = null;
            this.terrain = 0;
            this.grave = null;
            this.follow = follow;
            this.gotoCell = false;
        }

        boolean approachingGrave() { return grave != null && turnsLeft < 0; }
        boolean following() { return follow != null; }
        boolean walking() { return cellAction != null || approachingGrave() || following() || gotoCell; }
    }

    private static final class PendingPrompt {
        final int id;
        final long openedAt = System.nanoTime();
        final LevelWorldContext floor;
        final RoomPrompts.Request action;
        final BooleanSupplier stillValid;
        boolean collectiveTravel;
        int openerId;

        PendingPrompt(int id, LevelWorldContext floor, RoomPrompts.Request action) {
            this(id, floor, action, null);
        }

        PendingPrompt(int id, LevelWorldContext floor, RoomPrompts.Request action, BooleanSupplier stillValid) {
            this.id = id;
            this.floor = floor;
            this.action = action;
            this.stillValid = stillValid;
        }
    }

    private static final class PartyTravel {
        final Player lead;
        final List<Player> travelers;
        final Authority.Travel kind;
        final int depth, branch, cell;
        final boolean intoPit;

        PartyTravel(Player lead, List<Player> travelers, Authority.Travel kind, int depth, int branch, int cell, boolean intoPit) {
            this.lead = lead;
            this.travelers = travelers;
            this.kind = kind;
            this.depth = depth;
            this.branch = branch;
            this.cell = cell;
            this.intoPit = intoPit;
        }
    }

    private static final class VaultEscape {
        final Player lead;
        final LevelTransition stairs;
        final EscapeCrystal crystal;
        final Item reward;
        final int score;

        VaultEscape(Player lead, LevelTransition stairs, EscapeCrystal crystal, Item reward, int score) {
            this.lead = lead;
            this.stairs = stairs;
            this.crystal = crystal;
            this.reward = reward;
            this.score = score;
        }
    }

    private final LinkedHashMap<Integer, Player> players = new LinkedHashMap<>();
    private final Authority authority;
    private final Wire.Mode mode;
    private final CombatMode combatMode;
    private final IntPredicate online;
    private final Map<Long, LevelWorldContext> floors = new LinkedHashMap<>();
    private final Map<Player, LevelTransition> transitions = new LinkedHashMap<>();
    private final Map<LevelWorldContext, PartyTravel> partyTravel = new LinkedHashMap<>();
    private final Map<LevelWorldContext, VaultEscape> vaultEscapes = new LinkedHashMap<>();
    private final Map<Player, LevelTransition> confirmedVaultEntries = new IdentityHashMap<>();
    private final Map<Player, LevelTransition> confirmedAscensions = new IdentityHashMap<>();
    private final Map<Integer, String> rejectedTransitions = new LinkedHashMap<>();
    private final Map<Integer, String> rejectedActions = new LinkedHashMap<>();
    private int nextPrompt;
    private Authority.ActorAccess scheduler;
    private LevelWorldContext activeFloor;
    private Set<Integer> activeMovedIntoCells;
    private final ArrayDeque<String> notices = new ArrayDeque<>();
    private boolean closed;
    private boolean partyLost;
    private boolean partyWon;
    private Player finishRequested;

    public DungeonWorld(List<Seat> seats, long seed, Wire.Mode mode) {
        this(seats, seed, mode, CombatMode.SYNC, ignored -> true);
    }

    public DungeonWorld(List<Seat> seats, long seed, Wire.Mode mode, CombatMode combatMode) {
        this(seats, seed, mode, combatMode, ignored -> true);
    }

    DungeonWorld(List<Seat> seats, long seed, Wire.Mode mode, IntPredicate online) {
        this(seats, seed, mode, CombatMode.SYNC, online);
    }

    DungeonWorld(List<Seat> seats, long seed, Wire.Mode mode, CombatMode combatMode, IntPredicate online) {
        this.online = online;
        this.mode = java.util.Objects.requireNonNull(mode);
        this.combatMode = java.util.Objects.requireNonNull(combatMode);
        if (seats == null || seats.isEmpty() || seats.size() > Wire.MAX_PLAYERS) {
            throw new IllegalArgumentException("Expected one to four seats");
        }
        for (Seat seat : seats) {
            if (seat == null || seat.id <= 0 || HeroArchetypes.roomClass(seat.heroClass) == null
                    || seat.name == null || seat.name.isEmpty()
                    || players.putIfAbsent(seat.id, new Player(seat, mode == Wire.Mode.SPLIT)) != null) {
                throw new IllegalArgumentException("Invalid seat");
            }
        }
        authority = Authority.acquire(players.values(), seats.size());
        try (Authority.Scope ignored = authority.enter()) {
            Player first = firstLivingOrSeat();
            Dungeon.seed = seed;
            Dungeon.daily = Dungeon.dailyReplay = false;
            Dungeon.customSeedText = "";
            GamesInProgress.selectedClass = HeroArchetypes.roomClass(first.seat.heroClass);
            Dungeon.quickslot = first.quickslot;
            Dungeon.init();
            // Dungeon.init resets the generator stack after its seeded initialization.
            Random.pushGenerator(seed);
            first.hero = Dungeon.hero;
            scheduler = access(first.hero);
            Authority.bind(first.hero);
            for (Player player : players.values()) {
                if (player == first) continue;
                player.hero = new Hero();
                try (Authority.Scope member = authority.route(player)) {
                    Authority.bind(player.hero);
                    player.hero.live();
                    HeroArchetypes.roomClass(player.seat.heroClass).initHero(player.hero);
                    GameEvents.dungeonReady(false, ModDataComponent.dungeon());
                }
            }
            startFloor(first, 1);
        } catch (RuntimeException | Error failure) {
            try {
                close();
            } catch (RuntimeException | Error cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    private DungeonWorld(Bundle bundle, Wire.Mode mode, CombatMode combatMode, IntPredicate online) throws IOException {
        this.online = online;
        this.mode = java.util.Objects.requireNonNull(mode);
        this.combatMode = java.util.Objects.requireNonNull(combatMode);
        if (bundle == null || bundle.isNull()) throw new IOException("Missing saved world bundle");
        int playerCount = bundle.getInt("playerCount");
        if (playerCount < 1 || playerCount > Wire.MAX_PLAYERS) {
            throw new IOException("Invalid saved party size: " + playerCount);
        }
        Bundle[] playerBundles = new Bundle[playerCount];
        for (int i = 0; i < playerCount; i++) {
            Bundle pb = bundle.getBundle("player_" + i);
            if (pb == null || pb.isNull()) throw new IOException("Missing saved player " + i);
            int seatId = pb.getInt("seatId");
            String seatName = pb.getString("seatName");
            int heroClass = pb.getInt("heroClass");
            int color = Math.max(0, Math.min(Wire.MAX_PLAYERS - 1, pb.getInt("color")));
            if (seatId <= 0 || seatName == null || seatName.isEmpty() || HeroArchetypes.roomClass(heroClass) == null) {
                throw new IOException("Invalid saved hero seat");
            }
            Seat seat = new Seat(seatId, seatName, heroClass, color);
            if (players.putIfAbsent(seat.id, new Player(seat, mode == Wire.Mode.SPLIT)) != null) {
                throw new IOException("Duplicate saved seat ID: " + seat.id);
            }
            playerBundles[i] = pb;
        }
        authority = Authority.acquire(players.values(), players.size());
        try (Authority.Scope ignored = authority.enter()) {
            Dungeon.initialVersion = bundle.getInt("initialVersion");
            Dungeon.version = bundle.getInt("version");
            Dungeon.seed = bundle.getLong("seed");
            Dungeon.customSeedText = bundle.getString("customSeedText");
            Dungeon.daily = bundle.getBoolean("daily");
            Dungeon.dailyReplay = bundle.getBoolean("dailyReplay");
            Dungeon.challenges = bundle.getInt("challenges");
            Dungeon.gold = bundle.getInt("gold");
            Dungeon.energy = bundle.getInt("energy");
            Dungeon.level = null;
            Dungeon.depth = -1;

            Actor.clear();
            int savedNextId = Math.max(1, bundle.getInt("nextActorId"));
            restoreActorNextId(savedNextId);
            scheduler = access(new Hero());

            Scroll.restore(bundle);
            Potion.restore(bundle);
            Ring.restore(bundle);

            Dungeon.LimitedDrops.restore(bundle.getBundle("limdrops"));

            Dungeon.chapters = new HashSet<>();
            int[] chapters = bundle.getIntArray("chapters");
            if (chapters != null) for (int id : chapters) Dungeon.chapters.add(id);

            Bundle quests = bundle.getBundle("quests");
            if (quests != null && !quests.isNull()) {
                Ghost.Quest.restoreFromBundle(quests);
                Wandmaker.Quest.restoreFromBundle(quests);
                Blacksmith.Quest.restoreFromBundle(quests);
                Imp.Quest.restoreFromBundle(quests);
            } else {
                Ghost.Quest.reset();
                Wandmaker.Quest.reset();
                Blacksmith.Quest.reset();
                Imp.Quest.reset();
            }

            SpecialRoom.restoreRoomsFromBundle(bundle);
            SecretRoom.restoreRoomsFromBundle(bundle);

            Dungeon.generatedLevels.clear();
            int[] gen = bundle.getIntArray("generatedLevels");
            if (gen != null) for (int d : gen) Dungeon.generatedLevels.add(d);

            Dungeon.droppedItems = new SparseArray<>();
            for (int d = 1; d <= 26; d++) {
                String key = "dropped_" + d;
                if (!bundle.contains(key)) continue;
                ArrayList<Item> items = new ArrayList<>();
                for (Bundlable item : bundle.getCollection(key)) {
                    if (item instanceof Item) items.add((Item) item);
                }
                if (!items.isEmpty()) Dungeon.droppedItems.put(d, items);
            }

            Bundle badges = bundle.getBundle("badges");
            if (badges != null && !badges.isNull()) Badges.loadLocal(badges);
            else Badges.reset();

            Notes.restoreFromBundle(bundle);
            Statistics.restoreFromBundle(bundle);
            Generator.restoreFromBundle(bundle);
            ModDataComponent modData = ModDataComponent.beginDungeon();
            modData.restore(bundle);

            partyWon = bundle.getBoolean("partyWon");
            partyLost = bundle.getBoolean("partyLost");

            int floorCount = bundle.getInt("floorCount");
            if (floorCount < 1) throw new IOException("No saved dungeon floors");
            Map<LevelWorldContext, Float> floorNows = new IdentityHashMap<>();
            Map<LevelWorldContext, Integer> floorBossIds = new IdentityHashMap<>();
            Map<LevelWorldContext, Boolean> floorBossBleeds = new IdentityHashMap<>();
            for (int i = 0; i < floorCount; i++) {
                Bundle fb = bundle.getBundle("floor_" + i);
                if (fb == null || fb.isNull()) throw new IOException("Missing saved floor " + i);
                int depth = fb.getInt("depth");
                int branch = fb.getInt("branch");
                long cosmeticSeed = fb.getLong("cosmeticSeed");
                LevelWorldContext ctx = new LevelWorldContext(depth, branch, Dungeon.seed, cosmeticSeed);
                ctx.restoreFloorScalars(fb.getInt("gold"), fb.getInt("energy"),
                        fb.contains("mobsToChampion") ? fb.getFloat("mobsToChampion") : 1f,
                        fb.getBoolean("ascentPrepared"));
                long key = ((long) branch << 32) | (depth & 0xffffffffL);
                floors.put(key, ctx);
                try (Authority.Scope mounted = mount(ctx)) {
                    Actor.clear();
                    Level level = (Level) fb.get("level");
                    if (level == null) throw new IOException("Corrupted saved floor " + depth + ":" + branch);
                    ctx.level = Dungeon.level = level;
                    PathFinder.setMapSize(level.width(), level.height());
                    List<Mob> mobs = new ArrayList<>(level.mobs);
                    mobs.sort(Comparator.comparingInt(mob -> mob.pos));
                    for (Mob mob : mobs) {
                        Authority.bind(mob);
                        Actor.add(mob);
                        if (mob instanceof Goo) ctx.goo = (Goo) mob;
                    }
                    for (Blob blob : level.blobs.values()) Actor.add(blob);
                    for (Heap heap : level.heaps.valueList()) Authority.bind(heap);
                    level.addRespawner();
                    GameEvents.levelReady(level, true);
                }
                floorNows.put(ctx, fb.getFloat("actorNow"));
                floorBossIds.put(ctx, fb.getInt("bossId"));
                floorBossBleeds.put(ctx, fb.getBoolean("bossBleeding"));
            }

            Map<Player, Integer> targetIds = new IdentityHashMap<>();
            int idx = 0;
            for (Player player : players.values()) {
                Bundle pb = playerBundles[idx++];
                int fDepth = pb.getInt("floorDepth");
                int fBranch = pb.getInt("floorBranch");
                LevelWorldContext playerFloor = floors.get(((long) fBranch << 32) | (fDepth & 0xffffffffL));
                if (playerFloor == null || playerFloor.level == null) {
                    throw new IOException("Missing floor for saved hero " + player.seat.name);
                }
                try (Authority.Scope mounted = mount(playerFloor); Authority.Scope member = authority.route(player)) {
                    GamesInProgress.selectedClass = HeroArchetypes.roomClass(player.seat.heroClass);
                    player.quickslot.reset();
                    player.quickslot.restorePlaceholders(pb);
                    Hero hero = (Hero) pb.get("hero");
                    if (hero == null) throw new IOException("Corrupted saved hero " + player.seat.name);
                    hero.curAction = hero.lastAction = null;
                    hero.resting = false;
                    player.hero = hero;
                    Dungeon.hero = hero;
                    if (idx == 1) scheduler = access(hero);
                    Authority.bind(hero);
                    if (player.notes != null && pb.contains("notes")) {
                        Notes.restoreFromBundle(pb.getBundle("notes"));
                    }
                    String arrival = pb.getString("arrival");
                    player.arrival = arrival == null || arrival.isEmpty() ? "NONE" : arrival;
                    player.highestAscent = pb.getInt("highestAscent");
                    int memCount = pb.getInt("memoryCount");
                    for (int m = 0; m < memCount; m++) {
                        Bundle mb = pb.getBundle("mem_" + m);
                        if (mb == null || mb.isNull()) continue;
                        LevelWorldContext memFloor = floors.get(((long) mb.getInt("branch") << 32)
                                | (mb.getInt("depth") & 0xffffffffL));
                        if (memFloor == null || memFloor.level == null) continue;
                        Fog fog = new Fog(memFloor.level);
                        boolean[] visited = mb.getBooleanArray("visited");
                        boolean[] mapped = mb.getBooleanArray("mapped");
                        int[] remembered = mb.getIntArray("remembered");
                        if (visited != null && visited.length == fog.visited.length) {
                            System.arraycopy(visited, 0, fog.visited, 0, visited.length);
                        }
                        if (mapped != null && mapped.length == fog.mapped.length) {
                            System.arraycopy(mapped, 0, fog.mapped, 0, mapped.length);
                        }
                        if (remembered != null && remembered.length == fog.remembered.length) {
                            for (int c = 0; c < remembered.length; c++) fog.remembered[c] = (byte) (remembered[c] & 0xFF);
                        }
                        player.memories.put(memFloor, fog);
                    }
                    player.floor = playerFloor;
                    player.fog = player.memories.computeIfAbsent(playerFloor, unused -> new Fog(playerFloor.level));
                    playerFloor.members.add(player);
                    playerFloor.rosterChanged = true;
                    hero.fieldOfView = player.directFov();
                    hero.viewDistance = hero.buff(Light.class) == null
                            ? playerFloor.level.viewDistance : Math.max(Light.DISTANCE, playerFloor.level.viewDistance);
                    if (player.alive()) {
                        Actor.add(hero);
                    } else {
                        int graveCell = pb.contains("graveCell") ? pb.getInt("graveCell") : hero.pos;
                        if (graveCell >= 0 && graveCell < playerFloor.level.length()) {
                            player.grave = new Grave(player, graveCell);
                        }
                    }
                    int targetId = pb.getInt("targetId");
                    if (targetId > 0) targetIds.put(player, targetId);
                    GameEvents.dungeonReady(true, modData);
                }
            }

            for (LevelWorldContext ctx : floors.values()) {
                if (ctx.level == null) continue;
                try (Authority.Scope mounted = mount(ctx)) {
                    for (Mob mob : ctx.level.mobs) mob.restoreEnemy();
                    for (Player member : ctx.members) {
                        Integer tid = targetIds.get(member);
                        if (tid != null) {
                            Actor found = Actor.findById(tid);
                            if (found instanceof Char) member.target = (Char) found;
                        }
                    }
                    int bossId = floorBossIds.getOrDefault(ctx, 0);
                    if (bossId > 0) {
                        Actor found = Actor.findById(bossId);
                        if (found instanceof Mob) {
                            Authority.boss((Mob) found);
                            Authority.bossBleeding(floorBossBleeds.getOrDefault(ctx, false));
                        }
                    }
                    scheduler.authoritySetNow(floorNows.getOrDefault(ctx, 0f));
                    if (scheduler.authorityNextId() < savedNextId) restoreActorNextId(savedNextId);
                    if (!ctx.members.isEmpty()) refreshVision(ctx);
                }
            }
            Player first = firstLivingOrSeat();
            Dungeon.hero = first.hero;
            Dungeon.quickslot = first.quickslot;
            if (scheduler.authorityNextId() < savedNextId) restoreActorNextId(savedNextId);
        } catch (IOException | RuntimeException | Error failure) {
            try {
                close();
            } catch (RuntimeException | Error cleanup) {
                failure.addSuppressed(cleanup);
            }
            if (failure instanceof IOException) throw (IOException) failure;
            if (failure instanceof RuntimeException) throw new IOException("Could not restore multiplayer save", failure);
            throw (Error) failure;
        }
    }

    static DungeonWorld loadFromBundle(Bundle bundle, Wire.Mode mode, CombatMode combatMode, IntPredicate online)
            throws IOException {
        return new DungeonWorld(bundle, mode, combatMode, online);
    }

    Bundle saveToBundle() {
        if (closed) throw new IllegalStateException("World is closed");
        try (Authority.Scope world = authority.enter()) {
            Bundle bundle = new Bundle();
            bundle.put("initialVersion", Dungeon.initialVersion);
            bundle.put("version", Game.versionCode);
            bundle.put("seed", Dungeon.seed);
            bundle.put("customSeedText", Dungeon.customSeedText == null ? "" : Dungeon.customSeedText);
            bundle.put("daily", Dungeon.daily);
            bundle.put("dailyReplay", Dungeon.dailyReplay);
            bundle.put("challenges", Dungeon.challenges);
            bundle.put("gold", Dungeon.gold);
            bundle.put("energy", Dungeon.energy);
            bundle.put("nextActorId", scheduler.authorityNextId());
            bundle.put("partyWon", partyWon);
            bundle.put("partyLost", partyLost);

            for (int d : Dungeon.droppedItems.keyArray()) {
                bundle.put("dropped_" + d, Dungeon.droppedItems.get(d));
            }
            Bundle limDrops = new Bundle();
            Dungeon.LimitedDrops.store(limDrops);
            bundle.put("limdrops", limDrops);

            int[] chapters = new int[Dungeon.chapters.size()];
            int ci = 0;
            for (Integer id : Dungeon.chapters) chapters[ci++] = id;
            bundle.put("chapters", chapters);

            Bundle quests = new Bundle();
            Ghost.Quest.storeInBundle(quests);
            Wandmaker.Quest.storeInBundle(quests);
            Blacksmith.Quest.storeInBundle(quests);
            Imp.Quest.storeInBundle(quests);
            bundle.put("quests", quests);

            SpecialRoom.storeRoomsInBundle(bundle);
            SecretRoom.storeRoomsInBundle(bundle);
            Statistics.storeInBundle(bundle);
            Notes.storeInBundle(bundle);
            Generator.storeInBundle(bundle);

            int[] gen = new int[Dungeon.generatedLevels.size()];
            for (int i = 0; i < Dungeon.generatedLevels.size(); i++) gen[i] = Dungeon.generatedLevels.get(i);
            bundle.put("generatedLevels", gen);

            Scroll.save(bundle);
            Potion.save(bundle);
            Ring.save(bundle);

            Bundle badges = new Bundle();
            Badges.saveLocal(badges);
            bundle.put("badges", badges);

            ModDataComponent modData = ModDataComponent.dungeon();
            if (modData != null) modData.store(bundle);

            int floorIndex = 0;
            for (LevelWorldContext ctx : floors.values()) {
                if (ctx.level == null) continue;
                Bundle fb = new Bundle();
                try (Authority.Scope mounted = mount(ctx)) {
                    fb.put("depth", ctx.depth);
                    fb.put("branch", ctx.branch);
                    fb.put("cosmeticSeed", ctx.cosmeticSeed);
                    fb.put("ascentPrepared", ctx.ascentPrepared);
                    boolean localCurrency = mode == Wire.Mode.SPLIT || ctx.level instanceof VaultLevel;
                    fb.put("gold", localCurrency ? Dungeon.gold : ctx.gold());
                    fb.put("energy", localCurrency ? Dungeon.energy : ctx.energy());
                    fb.put("mobsToChampion", Dungeon.mobsToChampion);
                    fb.put("actorNow", Actor.now());
                    fb.put("level", ctx.level);
                    Mob boss = Authority.assignedBoss();
                    fb.put("bossId", boss == null ? 0 : boss.id());
                    fb.put("bossBleeding", boss != null && Authority.bossBleeding());
                }
                bundle.put("floor_" + floorIndex++, fb);
            }
            bundle.put("floorCount", floorIndex);

            int playerIndex = 0;
            for (Player player : players.values()) {
                Bundle pb = new Bundle();
                pb.put("seatId", player.seat.id);
                pb.put("seatName", player.seat.name);
                pb.put("heroClass", player.seat.heroClass);
                pb.put("color", player.seat.color);
                pb.put("floorDepth", player.floor == null ? 1 : player.floor.depth);
                pb.put("floorBranch", player.floor == null ? 0 : player.floor.branch);
                pb.put("arrival", player.arrival == null ? "NONE" : player.arrival);
                pb.put("highestAscent", player.highestAscent);
                pb.put("graveCell", player.grave == null ? -1 : player.grave.cell);
                pb.put("targetId", player.target == null ? 0 : player.target.id());
                try (Authority.Scope mounted = mount(player.floor); Authority.Scope member = authority.route(player)) {
                    player.quickslot.storePlaceholders(pb);
                    pb.put("hero", player.hero);
                    if (player.notes != null) {
                        Bundle notesBundle = new Bundle();
                        Notes.storeInBundle(notesBundle);
                        pb.put("notes", notesBundle);
                    }
                }
                int memIndex = 0;
                for (Map.Entry<LevelWorldContext, Fog> entry : player.memories.entrySet()) {
                    LevelWorldContext memFloor = entry.getKey();
                    if (memFloor == null || memFloor.level == null) continue;
                    Fog fog = entry.getValue();
                    Bundle mb = new Bundle();
                    mb.put("depth", memFloor.depth);
                    mb.put("branch", memFloor.branch);
                    mb.put("visited", fog.visited);
                    mb.put("mapped", fog.mapped);
                    int[] remembered = new int[fog.remembered.length];
                    for (int c = 0; c < fog.remembered.length; c++) remembered[c] = fog.remembered[c] & 0xFF;
                    mb.put("remembered", remembered);
                    pb.put("mem_" + memIndex++, mb);
                }
                pb.put("memoryCount", memIndex);
                bundle.put("player_" + playerIndex++, pb);
            }
            bundle.put("playerCount", playerIndex);
            return bundle;
        }
    }

    private static void restoreActorNextId(int nextId) {
        Bundle b = new Bundle();
        b.put("nextid", Math.max(1, nextId));
        Actor.restoreNextID(b);
    }

    int maxDepth() {
        int max = 1;
        for (Player player : players.values()) {
            if (player.floor != null) max = Math.max(max, player.floor.depth);
        }
        return max;
    }

    List<Wire.VacantSeat> allSeatSummaries() {
        List<Wire.VacantSeat> result = new ArrayList<>(players.size());
        for (Player player : players.values()) {
            Wire.VacantSeat seat = vacantSeat(player.seat.id);
            if (seat != null) result.add(seat);
        }
        return result;
    }

    Authority.Scope batch() { return authority.batch(); }

    void suspendBatch() { authority.suspendBatch(); }

    public boolean alive(int seat) {
        Player player = players.get(seat);
        return !closed && player != null && player.alive();
    }

    Wire.VacantSeat vacantSeat(int seat) {
        Player player = players.get(seat);
        if (closed || player == null || player.hero == null) return null;
        Hero hero = player.hero;
        int hp = Math.max(0, hero.HP);
        int depth = player.floor == null ? 1 : Math.max(1, player.floor.depth);
        int branch = player.floor == null ? 0 : Math.max(0, player.floor.branch);
        return new Wire.VacantSeat(player.seat.id, wireName(player.seat.name), player.seat.heroClass,
                Math.max(0, Math.min(6, hero.tier())), Math.max(0, Math.min(30, hero.lvl)),
                hp, Math.max(hp, hero.HT), depth, branch, player.seat.color, player.alive());
    }

    void renameSeat(int seat, String name) {
        Player player = players.get(seat);
        if (!closed && player != null && name != null && !name.isEmpty()) player.seat.name = name;
    }

    boolean incapacitated(int seat) {
        Player player = players.get(seat);
        return player != null && player.alive() && incapacitated(player);
    }

    private static boolean incapacitated(Player player) {
        // The same branch Hero.act uses for paralysis, sleep, frost and time stasis.
        return player.hero.paralysed > 0;
    }

    boolean finished() { return partyWon || partyLost; }
    boolean defeated() { return partyLost; }

    LevelWorldContext currentFloor(int seat) {
        Player player = players.get(seat);
        return player == null ? null : player.floor;
    }

    boolean seesCell(int seat, LevelWorldContext floor, int cell) {
        Player player = players.get(seat);
        if (player == null || player.floor != floor) return false;
        boolean[] visible = player.fov();
        return visible != null && cell >= 0 && cell < visible.length && visible[cell];
    }

    int depth(LevelWorldContext floor) { return floor.depth; }
    int branch(LevelWorldContext floor) { return floor.branch; }

    public boolean combat(LevelWorldContext floor) {
        if (closed || partyLost || partyWon) return false;
        try (Authority.Scope world = authority.enter(); Authority.Scope mounted = mount(floor)) {
            return inCombat();
        }
    }

    private boolean inCombat() {
        for (Mob mob : Dungeon.level.mobs) {
            if (!mob.isAlive() || mob.alignment != Char.Alignment.ENEMY || mob.state == mob.PASSIVE) continue;
            for (Player player : floorMembers()) {
                if (player.alive() && (player.fov()[mob.pos] && mob.invisible <= 0
                        || mob.state == mob.HUNTING && ((Authority.MobAccess) mob).authorityEnemySeen() && mob.fieldOfView != null
                        && mob.fieldOfView[player.hero.pos] && player.hero.invisible <= 0)) return true;
            }
        }
        return false;
    }

    public String validate(int seat, Wire.Action action) {
        Player player = players.get(seat);
        if (finished() || !alive(seat)) return "You cannot act";
        try (Authority.Scope world = authority.enter(); Authority.Scope mounted = mount(player.floor);
             Authority.Scope member = authority.route(player)) {
            return validate(player, action);
        }
    }

    /** True for UI-only selector/prompt open or cancel actions that never consume a game turn. */
    boolean isInstantAction(int seat, Wire.Action action) {
        if (action == null || action.command == null || finished() || !alive(seat)) return false;
        Player player = players.get(seat);
        if (player == null || player.floor == null || player.queuedStep == action) return false;
        try (Authority.Scope world = authority.enter(); Authority.Scope mounted = mount(player.floor);
             Authority.Scope member = authority.route(player)) {
            if (action.depth != Dungeon.depth || action.branch != Dungeon.branch) return false;
            switch (action.command) {
                case PROMPT_RESPONSE:
                    if (!matchesPrompt(player, action)) return false;
                    RoomPrompts.Request request = player.prompt.action;
                    if (action.target == 0) return request.cancelsWithoutTurn();
                    if (request.isInstantChoice(action.target)) return true;
                    if (request.isNoOpZap(player.hero, action.target - 1)) return true;
                    if (request.kind == RoomPrompts.Kind.UPGRADE && action.target == 2) return true;
                    if (request.kind == RoomPrompts.Kind.GIFT_QUANTITY) return true;
                    if (request.kind == RoomPrompts.Kind.ITEM && request.title != null
                            && request.title.startsWith("Choose an item to give to ")) return true;
                    return request.kind == RoomPrompts.Kind.ITEM && request.upgradesWithConfirm();
                case OFFER_GIFT:
                    return promptId(seat) == 0 && player.hero.paralysed <= 0;
                case REVIVE:
                    return promptId(seat) == 0 && player.hero.paralysed <= 0 && !player.hero.rooted;
                case NATIVE_CELL:
                    if (promptId(seat) != 0 || player.hero.paralysed > 0 || player.hero.rooted) return false;
                    Grave grave = graveAt(player, action.target);
                    return grave != null && atGrave(player, grave);
                case ITEM_ACTION:
                    if (player.hero.paralysed > 0) return false;
                    Item owned = item(player, action.target);
                    if (promptId(seat) != 0 && !(player.prompt.action.replaceableAim()
                            && NativePlay.opensItemAim(owned, action.token))) return false;
                    return owned != null && isInstantItemAction(player.hero, owned, offeredAction(player, action, owned));
                case ACTIVATE_SKILL:
                    if (promptId(seat) != 0 || player.hero.paralysed > 0) return false;
                    return action.target > 0 && RoomActionIndicator.isInstantActivation(action.target);
                case CANCEL:
                    return action.target == 0;
                default:
                    return false;
            }
        }
    }

    String executeInstantAction(int seat, Wire.Action action, long now) {
        Player player = players.get(seat);
        if (finished() || !alive(seat)) return "You cannot act";
        try (Authority.Scope world = authority.enter(); Authority.Scope mounted = mount(player.floor);
             Authority.Scope travel = authority.travelWith(this::requestTravel);
             Authority.Scope transit = authority.transitWith(this::requestTransit);
             Authority.Scope escape = RoomVault.captureEscape(this::requestVaultEscape)) {
            stopAutomaticAction(player);
            // authorityBegin mounts the acting hero's time. A selector change isn't a
            // scheduler step: another seat may currently be ahead of (or behind) it.
            float floorTime = Actor.now();
            try {
                semanticTurn(player, action, null, now);
            } finally {
                scheduler.authoritySetNow(floorTime);
            }
            refreshVisionIfNeeded(player.floor, true);
            updateNotices();
            return rejectedActions.remove(seat);
        }
    }

    private static boolean isInstantItemAction(Hero hero, Item item, String token) {
        if (token == null) return false;
        if (NativePlay.opensItemAim(item, token)) return true;
        if (MagesStaff.AC_IMBUE.equals(token) && item instanceof MagesStaff) return true;
        if (LloydsBeacon.AC_ZAP.equals(token) && item instanceof LloydsBeacon) return true;
        if (SpiritBow.AC_SHOOT.equals(token) && item instanceof SpiritBow) return true;
        if (Potion.AC_CHOOSE.equals(token) && item instanceof Potion) return true;
        if (Scroll.AC_READ.equals(token)
                && (item instanceof InventoryScroll || item instanceof ScrollOfEnchantment || item instanceof ScrollOfSirensSong)
                && ((Scroll) item).isKnown()) return true;
        if (Spell.AC_CAST.equals(token) && (item instanceof TargetedSpell || item instanceof InventorySpell)) return true;
        if (InventoryStone.AC_USE.equals(token) && item instanceof InventoryStone) return true;
        if ("INSCRIBE".equals(token) && item instanceof Stylus) return true;
        if ("APPLY".equals(token) && (item instanceof LiquidMetal || item instanceof ArcaneResin)) return true;
        if (BrokenSeal.AC_AFFIX.equals(token) && item instanceof BrokenSeal) return true;
        if ("TIP".equals(token) && item instanceof Dart) return true;
        if ("CLEAN".equals(token) && item instanceof TippedDart) return true;
        if ("WEAR".equals(token) && (item instanceof TengusMask || item instanceof KingsCrown)) return true;
        if (DriedRose.AC_OUTFIT.equals(token) && item instanceof DriedRose) return true;
        if (HolyTome.AC_CAST.equals(token) && item instanceof HolyTome) return true;
        if (EtherealChains.AC_CAST.equals(token) && item instanceof EtherealChains) return true;
        if (TalismanOfForesight.AC_SCRY.equals(token) && item instanceof TalismanOfForesight) return true;
        if (MasterThievesArmband.AC_STEAL.equals(token) && item instanceof MasterThievesArmband) return true;
        if (TimekeepersHourglass.AC_ACTIVATE.equals(token) && item instanceof TimekeepersHourglass) return true;
        if (AlchemistsToolkit.AC_BREW.equals(token) && item instanceof AlchemistsToolkit) return true;
        if (item instanceof ClassArmor) {
            if ("TRANSFER".equals(token)) return true;
            if ("ABILITY".equals(token) && hero.armorAbility != null && hero.armorAbility.targetingPrompt() != null) {
                return true;
            }
        }
        return item instanceof MeleeWeapon && "ABILITY".equals(token)
                && ((MeleeWeapon) item).targetingPrompt() != null;
    }

    String bindQuickslot(int seat, Wire.BindQuickslot binding) {
        if (finished() || !alive(seat) || promptId(seat) != 0) return "You cannot assign a quickslot now";
        if (binding.slot < 0 || binding.slot >= QuickSlot.SIZE) return "Invalid quickslot";
        Player player = players.get(seat);
        try (Authority.Scope world = authority.enter(); Authority.Scope mounted = mount(player.floor);
             Authority.Scope member = authority.route(player)) {
            if (binding.depth != Dungeon.depth || binding.branch != Dungeon.branch) return "That floor has changed";
            Item item = item(player, binding.itemId);
            if (item == null || !player.hero.belongings.contains(item) || item.defaultAction() == null) {
                return "That item cannot be assigned to a quickslot";
            }
            Dungeon.quickslot.setSlot(binding.slot, item);
            return null;
        }
    }

    String upgradeTalent(int seat, Wire.Action action) {
        if (finished() || !alive(seat)) return "You cannot upgrade talents";
        Player player = players.get(seat);
        try (Authority.Scope world = authority.enter(); Authority.Scope mounted = mount(player.floor);
             Authority.Scope member = authority.route(player)) {
            if (action.depth != Dungeon.depth || action.branch != Dungeon.branch) return "That floor has changed";
            Hero hero = player.hero;
            Talent choice = null;
            for (int tier = 0; tier < hero.talents.size(); tier++) {
                for (Map.Entry<Talent, Integer> entry : hero.talents.get(tier).entrySet()) {
                    Talent talent = entry.getKey();
                    if (!talent.name().equals(action.token)) continue;
                    // Hero.upgradeTalent touches every tier containing this talent.
                    if (choice != null || entry.getValue() >= talent.maxPoints() || hero.talentPointsAvailable(tier + 1) <= 0) {
                        return "That talent cannot be upgraded";
                    }
                    choice = talent;
                }
            }
            if (choice == null) return "That talent is not available";
            hero.upgradeTalent(choice);
            refreshVision(player.floor);
            Statistics.qualifiedForRandomVictoryBadge = false;
            return null;
        }
    }

    int promptId(int seat) {
        Player player = players.get(seat);
        if (player == null || !player.alive() || finished() || player.prompt == null
                || player.floor != player.prompt.floor) return 0;
        if (player.prompt.stillValid != null && !player.prompt.stillValid.getAsBoolean()) {
            player.prompt = null;
            return 0;
        }
        RoomPrompts.Request request = player.prompt.action;
        // Outfit validity reads the mounted Ghost quest and the authoritative rose slots.
        if (request.kind == RoomPrompts.Kind.GHOST_OUTFIT) return player.prompt.id;
        if (request.kind == RoomPrompts.Kind.REWARD ? !request.rewardInReach(player.hero)
                : (request.progressionSource() != null || request.kind == RoomPrompts.Kind.UPGRADE
                || request.kind == RoomPrompts.Kind.AUGMENT) && !request.validFor(player.hero)) {
            player.prompt = null;
            return 0;
        }
        return player.prompt.id;
    }

    long promptOpenedAt(int seat) { return players.get(seat).prompt.openedAt; }

    void clearPrompt(int seat) {
        Player player = players.get(seat);
        if (player != null) player.prompt = null;
    }

    void forgetGiftOffers(int seat) {
        Player player = players.get(seat);
        if (player != null) {
            player.giftGeneration++;
        }
    }

    boolean hasAutomaticAction(int seat) {
        Player player = players.get(seat);
        return player != null && player.automatic != null;
    }

    boolean isAutomaticWalking(int seat) {
        Player player = players.get(seat);
        return player != null && player.automatic != null && player.automatic.walking();
    }

    boolean walkStepDueSoon(int seat, long now, long windowNanos) {
        Player player = players.get(seat);
        AutoAction automatic = player == null ? null : player.automatic;
        if (automatic == null || !automatic.walking() || !canContinue(player, automatic)) return false;
        if (automatic.following() && player.floor.level.adjacent(player.hero.pos, automatic.follow.hero.pos)) return false;
        return now + windowNanos - automatic.nextStepAt >= 0;
    }

    boolean hasPendingEffects(int seat) {
        Player player = players.get(seat);
        return player != null && authority.hasPendingEffects(player);
    }

    void stopAutomaticAction(int seat) {
        Player player = players.get(seat);
        if (player != null) stopAutomaticAction(player);
    }

    private static void stopAutomaticAction(Player player) {
        if (player.automatic != null && player.automatic.cellAction == null
                && player.automatic.grave == null && player.automatic.follow == null) {
            player.hero.resting = false;
        }
        player.automatic = null;
    }

    private boolean canContinue(Player player, AutoAction automatic) {
        Hero hero = player.hero;
        if (!player.alive() || interrupts(hero) != automatic.interrupts || hero.pos != automatic.pos
                || hero.rooted || incapacitated(player) || player.prompt != null) return false;
        if (automatic.follow != null) {
            return hero.HP >= automatic.hp && canFollow(player, automatic.follow) && !engagedWithAnyEnemy(player);
        }
        if (automatic.grave != null) {
            return hero.HP >= automatic.hp && visibleGrave(player, automatic.grave)
                    && (automatic.approachingGrave() || atGrave(player, automatic.grave));
        }
        return automatic.cellAction != null || hero.resting;
    }

    private static int interrupts(Hero hero) {
        return ((Authority.HeroAccess) hero).authorityInterrupts();
    }

    Wire.Action nextAutomaticStep(int seat, int round, int depth, int branch, long now, WalkPace pace) {
        Player player = players.get(seat);
        AutoAction automatic = player.automatic;
        if (automatic == null) return null;
        if (!canContinue(player, automatic)) {
            stopAutomaticAction(player);
            return null;
        }
        if (automatic.following()) {
            if (player.floor.level.adjacent(player.hero.pos, automatic.follow.hero.pos)) return null;
            if (pace == WalkPace.REPLAYING) return null;
            if (pace != WalkPace.LANDED && now - automatic.nextStepAt < 0) return null;
            return player.queuedStep = new Wire.Action(round, depth, branch, Wire.Command.NATIVE_CELL, automatic.follow.hero.pos);
        }
        if (automatic.walking() && pace == WalkPace.REPLAYING) return null;
        if ((!automatic.walking() || pace != WalkPace.LANDED) && now - automatic.nextStepAt < 0) return null;
        Wire.Command command = automatic.gotoCell ? Wire.Command.GOTO_CELL
                : automatic.approachingGrave() ? Wire.Command.NATIVE_CELL
                : automatic.grave != null ? Wire.Command.REVIVE
                : automatic.cellAction == null ? Wire.Command.REST : Wire.Command.NATIVE_CELL;
        return player.queuedStep = new Wire.Action(round, depth, branch, command, automatic.target);
    }

    boolean isAutomaticStep(int seat, Wire.Action action) { return players.get(seat).queuedStep == action; }
    private void continueAfterStride(Player player, AutoAction automatic, int beforeInterrupts, long now, int from) {
        // Use the speed captured at liftoff (before terrain and other actors can change it).
        float speed = Authority.effects().strideSpeed(player, from, player.hero.pos);
        continueAfterStep(player, automatic, beforeInterrupts, now, speed);
    }

    private void continueAfterStep(Player player, AutoAction automatic, int beforeInterrupts, long now, float speed) {
        automatic.nextStepAt = nextStepDeadline(now, automatic.nextStepAt, automatic.walking(), speed);
        automatic.interrupts = beforeInterrupts;
        automatic.pos = player.hero.pos;
        automatic.hp = player.hero.HP;
        if (canContinue(player, automatic)) player.automatic = automatic;
    }

    static long nextStepDeadline(long now, long previous, boolean walking, float speed) {
        long interval = walking ? Math.round(AUTO_STEP_INTERVAL / (double) speed) : AUTO_STEP_INTERVAL;
        // Keep a steady beat across normal tick jitter, but never accumulate catch-up
        // steps after waiting for votes, a slow frame, or starting a fresh route.
        long late = now - previous;
        return (walking && previous != 0 && late >= 0 && late <= interval / 3 ? previous : now) + interval;
    }

    Wire.Prompt prompt(int seat) {
        Player player = players.get(seat);
        if (player == null || player.prompt == null) return clearPromptPacket();
        try (Authority.Scope world = authority.enter(); Authority.Scope mounted = mount(player.floor);
             Authority.Scope member = authority.route(player)) {
            return promptMounted(player, promptId(seat));
        }
    }

    private Wire.Prompt promptMounted(Player player, int id) {
        if (id == 0) return clearPromptPacket();
        RoomPrompts.Request action = player.prompt.action;
        List<Integer> items = java.util.Collections.emptyList();
        List<String> options = java.util.Collections.emptyList();
        Wire.PromptKind kind;
        switch (action.kind) {
            case CELL: return new Wire.Prompt(id, promptText(action.title), player.prompt.openerId);
            case ITEM:
                kind = action.alchemy ? Wire.PromptKind.ALCHEMY_ITEM : Wire.PromptKind.ITEM;
                items = new ArrayList<>();
                for (Item candidate : player.hero.belongings) {
                    if (action.accepts(candidate)) items.add(player.ids.computeIfAbsent(candidate, ignored -> player.nextItem++));
                    if (items.size() == Wire.MAX_PROMPT_ITEMS) break;
                }
                break;
            case OPTIONS:
                kind = action.alchemy ? Wire.PromptKind.ALCHEMY_OPTIONS : Wire.PromptKind.OPTIONS;
                options = new ArrayList<>(action.options.length);
                for (String option : action.options) options.add(promptText(option));
                break;
            case ENCHANTMENT:
                options = new ArrayList<>(action.options.length);
                for (String option : action.options) options.add(promptText(option));
                List<String> descriptions = new ArrayList<>(action.enchantmentInfo.size());
                for (String text : action.enchantmentInfo) descriptions.add(boundedRewardText(text, Wire.MAX_ENCHANTMENT_INFO));
                return new Wire.Prompt(id, promptText(action.title), promptText(action.body), options, descriptions);
            case ALCHEMY:
                return alchemyPrompt(id, player, action.workbench);
            case SUBCLASS:
            case ABILITY:
                int sourceId = player.ids.computeIfAbsent(action.progressionSource(), ignored -> player.nextItem++);
                return new Wire.Prompt(id, action.kind == RoomPrompts.Kind.SUBCLASS
                        ? Wire.PromptKind.SUBCLASS : Wire.PromptKind.ABILITY, sourceId);
            case BUY:
                return new Wire.Prompt(id, Wire.PromptKind.BUY, action.stockCell() + 1);
            case SELL:
                int saleId = player.ids.computeIfAbsent(action.saleItem(), ignored -> player.nextItem++);
                return new Wire.Prompt(id, Wire.PromptKind.SELL, saleId);
            case UPGRADE:
                int upgradeTarget = player.ids.computeIfAbsent(action.targetItem, ignored -> player.nextItem++);
                int upgradeSource = action.upgradeDetached() ? 0
                        : player.ids.computeIfAbsent(action.upgradeSource(), ignored -> player.nextItem++);
                return new Wire.Prompt(id, new Wire.Upgrade(upgradeTarget, upgradeSource,
                        action.upgradeDetached() ? nativeImage(action.upgradeSource()) : 0));
            case AUGMENT:
                int augmentId = player.ids.computeIfAbsent(action.targetItem, ignored -> player.nextItem++);
                return new Wire.Prompt(id, Wire.PromptKind.AUGMENT, augmentId);
            case GHOST_OUTFIT:
                if (!action.validFor(player.hero)) {
                    player.prompt = null;
                    return clearPromptPacket();
                }
                int roseId = player.ids.computeIfAbsent(action.progressionSource(), ignored -> player.nextItem++);
                return new Wire.Prompt(id, Wire.PromptKind.GHOST_OUTFIT, roseId);
            case REWARD:
                return rewardPrompt(id, player, action);
            case DIVINATION:
                return divinationPrompt(id, action.discoveries);
            case GIFT_QUANTITY:
                if (!action.validFor(player.hero)) {
                    player.prompt = null;
                    return clearPromptPacket();
                }
                int giftItemId = player.ids.computeIfAbsent(action.progressionSource(), ignored -> player.nextItem++);
                return new Wire.Prompt(id, Wire.PromptKind.GIFT_QUANTITY, giftItemId);
            default: throw new AssertionError(action.kind);
        }
        return new Wire.Prompt(id, kind, promptText(action.title), promptText(action.body), options, items);
    }

    private static Wire.Prompt clearPromptPacket() {
        return new Wire.Prompt(0, Wire.PromptKind.NONE, "", "", java.util.Collections.emptyList(), java.util.Collections.emptyList());
    }

    private Wire.Prompt divinationPrompt(int id, RoomPrompts.Discoveries discoveries) {
        List<Wire.Discovery> previews = new ArrayList<>(discoveries.items.size());
        for (Item item : discoveries.items) {
            String type = item.getClass().getName();
            String prefix = "com.shatteredpixel.shatteredpixeldungeon.";
            String key = type.startsWith(prefix) ? type.substring(prefix.length()) + ".name" : "";
            previews.add(new Wire.Discovery(nativeImage(item), key, promptText(item.title())));
        }
        return new Wire.Prompt(id, new Wire.Divination(discoveries.scrollImage, previews));
    }

    private Wire.Prompt rewardPrompt(int id, Player player, RoomPrompts.Request action) {
        List<Wire.RewardItem> previews = new ArrayList<>(Wire.REWARD_CHOICES);
        if (!action.validFor(player.hero)) {
            player.prompt = null;
            return clearPromptPacket();
        }
        for (Item reward : action.rewardItems()) {
            // Read the offer in this seat's vanilla context, without identifying or modifying it.
            previews.add(new Wire.RewardItem(nativeImage(reward), promptText(reward.title()),
                    boundedRewardText(reward.info(), Wire.MAX_REWARD_INFO)));
        }
        return new Wire.Prompt(id, promptText(action.title), boundedRewardText(action.body, Wire.MAX_REWARD_BODY), previews);
    }

    private static String boundedRewardText(String text, int bytesLeft) {
        if (text == null) return "";
        int end = 0;
        while (end < text.length()) {
            int cp = text.codePointAt(end);
            int bytes = cp < 0x80 ? 1 : cp < 0x800 ? 2 : cp < 0x10000 ? 3 : 4;
            if (bytes > bytesLeft) return text.substring(0, end);
            bytesLeft -= bytes;
            end += Character.charCount(cp);
        }
        return text;
    }

    private Wire.Prompt alchemyPrompt(int id, Player player, RoomAlchemy.Workbench workbench) {
        List<Wire.AlchemyItem> inputs = new ArrayList<>(workbench.inputs.size());
        List<Wire.AlchemyOutput> outputs = new ArrayList<>(workbench.outputs.size());
        List<Integer> eligible = new ArrayList<>(workbench.eligible.size());
        for (Item input : workbench.inputs) inputs.add(alchemyItem(input));
        for (RoomAlchemy.Output output : workbench.outputs) {
            outputs.add(new Wire.AlchemyOutput(alchemyItem(output.item), output.cost));
        }
        for (Item item : workbench.eligible) {
            eligible.add(player.ids.computeIfAbsent(item, ignored -> player.nextItem++));
        }
        return new Wire.Prompt(id, new Wire.Alchemy(workbench.energy, workbench.toolkitEnergy,
                workbench.canRepeat, inputs, outputs, eligible));
    }

    private static Wire.AlchemyItem alchemyItem(Item item) {
        String info = item.info();
        int end = info == null ? 0 : Math.min(1000, info.codePointCount(0, info.length()));
        return new Wire.AlchemyItem(nativeImage(item), Math.max(0, item.quantity()), promptText(item.title()),
                end == 0 ? "" : info.substring(0, info.offsetByCodePoints(0, end)));
    }

    private static String promptText(String text) {
        if (text == null) return "";
        int end = Math.min(120, text.codePointCount(0, text.length()));
        return text.substring(0, text.offsetByCodePoints(0, end));
    }

    private boolean matchesPrompt(Player player, Wire.Action action) {
        int id = promptId(player.seat.id);
        if (id == 0 || !Integer.toString(id).equals(action.token)) return false;
        RoomPrompts.Request request = player.prompt.action;
        if (request.validFor(player.hero)) return true;
        if (request.kind == RoomPrompts.Kind.REWARD) player.prompt = null;
        return false;
    }

    private static String validatePromptResponse(Player player, int target) {
        if (target == 0) return null;
        RoomPrompts.Request request = player.prompt.action;
        switch (request.kind) {
            case CELL:
                return cell(target - 1) && (player.fov()[target - 1] || player.visited()[target - 1] || player.mapped()[target - 1])
                        ? null : "That target is not visible or explored";
            case ITEM:
                Item item = item(player, target);
                return item != null && request.accepts(item) ? null : "That item can no longer be selected";
            case OPTIONS:
            case ENCHANTMENT:
                return target <= request.options.length ? null : "Invalid option";
            case ALCHEMY:
                return request.workbench.accepts(target) ? null : "That workbench choice is not available";
            case UPGRADE:
                return target <= 2 ? null : "Invalid upgrade choice";
            case AUGMENT:
                return request.acceptsAugment(target) ? null : "That augmentation is not available";
            case GHOST_OUTFIT:
                return target <= 2 ? null : "Invalid outfit slot";
            case REWARD:
                return request.acceptsReward(target) ? null : "Invalid reward choice";
            case DIVINATION:
                return "Divination results can only be dismissed";
            case SUBCLASS:
            case ABILITY:
                return request.acceptsProgression(target) ? null : "Invalid progression choice";
            case BUY:
            case SELL:
                return request.acceptsTrade(target) ? null : "That trade choice is not available";
            case GIFT_QUANTITY:
                return target >= 1 && target <= request.quantityMax() ? null : "Invalid gift quantity";
            default: return "Invalid prompt";
        }
    }

    /** Called only for validated inputs; following a route to a stair is not a travel request. */
    boolean collectiveTravel(int seat, Wire.Action action) {
        Player player = players.get(seat);
        switch (action.command) {
            case ASCEND:
            case DESCEND:
                return mode == Wire.Mode.GROUP;
            case ITEM_ACTION:
                return item(player, action.target) instanceof ScrollOfPassage && Scroll.AC_READ.equals(action.token);
            case PROMPT_RESPONSE:
                return action.target > 0 && player.prompt != null && player.prompt.collectiveTravel
                        && (player.prompt.action.kind != RoomPrompts.Kind.OPTIONS || action.target == 1);
            case NATIVE_CELL:
                if (mode != Wire.Mode.GROUP || player.queuedStep == action) return false;
                try (Authority.Scope world = authority.enter(); Authority.Scope mounted = mount(player.floor);
                     Authority.Scope member = authority.route(player)) {
                    return groupStairs(player, action.target) != null;
                }
            default:
                return false;
        }
    }

    private String validate(Player player, Wire.Action action) {
        if (action == null || action.command == null || action.target < 0) return "Invalid action";
        Hero hero = player.hero;
        Level level = Dungeon.level;
        if (action.depth != Dungeon.depth || action.branch != Dungeon.branch) return "That floor has changed";
        int target = action.target;
        if (action.command == Wire.Command.PROMPT_RESPONSE) {
            if (!matchesPrompt(player, action)) return "That prompt has expired";
            if (target != 0 && hero.paralysed > 0) return "You are paralysed";
            return validatePromptResponse(player, target);
        }
        if (promptId(player.seat.id) != 0 && action.command != Wire.Command.WAIT && action.command != Wire.Command.CANCEL
                && !(action.command == Wire.Command.ITEM_ACTION && player.prompt.action.replaceableAim()
                && NativePlay.opensItemAim(item(player, target), action.token))) return "Answer or cancel the current prompt";
        if (hero.paralysed > 0 && action.command != Wire.Command.WAIT && action.command != Wire.Command.CANCEL) return "You are paralysed";
        if (hero.rooted && (action.command == Wire.Command.REVIVE || action.command == Wire.Command.FOLLOW
                || action.command == Wire.Command.SWAP
                || action.command == Wire.Command.NATIVE_CELL && graveAt(player, target) != null)) return "You are rooted";
        switch (action.command) {
            case WAIT:
                return target == 0 ? null : "Invalid wait";
            case CANCEL:
                return target == 0 ? null : "Invalid action";
            case SEARCH:
                return target == 0 ? null : "Invalid search";
            case NATIVE_CELL:
            case GOTO_CELL:
                return known(player, target) ? null : "That tile is not visible or explored";
            case FOLLOW:
                return canFollow(player, players.get(target)) ? null : "There is no path to that teammate";
            case SWAP:
                return canSwap(player, players.get(target)) ? null
                        : "You can only swap with an available teammate on an adjacent walkable tile";
            case ITEM_ACTION:
                return offeredAction(player, action, item(player, target)) != null
                        ? null : "That item no longer offers this action";
            case OFFER_GIFT:
                return canOfferGift(player, players.get(target)) ? null : "That teammate cannot receive a gift here";
            case REVIVE:
                Grave grave = grave(target);
                if (!visibleGrave(player, grave)) return "That tombstone is no longer visible";
                return atGrave(player, grave) ? null : "Move next to the tombstone to revive your teammate";
            case ACTIVATE_SKILL:
                return target > 0 && RoomActionIndicator.offeredBuffId() == target ? null : "That action is no longer available";
            case REST:
                return target <= 1 ? null : "Invalid rest mode";
            case MOVE:
                if (!cell(target) || !level.adjacent(hero.pos, target)) return "Move one tile at a time";
                if (hero.rooted) return "You are rooted";
                if (Actor.findChar(target) != null) return "Tile occupied";
                int terrain = level.map[target];
                if (terrain == Terrain.LOCKED_DOOR) return Notes.keyCount(new IronKey(Dungeon.depth)) > 0 ? null : "Need an iron key";
                if (terrain == Terrain.CRYSTAL_DOOR) return Notes.keyCount(new CrystalKey(Dungeon.depth)) > 0 ? null : "Need a crystal key";
                if (terrain == Terrain.LOCKED_EXIT) return Notes.keyCount(new WornKey(Dungeon.depth)) > 0 ? null : "Need a worn key";
                return !level.pit[target] && (level.passable[target] || level.avoid[target]) ? null : "Tile blocked";
            case ATTACK:
                Mob enemy = enemy(player, target);
                if (enemy == null) return "No visible enemy";
                if (enemy.heroShouldInteract()) return enemy.canInteract(hero) ? null : "Enemy out of reach";
                if (hero.isCharmedBy(enemy)) return "You are charmed";
                return hero.canAttack(enemy) ? null : "Enemy out of reach";
            case DESCEND:
            case ASCEND:
                if (target != 0) return "Invalid stair request";
                LevelTransition stairs = transitionFor(hero, direction(action.command));
                if (stairs == null) return mode == Wire.Mode.GROUP
                        ? "Gather at the requested stairs" : "Stand on the requested stairs";
                return transitionError(traveler(hero, stairs), stairs);
            default:
                return "Unsupported action";
        }
    }

    String takeActionError(int seat) { return rejectedActions.remove(seat); }

    private static String offeredAction(Player player, Wire.Action action, Item item) {
        if (item == null || action.token == null || !player.hero.belongings.contains(item)) return null;
        // Some vanilla execute overrides compare token identity rather than String equality.
        for (String offered : item.actions(player.hero)) {
            if (action.token.equals(offered)) return offered;
        }
        return null;
    }

    private Mob enemy(Player player, int id) {
        Actor actor = Actor.findById(id);
        if (!(actor instanceof Mob)) return null;
        Mob mob = (Mob) actor;
        return mob.isActive() && mob.alignment == Char.Alignment.ENEMY && mob.invisible == 0
                && cell(mob.pos) && player.fov()[mob.pos] ? mob : null;
    }

    private static boolean cell(int cell) { return cell >= 0 && cell < Dungeon.level.length(); }

    private static Item item(Player player, int id) {
        for (Item item : player.hero.belongings) {
            Integer known = player.ids.get(item);
            if (known != null && known == id && item.quantity() > 0) return item;
        }
        return null;
    }

    private boolean canOfferGift(Player sender, Player recipient) {
        return recipient != null && recipient != sender && online.test(sender.seat.id) && online.test(recipient.seat.id)
                && sender.alive() && recipient.alive() && sender.floor == recipient.floor
                && !(sender.floor.level instanceof VaultLevel)
                && seesCell(sender.seat.id, sender.floor, recipient.hero.pos)
                && seesCell(recipient.seat.id, sender.floor, sender.hero.pos)
                && sender.floor.level.adjacent(sender.hero.pos, recipient.hero.pos);
    }

    private static boolean giftable(Player sender, Item item) {
        if (item == null || item.quantity() <= 0 || item instanceof Bag || item instanceof LostBackpack) return false;
        Hero hero = sender.hero;
        if (!hero.belongings.contains(item)) return false;
        if (hero.belongings.lostInventory() && !item.keptThroughLostInventory()) return false;
        if (item.isEquipped(hero)) {
            return item instanceof EquipableItem && (!item.cursed || hero.buff(MagicImmune.class) != null);
        }
        return hero.belongings.backpack.contains(item);
    }

    private void selectGift(Player sender, Player recipient) {
        long recipientGeneration = recipient.giftGeneration;
        RoomPrompts.item(sender.hero, null, new WndBag.ItemSelector() {
            @Override public String textPrompt() { return "Choose an item to give to " + recipient.seat.name; }
            @Override public boolean itemSelectable(Item item) { return giftable(sender, item); }
            @Override public void onSelect(Item item) {
                if (item == null) return;
                if (recipient.giftGeneration != recipientGeneration || !canOfferGift(sender, recipient) || !giftable(sender, item)) {
                    Authority.requirePresentation("That teammate can no longer receive the gift");
                    return;
                }
                if (item.quantity() > 1) {
                    RoomPrompts.giftQuantity(sender.hero, item,
                            () -> recipient.giftGeneration == recipientGeneration
                                    && canOfferGift(sender, recipient)
                                    && giftable(sender, item)
                                    && item.quantity() > 1,
                            amount -> {
                                if (recipient.giftGeneration != recipientGeneration
                                        || !canOfferGift(sender, recipient)
                                        || !giftable(sender, item)
                                        || amount < 1 || amount > item.quantity()) {
                                    Authority.requirePresentation("That teammate can no longer receive the gift");
                                    return;
                                }
                                deliverGift(sender, recipient, item, amount);
                            });
                } else {
                    deliverGift(sender, recipient, item, 1);
                }
            }
        });
    }

    private void deliverGift(Player sender, Player recipient, Item item, int amount) {
        String itemName = wireName(item.name());
        try (Authority.Scope receiverScope = authority.route(recipient)) {
            if (!canCollect(recipient.hero.belongings.backpack, item)) {
                rejectedActions.put(sender.seat.id, "That teammate's backpack has no room for this gift");
                return;
            }
            Item transferred;
            try (Authority.Scope senderScope = authority.route(sender)) {
                if (amount < item.quantity()) {
                    transferred = item.split(amount);
                    if (transferred == null) {
                        rejectedActions.put(sender.seat.id, "This item could not be transferred");
                        return;
                    }
                    if (transferred instanceof MissileWeapon) {
                        MissileWeapon splitMissile = (MissileWeapon) transferred;
                        splitMissile.parent = null;
                        splitMissile.extraThrownLeft = false;
                        ((MissileWeapon) item).extraThrownLeft = false;
                    }
                    Item.updateQuickslot();
                } else if (item.isEquipped(sender.hero)) {
                    if (!(item instanceof EquipableItem)) {
                        rejectedActions.put(sender.seat.id, "This item could not be transferred");
                        return;
                    }
                    float senderTime = access(sender.hero).authorityTime();
                    boolean unequipped = ((EquipableItem) item).doUnequip(sender.hero, false, false);
                    float spent = access(sender.hero).authorityTime() - senderTime;
                    if (Math.abs(spent) > 1e-6f) access(sender.hero).authorityShiftTime(-spent);
                    if (!unequipped) {
                        rejectedActions.put(sender.seat.id, "This item could not be transferred");
                        return;
                    }
                    sender.ids.remove(item);
                    transferred = item;
                } else {
                    item.detachAll(sender.hero.belongings.backpack);
                    sender.ids.remove(item);
                    transferred = item;
                }
            }
            if (!transferred.collect()) {
                try (Authority.Scope senderScope = authority.route(sender)) {
                    if (!transferred.collect()) Dungeon.level.drop(transferred, sender.hero.pos).sprite.drop(sender.hero.pos);
                }
                rejectedActions.put(sender.seat.id, "This item could not be transferred");
                return;
            }
        }
        notices.add(sender.seat.name + " gave " + amount + " × " + itemName + " to " + recipient.seat.name + ".");
    }

    private static boolean canCollect(Bag bag, Item item) {
        for (Item entry : bag.items) {
            if (entry instanceof Bag && ((Bag) entry).canHold(item) && canCollect((Bag) entry, item)) return true;
        }
        return bag.canHold(item);
    }

    private static Wire.Stair direction(Wire.Command command) {
        return command == Wire.Command.ASCEND ? Wire.Stair.UP : Wire.Stair.DOWN;
    }

    private static Wire.Stair direction(LevelTransition transition) {
        return transition.type == LevelTransition.Type.REGULAR_EXIT || transition.type == LevelTransition.Type.BRANCH_EXIT
                ? Wire.Stair.DOWN : Wire.Stair.UP;
    }

    private LevelTransition transitionFor(Hero hero, Wire.Stair wanted) {
        if (mode == Wire.Mode.SPLIT) {
            LevelTransition transition = Dungeon.level.getTransition(hero.pos);
            return transition != null && direction(transition) == wanted ? transition : null;
        }
        for (LevelTransition transition : Dungeon.level.transitions) {
            if (direction(transition) == wanted && teamAtTransition(transition)) return transition;
        }
        return null;
    }

    private boolean teamAtTransition(LevelTransition transition) {
        boolean onStairs = false;
        int width = Dungeon.level.width();
        for (Player player : floorMembers()) {
            if (!player.alive() || !online.test(player.seat.id)) continue;
            int x = player.hero.pos % width, y = player.hero.pos / width;
            if (x < transition.left - 1 || x > transition.right + 1 || y < transition.top - 1 || y > transition.bottom + 1) {
                return false;
            }
            if (player.hero.rooted || player.hero.paralysed > 0) return false;
            onStairs |= transition.inside(player.hero.pos);
        }
        return onStairs;
    }

    private Hero traveler(Hero requester, LevelTransition transition) {
        if (mode == Wire.Mode.SPLIT) return requester;
        Hero first = null;
        boolean mine = Dungeon.level instanceof MiningLevel || mineEntrance(Dungeon.level, transition);
        for (Player player : floorMembers()) {
            // A gathered bearer must lead the ascent even when a teammate is standing
            // on the actual stair cell. Otherwise a Group vote could bypass the curse.
            if (!mine && player.alive() && direction(transition) == Wire.Stair.UP && hasAmulet(player.hero)) return player.hero;
            if (player.alive() && transition.inside(player.hero.pos)) {
                if (mine && player.hero.belongings.getItem(Pickaxe.class) != null) return player.hero;
                if (first == null) first = player.hero;
            }
        }
        return first == null ? requester : first;
    }

    private static boolean hasAmulet(Hero hero) {
        return hero.belongings.getItem(Amulet.class) != null;
    }

    private String transitionError(Hero hero, LevelTransition transition) {
        Level level = Dungeon.level;
        if (!hero.isAlive() || hero.rooted || hero.paralysed > 0 || level.locked || !openLanding(level, transition)) {
            return "The stairs are locked";
        }
        if (transition.type == LevelTransition.Type.SURFACE) {
            return hasAmulet(hero) && hero.buff(AscensionChallenge.class) != null
                    ? null : "Only the ascending Amulet bearer can leave for the surface";
        }
        if (!FloorRoutes.canTravel(transition.destDepth, transition.destBranch) || transition.destType == null
                || transition.destDepth == Dungeon.depth && transition.destBranch == Dungeon.branch) {
            return "The stairs have no destination";
        }
        if (level instanceof VaultLevel) return "Use the escape crystal to leave the vault";
        if (vaultEntrance(level, transition)) return vaultEntryError(hero);
        if (mineEntrance(level, transition)) {
            if (!Blacksmith.Quest.given() || Blacksmith.Quest.completed()) return "The blacksmith has not opened the mine";
            if (!Blacksmith.Quest.started() && hero.belongings.getItem(Pickaxe.class) == null) return "Bring the quest pickaxe";
        }
        if (level instanceof MiningLevel && !Blacksmith.Quest.completed() && hero.belongings.getItem(Pickaxe.class) == null) {
            return "Bring the quest pickaxe";
        }
        if (hero.buff(AscensionChallenge.class) != null && transition.type == LevelTransition.Type.BRANCH_EXIT) {
            return "The Amulet's curse keeps you on the main route";
        }
        return null;
    }

    private static boolean vaultEntrance(Level level, LevelTransition stairs) {
        return level instanceof CityLevel && stairs.type == LevelTransition.Type.BRANCH_EXIT
                && stairs.destBranch == 1 && !(stairs instanceof FloorTransition);
    }

    private static boolean mineEntrance(Level level, LevelTransition stairs) {
        return level instanceof CavesLevel && stairs.type == LevelTransition.Type.BRANCH_EXIT
                && stairs.destBranch == 1 && !(stairs instanceof FloorTransition);
    }

    private String vaultEntryError(Hero lead) {
        if (!RoomVault.canEnter(lead)) return "The Imp's vault is not available to this hero";
        if (mode == Wire.Mode.GROUP) {
            for (Player teammate : floorMembers()) {
                if (teammate.alive() && !RoomVault.canEnter(teammate.hero)) return "A teammate cannot enter the vault";
            }
        } else {
            // One shared Imp quest; in Split the first entrant claims it until they escape or die.
            for (Player player : players.values()) {
                if (player.hero != lead && player.alive() && player.floor.level instanceof VaultLevel) {
                    return "Another explorer is already in the vault";
                }
            }
        }
        return null;
    }

    private void offerVaultEntry(Player lead, LevelTransition stairs) {
        try (Authority.Scope capture = RoomPrompts.capture(request -> openPrompt(lead, request, mode == Wire.Mode.GROUP, 0))) {
            RoomVault.confirmEntry(lead.hero, () -> {
                Level level = Dungeon.level;
                boolean atStairs = mode == Wire.Mode.GROUP ? teamAtTransition(stairs) : level.getTransition(lead.hero.pos) == stairs;
                String error = atStairs ? transitionError(lead.hero, stairs) : "Gather at the vault entrance";
                if (error != null) Authority.requirePresentation(error);
                else {
                    confirmedVaultEntries.put(lead, stairs);
                    transitions.put(lead, stairs);
                }
            });
        }
    }

    private String requestVaultEscape(Hero hero, EscapeCrystal crystal, Item reward, int score) {
        LevelWorldContext source = activeFloor;
        Player lead = player(hero);
        if (lead == null || lead.floor != source || !(source.level instanceof VaultLevel) || !lead.alive()
                || !hero.belongings.contains(crystal) || !RoomVault.hasStash(crystal) || Imp.Quest.isCompleted()) {
            return "The escape crystal is no longer available";
        }
        if (vaultEscapes.containsKey(source)) return "The party is already leaving the vault";
        LevelTransition stairs = source.level.getTransition(LevelTransition.Type.BRANCH_ENTRANCE);
        if (stairs == null || stairs.type != LevelTransition.Type.BRANCH_ENTRANCE) return "The vault has no exit";
        vaultEscapes.put(source, new VaultEscape(lead, stairs, crystal, reward, score));
        return null;
    }

    private static boolean startsAscension(Hero hero, LevelTransition transition) {
        return Dungeon.level instanceof HallsBossLevel && transition.type == LevelTransition.Type.REGULAR_ENTRANCE
                && hasAmulet(hero) && hero.buff(AscensionChallenge.class) == null;
    }

    private void offerAscension(Player bearer, LevelTransition stairs) {
        if (bearer.prompt != null) return;
        Hero hero = bearer.hero;
        Item amulet = hero.belongings.getItem(Amulet.class);
        try (Authority.Scope capture = RoomPrompts.capture(request -> openPrompt(bearer, request, mode == Wire.Mode.GROUP, 0))) {
            ItemRoomConfirmations.options(hero, amulet, Messages.get(Amulet.class, "ascent_title"),
                    Messages.get(Amulet.class, "ascent_desc"), new String[]{
                            Messages.get(Amulet.class, "ascent_yes"), Messages.get(Amulet.class, "ascent_no")}, choice -> {
                if (choice == null || choice != 0) return;
                boolean gathered = mode == Wire.Mode.GROUP ? teamAtTransition(stairs)
                        : Dungeon.level.getTransition(hero.pos) == stairs;
                String error = gathered && hero.belongings.contains(amulet) && startsAscension(hero, stairs)
                        ? transitionError(hero, stairs) : "Gather at the stairs with the Amulet";
                if (error != null) Authority.requirePresentation(error);
                else {
                    confirmedAscensions.put(bearer, stairs);
                    transitions.put(bearer, stairs);
                }
            });
        }
    }

    private static boolean openLanding(Level level, LevelTransition transition) {
        int center = transition.cell();
        // Some boss stairs (e.g. DM-300 and Dwarf King) are passable but beyond a sealed gate.
        return center >= 0 && center < level.length() && level.passable[center] && !level.pit[center]
                && !level.invalidHeroPos(center);
    }

    private Wire.Stair stair(Hero hero) {
        LevelTransition here = Dungeon.level.getTransition(hero.pos);
        if (here != null && (mode == Wire.Mode.SPLIT || teamAtTransition(here))
                && transitionError(traveler(hero, here), here) == null) return direction(here);
        if (mode == Wire.Mode.GROUP) {
            LevelTransition stairs = transitionFor(hero, Wire.Stair.DOWN);
            if (stairs == null) stairs = transitionFor(hero, Wire.Stair.UP);
            if (stairs != null && transitionError(traveler(hero, stairs), stairs) == null) return direction(stairs);
        }
        return Wire.Stair.NONE;
    }

    /** Group votes authorize one party transfer; split floors resolve only their own occupants. */
    public void resolve(LevelWorldContext floor, Map<Integer, Wire.Action> actions, boolean combatRound) {
        advance(new Resolution(floor, actions, combatRound, false, System.nanoTime()), 0);
    }

    /** A turn may be paused between complete actors, never with any authority scope mounted. */
    static final class Resolution {
        final LevelWorldContext floor;
        final Map<Integer, Wire.Action> actions;
        final boolean combatRound, checkCombat;
        final long now;
        final List<Player> pending = new ArrayList<>(), forced = new ArrayList<>(), advanced = new ArrayList<>();
        final Set<Integer> movedIntoCells = new HashSet<>();
        boolean initialized, advancingForced, enteredCombat;
        int iterations;

        Resolution(LevelWorldContext floor, Map<Integer, Wire.Action> actions, boolean combatRound,
                   boolean checkCombat, long now) {
            this.floor = floor;
            this.actions = actions;
            this.combatRound = combatRound;
            this.checkCombat = checkCombat;
            this.now = now;
        }
    }

    boolean advance(Resolution turn, long deadline) {
        if (closed || !turn.initialized && finished()) return true;
        long start = FrameTrace.begin();
        try (Authority.Scope world = authority.enter(); Authority.Scope mounted = mount(turn.floor)) {
            if (!resolveMounted(turn, deadline)) return false;
            turn.enteredCombat = turn.checkCombat && !finished() && inCombat();
            return true;
        } finally {
            FrameTrace.end(FrameTrace.Phase.HOST_RESOLVE, start);
        }
    }

    private boolean resolveMounted(Resolution turn, long deadline) {
        LevelWorldContext floor = turn.floor;
        Map<Integer, Wire.Action> actions = turn.actions;
        List<Player> pending = turn.pending, forced = turn.forced, advanced = turn.advanced;
        Set<Integer> previousMoved = activeMovedIntoCells;
        activeMovedIntoCells = turn.movedIntoCells;
        try (Authority.Scope travel = authority.travelWith(this::requestTravel);
             Authority.Scope transit = authority.transitWith(this::requestTransit);
             Authority.Scope escape = RoomVault.captureEscape(this::requestVaultEscape)) {
            if (!turn.initialized) {
                for (Player player : floorMembers()) {
                    if (!player.alive()) continue;
                    if (incapacitated(player) && online.test(player.seat.id)) forced.add(player);
                    else if (actions.get(player.seat.id) != null) pending.add(player);
                }
                if (mode == Wire.Mode.GROUP && (queueGroupTravel(pending, actions, turn.combatRound, Wire.Command.DESCEND)
                        || queueGroupTravel(pending, actions, turn.combatRound, Wire.Command.ASCEND))) return true;
                if (pending.isEmpty() && forced.isEmpty()) return true;
                turn.initialized = true;
                turn.advancingForced = pending.isEmpty();
                for (Player player : pending) {
                    if (access(player.hero).authorityTime() < Actor.now()) player.hero.timeToNow();
                }
            }
            if (combatMode == CombatMode.FLOW && !pending.isEmpty() && livingOnFloorCount() > 1) {
                if (!resolveFlowLoop(turn, deadline)) return false;
            } else {
                for (;;) {
                    pending.removeIf(player -> !player.alive());
                    forced.removeIf(player -> !player.alive() || !incapacitated(player));
                    if (firstLiving() == null) break;
                    Player nextPlayer = null;
                    Actor next = null;
                    for (Player player : pending) {
                        if (next == null || TURN_ORDER.compare(player.hero, next) < 0) {
                            nextPlayer = player;
                            next = player.hero;
                        }
                    }
                    float horizon = Float.POSITIVE_INFINITY;
                    if (next == null) {
                        for (Player player : advanced) {
                            if (player.alive()) horizon = Math.min(horizon, access(player.hero).authorityTime());
                        }
                        if (!Float.isFinite(horizon) && !(turn.advancingForced && advanced.isEmpty() && !forced.isEmpty())) break;
                    }
                    if (turn.advancingForced) {
                        for (Player player : forced) {
                            if (access(player.hero).authorityTime() < Actor.now()) player.hero.timeToNow();
                            if (access(player.hero).authorityTime() < horizon
                                    && (next == null || TURN_ORDER.compare(player.hero, next) < 0)) {
                                nextPlayer = player;
                                next = player.hero;
                            }
                        }
                    }
                    Actor automatic = access(firstLivingOrSeat().hero).authorityNextNonHero(horizon);
                    if (automatic != null && (next == null || TURN_ORDER.compare(automatic, next) < 0)) {
                        next = automatic;
                        nextPlayer = null;
                    }
                    if (next == null) break;
                    if (++turn.iterations == MAX_ACTS_PER_RESOLUTION) {
                        throw new IllegalStateException("Actor timeline did not settle on " + floor.depth + ":" + floor.branch
                                + ": " + next.getClass().getName() + " #" + next.id()
                                + " at " + access(next).authorityTime() + " (now " + Actor.now() + ", horizon " + horizon + ")");
                    }
                    if (nextPlayer != null) {
                        pending.remove(nextPlayer);
                        forced.remove(nextPlayer);
                        // A preceding mob/buff can change control even after a packet was accepted.
                        if (incapacitated(nextPlayer) ? forcedTurn(nextPlayer)
                                : submittedTurn(nextPlayer, actions.get(nextPlayer.seat.id), turn.now)) {
                            FrameTrace.add(FrameTrace.Value.TURNS, 1);
                            advanced.add(nextPlayer);
                            // Opening a selector or declining a prompt does not advance sleeping allies.
                            turn.advancingForced = true;
                        }
                    } else {
                        long start = FrameTrace.begin();
                        try {
                            simulate(next);
                        } finally {
                            FrameTrace.end(FrameTrace.Phase.HOST_ACTOR_SIM, start);
                        }
                    }
                    // The next actor, its effects, and movement reveal records all consume this
                    // boundary. Do not defer a real sight change until publication.
                    refreshVisionIfNeeded(floor, nextPlayer != null);
                    updateNotices();
                    if (partyTravel.containsKey(floor) || vaultEscapes.containsKey(floor)) break;
                    if (deadline != 0 && System.nanoTime() - deadline >= 0) return false;
                }
            }
            // Update native sight before publishing the next decision, so a discovery returns
            // control instead of submitting a step that would only be interrupted on execution.
            for (Player player : floor.members) {
                AutoAction automatic = player.automatic;
                if (automatic == null) continue;
                if (canContinue(player, automatic)) {
                    try (Authority.Scope member = authority.route(player)) {
                        player.hero.checkVisibleMobs();
                    }
                }
                if (!canContinue(player, automatic)) stopAutomaticAction(player);
                else if (automatic.approachingGrave() && atGrave(player, automatic.grave)) {
                    stopAutomaticAction(player);
                    confirmRevival(player, automatic.grave);
                } else if (automatic.grave != null && automatic.turnsLeft == 0) {
                    stopAutomaticAction(player);
                    revive(player, automatic.grave);
                }
            }
            updateNotices();
            return true;
        } finally {
            activeMovedIntoCells = previousMoved;
        }
    }

    private static final class MobPreState {
        final int hp;
        final int pos;
        final int buffs;
        final Set<Player> contact;
        final Set<Player> engaged;
        final Player chaseTarget;

        MobPreState(int hp, int pos, int buffs, Set<Player> contact, Set<Player> engaged, Player chaseTarget) {
            this.hp = hp;
            this.pos = pos;
            this.buffs = buffs;
            this.contact = contact;
            this.engaged = engaged;
            this.chaseTarget = chaseTarget;
        }
    }

    private int livingOnFloorCount() {
        int count = 0;
        for (Player member : floorMembers()) if (member.alive()) count++;
        return count;
    }

    /**
     * Flow-combo resolution with per-enemy contact & bubble turn scaling:
     * - Only players engaged with the SAME enemy share that enemy's calculation scope.
     * - When one or more players are in attack contact with an enemy, only those contacting players
     *   (plus anyone who directly attacked/harmed that enemy this batch) advance it at 1/c;
     *   strolling teammates never advance or trigger attacks from that enemy.
     * - When nobody is in contact with an enemy (movement/approach phase), the enemy advances at 1/n
     *   based on the players engaged with that specific enemy.
     */
    private boolean resolveFlowLoop(Resolution turn, long deadline) {
        LevelWorldContext floor = turn.floor;
        List<Player> pending = turn.pending;
        pending.removeIf(player -> !player.alive() || incapacitated(player));
        if (pending.isEmpty() || firstLiving() == null) return true;

        pending.sort((a, b) -> TURN_ORDER.compare(a.hero, b.hero));
        float batchStart = Actor.now();
        for (Player candidate : pending) {
            if (access(candidate.hero).authorityTime() < batchStart) candidate.hero.timeToNow();
            batchStart = Math.max(batchStart, access(candidate.hero).authorityTime());
        }

        // Snapshot pre-action credits and hostile mob states (for 1-hit kill credit & harm detection).
        refreshHostileMobFov();
        Map<Player, Float> preCredits = new IdentityHashMap<>();
        for (Player member : floorMembers()) {
            if (member.alive()) preCredits.put(member, member.comboCredit);
        }
        Map<Mob, MobPreState> preMobStates = new IdentityHashMap<>();
        for (Mob mob : Dungeon.level.mobs) {
            if (!isHostileActive(mob)) continue;
            Set<Player> preContact = contactingPlayers(mob);
            Set<Player> preEngaged = engagedPlayers(mob);
            Player preChase = chaseTarget(mob);
            if (!preContact.isEmpty() || !preEngaged.isEmpty() || preChase != null) {
                preMobStates.put(mob, new MobPreState(mob.HP, mob.pos, mob.buffs().size(), preContact, preEngaged, preChase));
            }
        }

        List<Player> acted = new ArrayList<>(pending.size());
        Map<Player, Float> afterTimes = new IdentityHashMap<>();
        Map<Player, Float> spentTimes = new IdentityHashMap<>();
        Map<Mob, Set<Player>> mobHarmedBy = new IdentityHashMap<>();

        // 1. Execute all ready players in this simultaneous batch and tick each acting hero's personal buffs 1x.
        while (!pending.isEmpty()) {
            Player actor = pending.remove(0);
            if (!actor.alive() || incapacitated(actor)) continue;
            scheduler.authoritySetNow(batchStart);
            if (access(actor.hero).authorityTime() < batchStart) actor.hero.timeToNow();
            float heroBefore = access(actor.hero).authorityTime();

            Map<Mob, int[]> stepMobSnap = new IdentityHashMap<>();
            for (Mob mob : Dungeon.level.mobs) {
                if (mob.isAlive() && mob.alignment == Char.Alignment.ENEMY && mob.state != mob.PASSIVE) {
                    stepMobSnap.put(mob, new int[]{mob.HP, mob.pos, mob.buffs().size()});
                }
            }
            Wire.Action submitted = turn.actions.get(actor.seat.id);
            if (!submittedTurn(actor, submitted, turn.now)) {
                refreshVisionIfNeeded(floor, true);
                updateNotices();
                continue;
            }
            actor.lastActionAt = turn.now;
            FrameTrace.add(FrameTrace.Value.TURNS, 1);
            refreshVisionIfNeeded(floor, true);
            updateNotices();
            if (partyTravel.containsKey(floor) || vaultEscapes.containsKey(floor) || firstLiving() == null) {
                pending.clear();
                return true;
            }

            // Detect enemies directly attacked, damaged, debuffed, or displaced by this actor.
            if (submitted != null && submitted.command == Wire.Command.ATTACK && submitted.target > 0) {
                Actor target = Actor.findById(submitted.target);
                if (target instanceof Mob && ((Mob) target).alignment == Char.Alignment.ENEMY) {
                    mobHarmedBy.computeIfAbsent((Mob) target, ignored -> new HashSet<>()).add(actor);
                }
            }
            for (Map.Entry<Mob, int[]> entry : stepMobSnap.entrySet()) {
                Mob mob = entry.getKey();
                int[] before = entry.getValue();
                if (!mob.isAlive() || mob.HP < before[0] || mob.pos != before[1] || mob.buffs().size() > before[2]) {
                    mobHarmedBy.computeIfAbsent(mob, ignored -> new HashSet<>()).add(actor);
                }
            }

            float heroAfter = access(actor.hero).authorityTime();
            float spent = Math.max(0f, heroAfter - heroBefore);
            if (spent <= 1e-6f) continue;

            if (actor.alive()) {
                for (;;) {
                    Actor personal = scheduler.authorityNextMatching(heroAfter, a -> isPersonalHeroBuff(a, actor.hero));
                    if (personal == null) break;
                    if (++turn.iterations == MAX_ACTS_PER_RESOLUTION) {
                        throw new IllegalStateException("Personal buff timeline did not settle: " + personal.getClass().getName());
                    }
                    simulate(personal);
                    refreshVisionIfNeeded(floor, false);
                    updateNotices();
                    if (!actor.alive() || partyTravel.containsKey(floor) || vaultEscapes.containsKey(floor)) break;
                }
            }
            if (partyTravel.containsKey(floor) || vaultEscapes.containsKey(floor) || firstLiving() == null) {
                pending.clear();
                return true;
            }

            acted.add(actor);
            afterTimes.put(actor, heroAfter);
            spentTimes.put(actor, spent);
        }
        if (acted.isEmpty()) return true;

        // 2. Refresh hostile mob FOV & combat timers, then compute per-mob turn advance.
        refreshHostileMobFov();
        for (Player member : floorMembers()) {
            if (!member.alive() || !online.test(member.seat.id) || incapacitated(member)) continue;
            if (engagedWithAnyEnemy(member)) {
                if (member.combatEnteredAt == 0) member.combatEnteredAt = turn.now;
            } else {
                member.combatEnteredAt = 0;
                member.comboCredit = MAX_COMBO_CREDIT;
            }
        }

        Set<Player> actedSet = new HashSet<>(acted);
        int livingActed = 0;
        float maxSpent = 0f;
        for (Player a : acted) {
            if (a.alive()) livingActed++;
            float s = spentTimes.get(a);
            if (s > maxSpent) maxSpent = s;
        }

        Map<Mob, Float> mobDeltas = new IdentityHashMap<>();
        Map<Player, Integer> actorMaxSharedN = new IdentityHashMap<>();
        Map<Player, Set<Player>> actorSharedPeers = new IdentityHashMap<>();
        boolean anyEngagedMobTriggered = false;
        float maxTriggeredMobDelta = 0f;

        for (Mob mob : Dungeon.level.mobs) {
            if (!isHostileActive(mob)) continue;
            Set<Player> contactPlayers = contactingPlayers(mob);
            Set<Player> engagedPlayers = engagedPlayers(mob);
            Set<Player> harmers = mobHarmedBy.get(mob);
            if (contactPlayers.isEmpty() && engagedPlayers.isEmpty() && (harmers == null || harmers.isEmpty())) {
                continue;
            }

            Set<Player> candidates = new HashSet<>();
            if (!contactPlayers.isEmpty()) {
                // Attack contact mode: ONLY contacting players (and anyone who directly attacked/harmed this enemy)
                // participate in this enemy's turn budget; strolling allies never advance it.
                candidates.addAll(contactPlayers);
                if (harmers != null) {
                    for (Player h : harmers) if (h.alive()) candidates.add(h);
                }
            } else {
                Player postChase = chaseTarget(mob);
                MobPreState preState = preMobStates.get(mob);
                Player preChase = preState == null ? null : preState.chaseTarget;
                if (postChase != null || preChase != null) {
                    // Chase balance rule: when a hunting enemy is chasing a player, that player advances
                    // the enemy 1:1 (no free 1/n kiting speed boost even if teammates are idle in the bubble).
                    // Non-chased teammates strolling nearby do not advance the chasing enemy unless they attack it.
                    float chasedDelta = 0f;
                    for (Player a : acted) {
                        if (a == postChase || a == preChase) {
                            chasedDelta = Math.max(chasedDelta, spentTimes.get(a));
                        }
                    }
                    if (chasedDelta > 0f) {
                        float delta = Math.min(maxSpent, chasedDelta);
                        mobDeltas.put(mob, delta);
                        anyEngagedMobTriggered = true;
                        if (delta > maxTriggeredMobDelta) maxTriggeredMobDelta = delta;
                        continue;
                    }
                    if (harmers == null || harmers.isEmpty()) {
                        mobDeltas.put(mob, 0f);
                        continue;
                    }
                    candidates.addAll(engagedPlayers);
                    for (Player h : harmers) if (h.alive()) candidates.add(h);
                    Set<Player> harmContributors = new HashSet<>();
                    for (Player a : acted) if (harmers.contains(a)) harmContributors.add(a);
                    if (harmContributors.isEmpty()) {
                        mobDeltas.put(mob, 0f);
                        continue;
                    }
                    Set<Player> active = activeScope(candidates, harmContributors, turn.now);
                    int k = Math.max(1, active.size());
                    float delta = computeScopeDelta(harmContributors, k, spentTimes, preCredits, maxSpent);
                    mobDeltas.put(mob, delta);
                    anyEngagedMobTriggered = true;
                    if (delta > maxTriggeredMobDelta) maxTriggeredMobDelta = delta;
                    if (k >= 2) {
                        for (Player actor : harmContributors) {
                            int prev = actorMaxSharedN.getOrDefault(actor, 1);
                            if (k > prev) actorMaxSharedN.put(actor, k);
                            actorSharedPeers.computeIfAbsent(actor, ignored -> new HashSet<>()).addAll(active);
                        }
                    }
                    continue;
                }
                // Non-chasing approach/movement mode: use 1/n over players engaged with THIS enemy.
                candidates.addAll(engagedPlayers);
                if (harmers != null) {
                    for (Player h : harmers) if (h.alive()) candidates.add(h);
                }
            }

            Set<Player> contributors = new HashSet<>();
            for (Player a : acted) {
                if (candidates.contains(a)) contributors.add(a);
            }
            if (contributors.isEmpty()) {
                mobDeltas.put(mob, 0f);
                continue;
            }

            Set<Player> active = activeScope(candidates, contributors, turn.now);
            int k = Math.max(1, active.size());
            float delta = computeScopeDelta(contributors, k, spentTimes, preCredits, maxSpent);
            mobDeltas.put(mob, delta);
            anyEngagedMobTriggered = true;
            if (delta > maxTriggeredMobDelta) maxTriggeredMobDelta = delta;

            if (k >= 2) {
                for (Player actor : contributors) {
                    int prev = actorMaxSharedN.getOrDefault(actor, 1);
                    if (k > prev) actorMaxSharedN.put(actor, k);
                    actorSharedPeers.computeIfAbsent(actor, ignored -> new HashSet<>()).addAll(active);
                }
            }
        }

        // If an acting player killed the only engaged mob(s) in 1 hit, preserve their pre-kill scope for worldDelta.
        float killedMobDelta = 0f;
        if (!anyEngagedMobTriggered) {
            for (Map.Entry<Mob, MobPreState> entry : preMobStates.entrySet()) {
                Mob mob = entry.getKey();
                if (mob.isAlive()) continue;
                MobPreState pre = entry.getValue();
                Set<Player> base = !pre.contact.isEmpty() ? pre.contact : pre.engaged;
                Set<Player> candidates = new HashSet<>(base);
                Set<Player> harmers = mobHarmedBy.get(mob);
                if (harmers != null) {
                    for (Player h : harmers) if (h.alive()) candidates.add(h);
                }
                Set<Player> contributors = new HashSet<>();
                for (Player a : acted) if (candidates.contains(a)) contributors.add(a);
                if (contributors.isEmpty()) continue;
                Set<Player> active = activeScope(candidates, contributors, turn.now);
                int k = Math.max(1, active.size());
                float delta = computeScopeDelta(contributors, k, spentTimes, preCredits, maxSpent);
                if (delta > killedMobDelta) killedMobDelta = delta;
                if (k >= 2) {
                    for (Player actor : contributors) {
                        int prev = actorMaxSharedN.getOrDefault(actor, 1);
                        if (k > prev) actorMaxSharedN.put(actor, k);
                        actorSharedPeers.computeIfAbsent(actor, ignored -> new HashSet<>()).addAll(active);
                    }
                }
            }
        }

        // Apply comboCredit updates once per acting player in this batch.
        for (Player actor : acted) {
            float spent = spentTimes.get(actor);
            int k = actorMaxSharedN.getOrDefault(actor, 1);
            if (k <= 1) {
                actor.comboCredit = MAX_COMBO_CREDIT;
            } else {
                float preCredit = preCredits.getOrDefault(actor, MAX_COMBO_CREDIT);
                Set<Player> peers = actorSharedPeers.getOrDefault(actor, Collections.emptySet());
                if (preCredit > 1e-3f) {
                    float creditCost = spent * (1f - 1f / k);
                    actor.comboCredit = Math.max(0f, actor.comboCredit - creditCost);
                    float contribution = spent / k;
                    for (Player other : peers) {
                        if (other != actor && other.alive()) {
                            other.comboCredit = Math.min(MAX_COMBO_CREDIT, other.comboCredit + contribution);
                        }
                    }
                } else {
                    for (Player other : peers) {
                        if (other != actor && other.alive()) {
                            other.comboCredit = Math.min(MAX_COMBO_CREDIT, other.comboCredit + spent);
                        }
                    }
                }
            }
        }

        float worldDelta;
        if (anyEngagedMobTriggered) {
            worldDelta = Math.min(maxSpent, maxTriggeredMobDelta);
        } else if (killedMobDelta > 0f) {
            worldDelta = Math.min(maxSpent, killedMobDelta);
        } else {
            float peaceful = 0f;
            for (Player actor : acted) peaceful += spentTimes.get(actor) / Math.max(1, livingActed);
            worldDelta = Math.min(maxSpent, peaceful);
        }
        float worldTarget = snapTime(batchStart + worldDelta);

        // 3. Align acting heroes to worldTarget; freeze non-acting teammates, untouched/distant mobs, and distant blobs;
        //    delay slower-rate mobs by (worldDelta - mobDelta) so each mob advances by its exact computed delta.
        for (Player actor : acted) {
            float pullBack = worldTarget - afterTimes.get(actor);
            if (actor.alive() && Math.abs(pullBack) > 1e-6f) {
                access(actor.hero).authorityShiftTime(pullBack);
                scheduler.authorityShiftMatching(pullBack, a -> isPersonalHeroBuff(a, actor.hero));
            }
        }
        Set<Hero> frozenHeroes = new HashSet<>();
        int nonActingLiving = 0;
        for (Player other : floorMembers()) {
            if (actedSet.contains(other) || !other.alive()) continue;
            nonActingLiving++;
            if (!incapacitated(other)) frozenHeroes.add(other.hero);
        }

        Set<Mob> frozenMobs = new HashSet<>();
        Map<Mob, Float> mobExtraShifts = new IdentityHashMap<>();
        for (Mob mob : Dungeon.level.mobs) {
            Float delta = mobDeltas.get(mob);
            if (delta != null) {
                if (delta <= 1e-6f) {
                    frozenMobs.add(mob);
                } else if (worldDelta - delta > 1e-6f) {
                    mobExtraShifts.put(mob, worldDelta - delta);
                }
            } else if (nonActingLiving > 0 && anyEngagedMobTriggered) {
                boolean nearActor = false;
                for (Player actor : acted) {
                    if (actor.alive() && actor.fov() != null && mob.pos >= 0 && mob.pos < actor.fov().length
                            && actor.fov()[mob.pos] && Dungeon.level.distance(actor.hero.pos, mob.pos) <= COMBAT_BUBBLE_RANGE) {
                        nearActor = true;
                        break;
                    }
                }
                if (!nearActor) frozenMobs.add(mob);
            }
        }

        Set<Blob> frozenBlobs = new HashSet<>();
        if (nonActingLiving > 0) {
            for (Blob blob : Dungeon.level.blobs.values()) {
                if (blob.volume <= 0) continue;
                boolean nearAnyActor = false;
                for (Player actor : acted) {
                    if (actor.alive() && blobNear(blob, actor.hero.pos, Dungeon.level)) {
                        nearAnyActor = true;
                        break;
                    }
                }
                if (!nearAnyActor) frozenBlobs.add(blob);
            }
        }

        scheduler.authorityShiftMatching(worldDelta, candidate -> {
            if (candidate instanceof Hero) return frozenHeroes.contains(candidate);
            if (candidate instanceof Mob) return frozenMobs.contains(candidate);
            if (candidate instanceof Blob) return frozenBlobs.contains(candidate);
            if (candidate instanceof Buff) {
                Char target = ((Buff) candidate).target;
                if (target instanceof Hero) return frozenHeroes.contains(target) && isPersonalHeroBuff(candidate, (Hero) target);
                if (target instanceof Mob) return frozenMobs.contains(target);
            }
            return false;
        });
        if (!mobExtraShifts.isEmpty()) {
            for (Map.Entry<Mob, Float> entry : mobExtraShifts.entrySet()) {
                Mob mob = entry.getKey();
                float shift = entry.getValue();
                access(mob).authorityShiftTime(shift);
                scheduler.authorityShiftMatching(shift, candidate -> candidate instanceof Buff && ((Buff) candidate).target == mob);
            }
        }

        // 4. Reset clock to batchStart before advancing active mobs, local blobs, VFX/traps, and paralysis up to worldTarget.
        scheduler.authoritySetNow(batchStart);
        for (;;) {
            Actor next = scheduler.authorityNextMatching(worldTarget, candidate -> {
                if (candidate instanceof Hero) {
                    Player p = player((Hero) candidate);
                    return p != null && p.alive() && incapacitated(p) && online.test(p.seat.id);
                }
                if (candidate instanceof Mob) return !frozenMobs.contains(candidate);
                if (candidate instanceof Blob) return !frozenBlobs.contains(candidate);
                if (candidate instanceof Buff) {
                    Char target = ((Buff) candidate).target;
                    if (target instanceof Hero) return !isPersonalHeroBuff(candidate, (Hero) target);
                    if (target instanceof Mob) return !frozenMobs.contains(target);
                }
                return true;
            });
            if (next == null) break;
            if (++turn.iterations == MAX_ACTS_PER_RESOLUTION) {
                throw new IllegalStateException("Flow actor timeline did not settle on " + floor.depth + ":" + floor.branch
                        + ": " + next.getClass().getName() + " #" + next.id());
            }
            if (next instanceof Hero) {
                Player stunned = player((Hero) next);
                if (stunned != null) forcedTurn(stunned);
            } else {
                // Mid-batch safety guard: if a fast mob (e.g. Crab) moved into contact with a non-acting
                // teammate during this batch, freeze it before it can attack the non-acting teammate.
                if (next instanceof Mob && isHostileActive((Mob) next)) {
                    Mob mob = (Mob) next;
                    updateMobFov(mob);
                    Set<Player> midContact = contactingPlayers(mob);
                    if (!midContact.isEmpty()) {
                        boolean authorized = false;
                        for (Player p : midContact) {
                            if (actedSet.contains(p)) { authorized = true; break; }
                        }
                        if (!authorized) {
                            Set<Player> harmers = mobHarmedBy.get(mob);
                            if (harmers != null) {
                                for (Player h : harmers) {
                                    if (actedSet.contains(h)) { authorized = true; break; }
                                }
                            }
                        }
                        if (!authorized) {
                            frozenMobs.add(mob);
                            float remain = Math.max(0f, worldTarget - access(mob).authorityTime());
                            if (remain > 1e-6f) {
                                access(mob).authorityShiftTime(remain);
                                scheduler.authorityShiftMatching(remain,
                                        candidate -> candidate instanceof Buff && ((Buff) candidate).target == mob);
                            }
                            continue;
                        }
                    }
                }
                long start = FrameTrace.begin();
                try {
                    simulate(next);
                } finally {
                    FrameTrace.end(FrameTrace.Phase.HOST_ACTOR_SIM, start);
                }
            }
            refreshVisionIfNeeded(floor, false);
            updateNotices();
            if (partyTravel.containsKey(floor) || vaultEscapes.containsKey(floor) || firstLiving() == null) break;
        }
        scheduler.authoritySetNow(worldTarget);
        for (Player member : floorMembers()) {
            if (member.alive() && !incapacitated(member) && access(member.hero).authorityTime() < worldTarget) {
                member.hero.timeToNow();
            }
        }
        return true;
    }

    private static float snapTime(float value) {
        float nearest = Math.round(value);
        return Math.abs(value - nearest) < 1e-4f ? nearest : value;
    }

    private static boolean isPersonalHeroBuff(Actor actor, Hero hero) {
        return actor instanceof Buff && ((Buff) actor).target == hero
                && !(actor instanceof Paralysis || actor instanceof Frost
                || actor instanceof TimeStasis || actor instanceof TimekeepersHourglass.timeStasis);
    }

    private static boolean blobNear(Blob blob, int cell, Level level) {
        if (blob.volume <= 0 || blob.cur == null) return false;
        int w = level.width(), h = level.height();
        int cx = cell % w, cy = cell / w;
        int x0 = Math.max(0, cx - COMBAT_BUBBLE_RANGE), x1 = Math.min(w - 1, cx + COMBAT_BUBBLE_RANGE);
        int y0 = Math.max(0, cy - COMBAT_BUBBLE_RANGE), y1 = Math.min(h - 1, cy + COMBAT_BUBBLE_RANGE);
        for (int y = y0; y <= y1; y++) {
            int row = y * w;
            for (int x = x0; x <= x1; x++) {
                if (blob.cur[row + x] > 0) return true;
            }
        }
        return false;
    }

    private static boolean isHostileActive(Mob mob) {
        return mob != null && mob.isAlive() && mob.alignment == Char.Alignment.ENEMY
                && mob.state != mob.PASSIVE && mob.state != mob.SLEEPING;
    }

    private static void updateMobFov(Mob mob) {
        if (Dungeon.level == null) return;
        if (mob.fieldOfView == null || mob.fieldOfView.length != Dungeon.level.length()) {
            mob.fieldOfView = new boolean[Dungeon.level.length()];
        }
        Dungeon.level.updateFieldOfView(mob, mob.fieldOfView);
    }

    private void refreshHostileMobFov() {
        if (Dungeon.level == null) return;
        for (Mob mob : Dungeon.level.mobs) {
            if (isHostileActive(mob)) updateMobFov(mob);
        }
    }

    /** True when mob is actively engaged in combat with player (sleeping/passive mobs never lock combat). */
    private static boolean engagedWith(Player player, Mob mob) {
        if (!player.alive() || !mob.isAlive() || mob.alignment != Char.Alignment.ENEMY || mob.state == mob.PASSIVE) {
            return false;
        }
        boolean[] fov = player.fov();
        boolean playerSees = fov != null && mob.pos >= 0 && mob.pos < fov.length && fov[mob.pos] && mob.invisible <= 0;
        if (mob.state == mob.HUNTING) {
            Authority.MobAccess access = (Authority.MobAccess) mob;
            if (access.authorityEnemy() == player.hero) return true;
            if (playerSees) return true;
            return access.authorityEnemySeen() && mob.fieldOfView != null
                    && player.hero.pos >= 0 && player.hero.pos < mob.fieldOfView.length
                    && mob.fieldOfView[player.hero.pos] && player.hero.invisible <= 0;
        }
        return mob.state != mob.SLEEPING && playerSees
                && Dungeon.level.distance(player.hero.pos, mob.pos) <= COMBAT_BUBBLE_RANGE;
    }

    /** True when mob is in attack contact with player (can directly attack player on its turn). */
    private static boolean contacting(Player player, Mob mob) {
        if (!isHostileActive(mob) || !engagedWith(player, mob)) return false;
        if (player.hero.invisible > 0 || mob.isCharmedBy(player.hero)) return false;
        if (mob.fieldOfView == null || player.hero.pos < 0 || player.hero.pos >= mob.fieldOfView.length
                || !mob.fieldOfView[player.hero.pos]) return false;
        return ((Authority.MobAccess) mob).authorityCanAttack(player.hero);
    }

    private Set<Player> contactingPlayers(Mob mob) {
        Set<Player> result = new HashSet<>();
        for (Player member : floorMembers()) {
            if (member.alive() && online.test(member.seat.id) && contacting(member, mob)) {
                result.add(member);
            }
        }
        return result;
    }

    /** Returns the living online hero this hunting mob is actively chasing, or null when not chasing a hero. */
    private Player chaseTarget(Mob mob) {
        if (!isHostileActive(mob) || mob.state != mob.HUNTING) return null;
        if (mob.buff(Amok.class) != null || mob.buff(Terror.class) != null || mob.buff(Dread.class) != null) return null;
        Hero nearest = Authority.nearest(mob, true);
        if (nearest != null) {
            Player target = player(nearest);
            if (target != null && target.alive() && online.test(target.seat.id)) return target;
        }
        Char enemy = ((Authority.MobAccess) mob).authorityEnemy();
        if (enemy instanceof Hero && enemy.isAlive()) {
            Player target = player((Hero) enemy);
            if (target != null && target.alive() && online.test(target.seat.id)) return target;
        }
        return null;
    }

    private Set<Player> engagedPlayers(Mob mob) {
        Set<Player> result = new HashSet<>();
        for (Player member : floorMembers()) {
            if (member.alive() && online.test(member.seat.id) && !incapacitated(member) && engagedWith(member, mob)) {
                result.add(member);
            }
        }
        return result;
    }

    private Set<Player> activeScope(Set<Player> candidates, Set<Player> contributors, long now) {
        Set<Player> active = new HashSet<>(contributors);
        for (Player candidate : candidates) {
            if (!candidate.alive() || incapacitated(candidate)) continue;
            long lastSeen = Math.max(candidate.lastActionAt, candidate.combatEnteredAt);
            if (lastSeen == 0 || now - lastSeen < COMBAT_IDLE_NANOS) {
                active.add(candidate);
            }
        }
        return active;
    }

    private static float computeScopeDelta(Set<Player> contributors, int n,
                                           Map<Player, Float> spentTimes, Map<Player, Float> preCredits, float maxSpent) {
        float delta = 0f;
        for (Player actor : contributors) {
            float spent = spentTimes.get(actor);
            if (n <= 1) {
                delta += spent;
            } else if (preCredits.getOrDefault(actor, MAX_COMBO_CREDIT) > 1e-3f) {
                delta += spent / n;
            } else {
                delta += spent;
            }
        }
        return Math.min(maxSpent, delta);
    }

    private boolean engagedWithAnyEnemy(Player player) {
        if (!player.alive() || Dungeon.level == null) return false;
        for (Mob mob : Dungeon.level.mobs) {
            if (engagedWith(player, mob)) return true;
        }
        return false;
    }

    private boolean queueGroupTravel(List<Player> pending, Map<Integer, Wire.Action> actions, boolean combatRound,
                                     Wire.Command command) {
        int votes = 0;
        Player lead = null;
        LevelTransition stairs = null;
        for (Player player : pending) {
            Wire.Action action = actions.get(player.seat.id);
            if (player.queuedStep == action) continue; // An automatic step is not a vote to travel.
            if (action.command != command && action.command != Wire.Command.NATIVE_CELL) continue;
            try (Authority.Scope member = authority.route(player)) {
                if (validate(player, action) != null) continue;
                LevelTransition requested;
                if (action.command == Wire.Command.NATIVE_CELL) {
                    requested = reachableGroupStairs(player, action.target);
                    if (requested == null || direction(requested) != direction(command)) continue;
                    player.hero.checkVisibleMobs();
                    try {
                        if (!player.hero.handle(action.target)) continue;
                        // Beside single-cell stairs in combat, vanilla selects Move; this is still a vote.
                        if (!(player.hero.curAction instanceof HeroAction.LvlTransition
                                || player.hero.curAction instanceof HeroAction.Move)) continue;
                    } finally {
                        player.hero.curAction = null;
                    }
                } else {
                    requested = transitionFor(player.hero, direction(command));
                }
                if (stairs != null && stairs != requested) continue;
                votes++;
                stairs = requested;
                lead = player(traveler(player.hero, stairs));
            }
            if (!combatRound) break;
        }
        if (lead == null || combatRound && votes != pending.size()) return false;
        transitions.put(lead, stairs);
        return true;
    }

    private LevelTransition reachableGroupStairs(Player player, int cell) {
        if (graveAt(player, cell) != null) return null;
        Level level = Dungeon.level;
        LevelTransition stairs = level.getTransition(cell);
        return stairs != null && player.fov()[cell] && !level.plants.containsKey(cell) && teamAtTransition(stairs)
                && transitionError(traveler(player.hero, stairs), stairs) == null ? stairs : null;
    }

    private LevelTransition groupStairs(Player player, int cell) {
        LevelTransition stairs = reachableGroupStairs(player, cell);
        // In peace, a mob, a heap, or an interactable door takes precedence over stairs.
        if (stairs == null || Actor.findChar(cell) instanceof Mob || Dungeon.level.heaps.get(cell) != null) return null;
        int terrain = Dungeon.level.map[cell];
        return terrain == Terrain.ALCHEMY || terrain == Terrain.LOCKED_DOOR || terrain == Terrain.HERO_LKD_DR
                || terrain == Terrain.CRYSTAL_DOOR || terrain == Terrain.LOCKED_EXIT ? null : stairs;
    }

    private boolean forcedTurn(Player player) {
        Hero hero = player.hero;
        Authority.ActorAccess access = access(hero);
        float time = access.authorityTime();
        player.queuedStep = null;
        stopAutomaticAction(player);
        try (Authority.Scope member = authority.route(player)) {
            hero.curAction = hero.lastAction = null;
            access.authorityBegin();
            try {
                access.authorityAct();
            } finally {
                access.authorityEnd();
            }
        }
        return access.authorityTime() > time;
    }

    private boolean submittedTurn(Player player, Wire.Action action, long now) {
        boolean automaticStep = player.queuedStep == action;
        AutoAction continuation = automaticStep ? player.automatic : null;
        player.queuedStep = null;
        if (automaticStep) {
            // Another actor may have invalidated this step since the server queued it.
            if (continuation == null || !canContinue(player, continuation)) {
                stopAutomaticAction(player);
                return false;
            }
            player.automatic = null;
        } else {
            stopAutomaticAction(player);
        }
        if (semantic(action.command)) return semanticTurn(player, action, continuation, now);
        Hero hero = player.hero;
        float time = access(hero).authorityTime();
        int pos = hero.pos;
        playerTurn(player, action);
        return access(hero).authorityTime() > time || hero.pos != pos;
    }

    private static boolean semantic(Wire.Command command) {
        return command == Wire.Command.NATIVE_CELL || command == Wire.Command.ITEM_ACTION
                || command == Wire.Command.REST || command == Wire.Command.SEARCH || command == Wire.Command.PROMPT_RESPONSE
                || command == Wire.Command.ACTIVATE_SKILL || command == Wire.Command.OFFER_GIFT
                || command == Wire.Command.REVIVE || command == Wire.Command.CANCEL
                || command == Wire.Command.FOLLOW || command == Wire.Command.GOTO_CELL
                || command == Wire.Command.SWAP;
    }

    private boolean semanticTurn(Player player, Wire.Action action, AutoAction continuation, long now) {
        Hero hero = player.hero;
        Authority.ActorAccess access = access(hero);
        try (Authority.Scope member = authority.route(player)) {
            String error = validate(player, action);
            if (error != null) {
                if (continuation != null && continuation.cellAction == null) hero.resting = false;
                rejectedActions.put(player.seat.id, error);
                return false;
            }
            float time = access.authorityTime();
            int pos = hero.pos;
            Item owned = action.command == Wire.Command.ITEM_ACTION ? item(player, action.target) : null;
            boolean travelPrompt = action.command == Wire.Command.NATIVE_CELL && Dungeon.level.pit[action.target]
                        && graveAt(player, action.target) == null
                    || mode == Wire.Mode.GROUP && owned instanceof EscapeCrystal
                    || action.command == Wire.Command.PROMPT_RESPONSE && player.prompt.collectiveTravel;
            access.authorityBegin();
            try (Authority.Scope intent = Authority.semanticIntent(() -> {
                if (finishRequested == null) finishRequested = player;
            }); Authority.Scope capture = RoomPrompts.capture(request -> openPrompt(player, request, travelPrompt, action.openerId))) {
                hero.curAction = null;
                hero.resting = continuation != null && continuation.grave == null && continuation.follow == null
                        && continuation.cellAction == null;
                switch (action.command) {
                    case NATIVE_CELL:
                        if (continuation != null && continuation.follow != null) {
                            followTeammate(player, continuation, now);
                        } else {
                            Grave grave = continuation == null ? graveAt(player, action.target) : continuation.grave;
                            if (grave == null) nativeCell(player, action.target, continuation, now);
                            else if (atGrave(player, grave)) confirmRevival(player, grave);
                            else approachGrave(player, continuation == null ? new AutoAction(grave, true) : continuation, now);
                        }
                        break;
                    case FOLLOW:
                        startFollowing(player, players.get(action.target), now);
                        break;
                    case GOTO_CELL:
                        gotoCellStep(player, continuation != null ? continuation : new AutoAction(action.target), now);
                        break;
                    case SWAP:
                        swapTeammate(player, players.get(action.target));
                        break;
                    case CANCEL:
                        stopAutomaticAction(player);
                        break;
                    case ITEM_ACTION:
                        String token = offeredAction(player, action, owned);
                        if (token == null) rejectedActions.put(player.seat.id, "That item no longer offers this action");
                        else {
                            player.prompt = null; // An allowed replacement invalidates the previous selector ID.
                            ((Authority.ItemAccess) owned).authorityExecute(hero, token);
                        }
                        break;
                    case OFFER_GIFT:
                        selectGift(player, players.get(action.target));
                        break;
                    case REVIVE:
                        if (continuation == null) confirmRevival(player, grave(action.target));
                        else spendRevivalTurn(player, continuation);
                        break;
                    case ACTIVATE_SKILL:
                        if (!RoomActionIndicator.activate(action.target)) RoomActionIndicator.unavailable();
                        break;
                    case REST:
                        if (continuation == null && action.target == 1) hero.checkVisibleMobs();
                        int restInterrupts = interrupts(hero);
                        if (continuation == null) hero.rest(action.target == 1);
                        else hero.act(); // Vanilla spends subsequent rest ticks and can interrupt them.
                        if (hero.resting) {
                            continueAfterStep(player, continuation != null ? continuation : new AutoAction(null, 1, null, 0), restInterrupts, now, 1f);
                        }
                        break;
                    case SEARCH:
                        hero.search(true);
                        break;
                    case PROMPT_RESPONSE:
                        RoomPrompts.Request request = player.prompt.action;
                        player.prompt = null;
                        Integer choice = action.target == 0 ? null : action.target - 1;
                        request.respond(choice, request.kind == RoomPrompts.Kind.ITEM && action.target > 0
                                ? item(player, action.target) : null);
                        break;
                    default:
                        throw new AssertionError(action.command);
                }
            } catch (Authority.PresentationRequired blocked) {
                rejectedActions.put(player.seat.id, blocked.getMessage());
            } finally {
                if (owned != null && !owned.usesTargeting && player.prompt != null) player.prompt.openerId = 0;
                hero.curAction = hero.lastAction = null;
                if (player.automatic == null || player.automatic.cellAction != null || player.automatic.follow != null) hero.resting = false;
                access.authorityEnd();
            }
            boolean advanced = access.authorityTime() > time || hero.pos != pos;
            if (hero.pos != pos && activeMovedIntoCells != null) activeMovedIntoCells.add(hero.pos);
            if (advanced) GameEvents.turn(hero);
            return advanced;
        }
    }

    private Grave grave(int seat) {
        Player player = players.get(seat);
        return player == null ? null : player.grave;
    }

    private boolean visibleGrave(Player player, Grave grave) {
        return grave != null && player.alive() && players.get(grave.owner.seat.id) == grave.owner
                && grave.owner.grave == grave && !grave.owner.alive() && grave.owner.floor == player.floor
                && seesCell(player.seat.id, player.floor, grave.cell);
    }

    private Grave graveAt(Player player, int cell) {
        for (Player member : player.floor.members) {
            Grave grave = member.grave;
            if (grave != null && grave.cell == cell && visibleGrave(player, grave)) return grave;
        }
        return null;
    }

    private static boolean atGrave(Player player, Grave grave) {
        return player.floor.level.adjacent(player.hero.pos, grave.cell);
    }

    private PathFinder.Path gravePath(Player player, Grave grave) {
        Level level = Dungeon.level;
        boolean[] passable = routeTerrain(player, false);
        passable[grave.cell] = false;
        PathFinder.buildDistanceMap(player.hero.pos, passable);
        int best = -1, distance = Integer.MAX_VALUE;
        for (int offset : PathFinder.NEIGHBOURS8) {
            int cell = grave.cell + offset;
            if (level.insideMap(cell) && level.adjacent(grave.cell, cell) && passable[cell]
                    && PathFinder.distance[cell] < distance) {
                best = cell;
                distance = PathFinder.distance[cell];
            }
        }
        return best < 0 ? null : PathFinder.find(player.hero.pos, best, passable);
    }

    private void approachGrave(Player player, AutoAction approach, long now) {
        if (!visibleGrave(player, approach.grave)) return;
        PathFinder.Path path = gravePath(player, approach.grave);
        if (path == null) {
            rejectedActions.put(player.seat.id, "There is no path to the tombstone");
            return;
        }
        Hero hero = player.hero;
        if (approach.nextStepAt == 0) hero.checkVisibleMobs();
        int from = hero.pos, interruptsBefore = interrupts(hero), hpBefore = hero.HP;
        int step = path.getFirst();
        hero.curAction = new HeroAction.Move(step);
        ((Authority.HeroAccess) hero).authorityContinueAction();
        if (hero.pos != from && hero.pos == step && hero.HP >= hpBefore) continueAfterStride(player, approach, interruptsBefore, now, from);
    }

    private boolean canRevive(Player player, Grave grave) {
        return !player.hero.rooted && visibleGrave(player, grave) && atGrave(player, grave);
    }

    private void confirmRevival(Player player, Grave grave) {
        RoomPrompts.Request request = RoomPrompts.optionRequest(player.hero, null,
                "Revive " + grave.owner.seat.name + "?",
                "Reviving this teammate takes " + REVIVAL_TURNS + " turns.",
                new String[]{"Revive", "Cancel"}, choice -> {
                    if (choice != null && choice == 0 && canRevive(player, grave)) {
                        spendRevivalTurn(player, new AutoAction(grave, false));
                    }
                });
        player.prompt = new PendingPrompt(++nextPrompt, player.floor, request, () -> canRevive(player, grave));
    }

    private void spendRevivalTurn(Player player, AutoAction automatic) {
        // A ritual costs one real turn even under effects that replace Hero.spendConstant.
        player.hero.fixTime(-Actor.TICK);
        automatic.turnsLeft--;
        continueAfterStep(player, automatic, interrupts(player.hero), System.nanoTime(), 1f);
    }

    private void revive(Player rescuer, Grave grave) {
        int[] cells = arrivalCells(Dungeon.level, grave.cell, 1, null, true);
        if (cells == null) {
            rejectedActions.put(rescuer.seat.id, "There is no free tile near that tombstone");
            return;
        }
        Player owner = grave.owner;
        Hero hero = owner.hero;
        try (Authority.Scope member = authority.route(owner)) {
            hero.pos = cells[0];
            hero.HP = hero.HT;
            ((Authority.HeroAccess) hero).authorityClearFloorState();
            hero.fixTime(access(hero).authorityTime());
            Actor.add(hero);
            hero.live();
            MagicalHolster holster = hero.belongings.getItem(MagicalHolster.class);
            for (Item item : hero.belongings) {
                if (item instanceof EquipableItem && item.isEquipped(hero)) ((EquipableItem) item).activate(hero);
                else if (item instanceof Wand) {
                    if (holster != null && holster.contains(item)) ((Wand) item).charge(hero, MagicalHolster.HOLSTER_SCALE_FACTOR);
                    else ((Wand) item).charge(hero);
                }
            }
            hero.updateHT(false);
            hero.HP = Math.max(1, Math.round(hero.HT * REVIVAL_HP_RATIO));
            Buff.prolong(hero, Cripple.class, REVIVAL_CRIPPLE_TURNS);
            Buff.prolong(hero, Paralysis.class, REVIVAL_PARALYSIS_TURNS);
        }
        owner.grave = null;
        refreshVision(owner.floor);
        notices.add(owner.seat.name + " was revived by " + rescuer.seat.name + ".");
    }

    private void openPrompt(Player player, RoomPrompts.Request request, boolean collectiveTravel, int openerId) {
        if (request.options != null && request.options.length > Wire.MAX_PROMPT_OPTIONS) {
            Authority.requirePresentation("This prompt has too many options");
        }
        player.prompt = new PendingPrompt(++nextPrompt, player.floor, request);
        player.prompt.collectiveTravel = collectiveTravel;
        player.prompt.openerId = openerId;
    }

    private void nativeCell(Player player, int cell, AutoAction continuation, long now) {
        Hero hero = player.hero;
        Level level = Dungeon.level;
        if (continuation == null) hero.checkVisibleMobs();
        Char occupant = player.fov()[cell] ? Actor.findChar(cell) : null;
        Player teammate = occupant instanceof Hero ? player((Hero) occupant) : null;
        if (continuation != null && !validNativeTarget(player, continuation)) return;
        if (teammate != null && teammate != player) {
            // Explicit adjacent swaps use SWAP; distant teammate clicks use FOLLOW/GOTO_CELL.
            // If two players target the same cell (or a teammate stepped onto this cell in-flight),
            // cancel the second player's action instead of triggering an accidental swap or follow.
            stopAutomaticAction(player);
            return;
        }
        if (continuation != null) {
            hero.curAction = continuation.cellAction;
            if (hero.curAction instanceof HeroAction.Move && activeMovedIntoCells != null) {
                PathFinder.Path path = ((Authority.HeroAccess) hero).authorityPath();
                int nextStep = path != null && !path.isEmpty() ? path.getFirst() : cell;
                if (activeMovedIntoCells.contains(nextStep) && Actor.findChar(nextStep) instanceof Hero) {
                    stopAutomaticAction(player);
                    return;
                }
            }
        } else if (!hero.handle(cell)) {
            return;
        }
        HeroAction action = hero.curAction;
        if (action instanceof HeroAction.LvlTransition) {
            LevelTransition stairs = Dungeon.level.getTransition(cell);
            if (stairs.inside(hero.pos)) {
                String error = transitionError(hero, stairs);
                if (error != null || mode == Wire.Mode.GROUP) {
                    rejectedActions.put(player.seat.id, error != null ? error : "The party must agree and gather at these stairs");
                    return;
                }
                hero.spendAndNextConstant(Actor.TICK);
                transitions.put(player, stairs);
                return;
            }
            hero.curAction = new HeroAction.Move(cell);
        } else if (continuation == null && !(action instanceof HeroAction.Move) && !player.fov()[cell]) {
            // Vanilla can resolve live interactables at a remembered cell; don't disclose them through fog.
            hero.curAction = new HeroAction.Move(cell);
        }
        int before = hero.pos, beforeInterrupts = interrupts(hero);
        HeroAction selected = hero.curAction;
        Heap heap = continuation == null && heapAction(selected) ? Dungeon.level.heaps.get(cell) : null;
        Heap.Type heapType = heap == null ? null : heap.type;
        Item heapItem = heap == null ? null : heap.peek();
        int terrain = continuation == null ? Dungeon.level.map[cell] : 0;
        if (continuation == null) hero.act();
        else ((Authority.HeroAccess) hero).authorityContinueAction();
        if (teammate != null && teammate != player && hero.pos == cell && teammate.hero.pos == before) {
            stopAutomaticAction(teammate);
        }
        // Only retain a successful approach. Once vanilla executes the interaction (or stops),
        // don't resolve the click again, even when interacting moved the hero.
        if (hero.curAction == selected && hero.pos != before
                && (!(selected instanceof HeroAction.Move) || hero.pos != cell)) {
            if (continuation != null) continueAfterStride(player, continuation, beforeInterrupts, now, before);
            else if (heap == null || heap.type == heapType && heap.peek() == heapItem) {
                continueAfterStride(player, new AutoAction(selected, cell, heap, terrain), beforeInterrupts, now, before);
            }
        }
    }

    private boolean canFollow(Player player, Player leader) {
        return leader != null && leader != player && player.alive() && leader.alive()
                && online.test(leader.seat.id) && leader.floor == player.floor && leader.hero.invisible <= 0;
    }

    private PathFinder.Path followPath(Player player, Player leader) {
        Level level = Dungeon.level;
        boolean[] passable = routeTerrain(player, false);
        int leaderPos = leader.hero.pos;
        passable[leaderPos] = false;
        PathFinder.buildDistanceMap(player.hero.pos, passable);
        int best = -1, distance = Integer.MAX_VALUE;
        for (int offset : PathFinder.NEIGHBOURS8) {
            int cell = leaderPos + offset;
            if (level.insideMap(cell) && level.adjacent(leaderPos, cell) && passable[cell]
                    && PathFinder.distance[cell] < distance) {
                best = cell;
                distance = PathFinder.distance[cell];
            }
        }
        return best < 0 ? null : PathFinder.find(player.hero.pos, best, passable);
    }

    private void startFollowing(Player player, Player leader, long now) {
        if (player.hero.rooted) {
            rejectedActions.put(player.seat.id, "You are rooted");
            return;
        }
        if (!canFollow(player, leader)) {
            rejectedActions.put(player.seat.id, "You can only swap with an available teammate on an adjacent walkable tile");
            return;
        }
        PathFinder.Path path = followPath(player, leader);
        if (path == null) {
            rejectedActions.put(player.seat.id, "There is no path to that teammate");
            return;
        }
        RoomEffects.log("Following %s.", leader.seat.name);
        followTeammate(player, new AutoAction(leader), now);
    }

    private void followTeammate(Player player, AutoAction follow, long now) {
        if (!canFollow(player, follow.follow)) return;
        Hero hero = player.hero;
        if (Dungeon.level.adjacent(hero.pos, follow.follow.hero.pos)) {
            continueAfterStep(player, follow, interrupts(hero), now, 1f);
            return;
        }
        PathFinder.Path path = followPath(player, follow.follow);
        if (path == null) return;
        if (follow.nextStepAt == 0) hero.checkVisibleMobs();
        int from = hero.pos, interruptsBefore = interrupts(hero), hpBefore = hero.HP;
        int step = path.getFirst();
        hero.curAction = new HeroAction.Move(step);
        ((Authority.HeroAccess) hero).authorityContinueAction();
        if (hero.pos != from && hero.pos == step && hero.HP >= hpBefore) {
            continueAfterStride(player, follow, interruptsBefore, now, from);
        }
    }

    private boolean canSwap(Player player, Player teammate) {
        if (teammate == null || teammate == player || !player.alive() || !teammate.alive()
                || !online.test(teammate.seat.id) || teammate.floor != player.floor || teammate.prompt != null) {
            return false;
        }
        Level level = Dungeon.level;
        Hero hero = player.hero;
        int target = teammate.hero.pos;
        return level.adjacent(hero.pos, target) && player.fov()[target] && teammate.hero.invisible <= 0
                && !level.pit[hero.pos] && !level.pit[target] && level.passable[hero.pos] && level.passable[target];
    }

    private void swapTeammate(Player player, Player teammate) {
        if (!canSwap(player, teammate)) {
            rejectedActions.put(player.seat.id, "You can only swap with an available teammate on an adjacent walkable tile");
            return;
        }
        Hero hero = player.hero;
        int before = hero.pos;
        int target = teammate.hero.pos;
        hero.curAction = new HeroAction.Interact(teammate.hero);
        hero.act();
        if (hero.pos == target && teammate.hero.pos == before) {
            stopAutomaticAction(teammate);
        }
    }

    private PathFinder.Path gotoPath(Player player, int destination) {
        Level level = Dungeon.level;
        Hero hero = player.hero;
        if (!cell(destination) || hero.pos == destination) return null;
        Char occupant = player.fov()[destination] ? Actor.findChar(destination) : null;
        if (occupant instanceof Hero && occupant != hero) {
            if (level.adjacent(hero.pos, destination)) return null;
            boolean[] passable = routeTerrain(player, false);
            passable[destination] = false;
            PathFinder.buildDistanceMap(hero.pos, passable);
            int best = -1, distance = Integer.MAX_VALUE;
            for (int offset : PathFinder.NEIGHBOURS8) {
                int cell = destination + offset;
                if (level.insideMap(cell) && level.adjacent(destination, cell) && passable[cell]
                        && PathFinder.distance[cell] < distance) {
                    best = cell;
                    distance = PathFinder.distance[cell];
                }
            }
            return best < 0 ? null : PathFinder.find(hero.pos, best, passable);
        }
        return movePath(player, destination);
    }

    private void gotoCellStep(Player player, AutoAction automatic, long now) {
        Hero hero = player.hero;
        Level level = Dungeon.level;
        int target = automatic.target;
        if (!cell(target) || hero.pos == target) return;
        Char occupant = player.fov()[target] ? Actor.findChar(target) : null;
        if (occupant instanceof Hero && occupant != hero && level.adjacent(hero.pos, target)) {
            return; // Arrived adjacent to the teammate standing at that position; never swap.
        }
        PathFinder.Path path = gotoPath(player, target);
        if (path == null || path.isEmpty()) return;
        int step = path.getFirst();
        if (activeMovedIntoCells != null && activeMovedIntoCells.contains(step) && Actor.findChar(step) instanceof Hero) {
            return; // Another player just moved into our step cell; cancel cleanly.
        }
        if (automatic.nextStepAt == 0) hero.checkVisibleMobs();
        int from = hero.pos, interruptsBefore = interrupts(hero), hpBefore = hero.HP;
        hero.curAction = new HeroAction.Move(step);
        ((Authority.HeroAccess) hero).authorityContinueAction();
        if (hero.pos != from && hero.pos == step && hero.pos != target && hero.HP >= hpBefore) {
            Char afterOcc = player.fov()[target] ? Actor.findChar(target) : null;
            if (!(afterOcc instanceof Hero && afterOcc != hero && level.adjacent(hero.pos, target))) {
                continueAfterStride(player, automatic, interruptsBefore, now, from);
            }
        }
    }

    private static boolean heapAction(HeroAction action) {
        return action instanceof HeroAction.PickUp || action instanceof HeroAction.OpenChest || action instanceof HeroAction.Buy;
    }

    private static boolean validNativeTarget(Player player, AutoAction automatic) {
        HeroAction action = automatic.cellAction;
        if (action instanceof HeroAction.Move) return true;
        if (action instanceof HeroAction.Interact || action instanceof HeroAction.Attack) {
            Char target = action instanceof HeroAction.Interact ? ((HeroAction.Interact) action).ch
                    : ((HeroAction.Attack) action).target;
            return target instanceof Mob && target.isAlive() && Actor.findById(target.id()) == target
                    && cell(target.pos) && player.fov()[target.pos] && target.invisible <= 0
                    && ((Mob) target).heroShouldInteract() == (action instanceof HeroAction.Interact);
        }
        int target = automatic.target;
        if (!player.fov()[target]) return false;
        if (heapAction(action)) {
            Heap heap = Dungeon.level.heaps.get(target);
            return heap != null && heap == automatic.heap && !heap.hidden && heap.type == automatic.heapType
                    && heap.peek() != null && (automatic.heapItem == null || heap.peek() == automatic.heapItem);
        }
        if (action instanceof HeroAction.Mine && player.hero.belongings.getItem(Pickaxe.class) == null) return false;
        return Dungeon.level.map[target] == automatic.terrain;
    }

    private void playerTurn(Player player, Wire.Action action) {
        Hero hero = player.hero;
        Authority.ActorAccess access = access(hero);
        try (Authority.Scope member = authority.route(player)) {
            boolean stairAction = action.command == Wire.Command.DESCEND || action.command == Wire.Command.ASCEND;
            String error = validate(player, action);
            if (action.command == Wire.Command.ATTACK && error != null) {
                // A simultaneous attack may already have killed the target. Don't substitute a wait.
                rejectedActions.put(player.seat.id, error);
                return;
            }
            if (action.command == Wire.Command.MOVE && activeMovedIntoCells != null
                    && activeMovedIntoCells.contains(action.target) && Actor.findChar(action.target) instanceof Hero) {
                return; // Another player moved onto this tile first; cancel cleanly without spending a turn.
            }
            boolean valid = (!stairAction || mode == Wire.Mode.SPLIT) && error == null;
            access.authorityBegin();
            try {
                hero.curAction = null;
                hero.resting = false;
                if (!valid || action.command == Wire.Command.WAIT) {
                    GameEvents.turn(hero);
                    hero.rest(false);
                } else {
                    switch (action.command) {
                        case ASCEND:
                        case DESCEND:
                            LevelTransition stairs = transitionFor(hero, direction(action.command));
                            GameEvents.turn(hero);
                            hero.spendAndNextConstant(Actor.TICK);
                            transitions.put(player, stairs);
                            break;
                        case MOVE:
                            int terrain = Dungeon.level.map[action.target];
                            hero.curAction = terrain == Terrain.LOCKED_DOOR || terrain == Terrain.CRYSTAL_DOOR || terrain == Terrain.LOCKED_EXIT
                                    ? new HeroAction.Unlock(action.target) : new HeroAction.Move(action.target);
                            int moveBefore = hero.pos;
                            access.authorityAct();
                            if (hero.pos != moveBefore && activeMovedIntoCells != null) activeMovedIntoCells.add(hero.pos);
                            break;
                        case ATTACK:
                            Mob target = enemy(player, action.target);
                            hero.curAction = target.heroShouldInteract()
                                    ? new HeroAction.Interact(target) : new HeroAction.Attack(target);
                            access.authorityAct();
                            break;
                        default:
                            throw new AssertionError(action.command);
                    }
                }
            } finally {
                hero.curAction = hero.lastAction = null;
                access.authorityEnd();
            }
        }
    }

    private void simulate(Actor actor) {
        Player player = firstLivingOrSeat();
        if (actor instanceof Buff && ((Buff) actor).target instanceof Hero) {
            Player owner = player((Hero) ((Buff) actor).target);
            if (owner == null || !owner.alive()) {
                ((Buff) actor).detach();
                return;
            }
            player = owner;
        } else if (actor instanceof Mob) {
            Mob mob = (Mob) actor;
            if (!mob.isAlive()) return;
            try (Authority.Scope member = authority.route(player)) {
                if (mob.fieldOfView == null) mob.fieldOfView = new boolean[Dungeon.level.length()];
                Dungeon.level.updateFieldOfView(mob, mob.fieldOfView);
                Hero nearest = Authority.nearest(mob, true);
                Char priorEnemy = ((Authority.MobAccess) mob).authorityEnemy();
                if (nearest == null && priorEnemy instanceof Hero && priorEnemy.isAlive()
                        && (activeFloor == null || Actor.findById(priorEnemy.id()) == priorEnemy)) nearest = (Hero) priorEnemy;
                if (nearest == null) nearest = Authority.nearest(mob, false);
                if (nearest != null) player = player(nearest);
            }
        }
        try (Authority.Scope member = authority.route(player)) {
            Authority.ActorAccess access = access(actor);
            if (access.authorityTime() < Actor.now()) actor.timeToNow();
            float time = access.authorityTime();
            access.authorityBegin();
            try {
                FrameTrace.add(FrameTrace.Value.ACTORS_RUN, 1);
                access.authorityAct();
                if (access.authorityTime() <= time && Actor.findById(actor.id()) == actor) {
                    // Some actors spend the routed hero's cooldown. An idle teammate may be
                    // behind this floor clock, so adding a tick to the result can still stall.
                    actor.timeToNow();
                    actor.fixTime(-Actor.TICK);
                }
            } finally {
                access.authorityEnd();
            }
        }
    }

    private LevelWorldContext floor(int depth, int branch) {
        long key = ((long) branch << 32) | (depth & 0xffffffffL);
        return floors.computeIfAbsent(key, unused -> new LevelWorldContext(depth, branch, Dungeon.seed));
    }

    private Iterable<Player> floorMembers() {
        return activeFloor == null ? players.values() : activeFloor.members;
    }

    private Authority.Scope mount(LevelWorldContext context) {
        if (context == null) return () -> { };
        Authority.Scope scope = context.mount(authority, scheduler, mode == Wire.Mode.SPLIT);
        activeFloor = context;
        return () -> {
            activeFloor = null;
            scope.close();
        };
    }

    private void generateFloor(LevelWorldContext floor, Player lead) {
        if (floor.level != null) return;
        try (Authority.Scope mounted = mount(floor); Authority.Scope member = authority.route(lead)) {
            Level level;
            try (Authority.Scope balance = authority.generateFloorBalance()) {
                level = Dungeon.newLevel();
            }
            floor.level = Dungeon.level = level;
            PathFinder.setMapSize(level.width(), level.height());
            List<Mob> mobs = new ArrayList<>(level.mobs);
            mobs.sort(Comparator.comparingInt(mob -> mob.pos));
            for (Mob mob : mobs) {
                Authority.bind(mob);
                Actor.add(mob);
                if (mob instanceof Goo) floor.goo = (Goo) mob;
            }
            for (Mob mob : mobs) mob.restoreEnemy();
            for (Blob blob : level.blobs.values()) Actor.add(blob);
            for (Heap heap : level.heaps.valueList()) Authority.bind(heap);
            level.addRespawner();
        }
    }

    private void arrive(Player player, LevelWorldContext floor, int cell) {
        Level level = floor.level;
        player.floor = floor;
        player.fog = player.memories.computeIfAbsent(floor, ignored -> new Fog(level));
        floor.members.add(player);
        floor.rosterChanged = true;
        Hero hero = player.hero;
        hero.pos = cell;
        hero.fieldOfView = player.directFov();
        hero.viewDistance = hero.buff(Light.class) == null ? level.viewDistance : Math.max(Light.DISTANCE, level.viewDistance);
        try (Authority.Scope member = authority.route(player)) {
            Actor.add(hero); // Actor.add offsets the hero's and their buffs' relative delay by this floor's clock.
            if (level instanceof RegisteredLevel) ((RegisteredLevel) level).entered(hero);
        }
    }

    private String requestTravel(Hero hero, Authority.Travel kind, int cell) {
        LevelWorldContext source = activeFloor;
        Player lead = hero == null || source == null ? null : player(hero);
        if (lead == null || !lead.alive()) return "You cannot travel";
        PartyTravel queued = partyTravel.get(source);
        if (queued != null) {
            if (kind != Authority.Travel.FALL) return "The party is already leaving this floor";
            if (queued.kind == Authority.Travel.FALL) return null;
        }

        boolean passage = kind == Authority.Travel.PASSAGE;
        Level level = source.level;
        if (level instanceof VaultLevel) return "Use the escape crystal to leave the vault";
        if (!passage && (source.depth >= 26 || cell < 0 || cell >= level.length())) {
            return "There is no floor below this fall";
        }
        if (kind == Authority.Travel.JUMP && (hero.rooted || hero.paralysed > 0 || !level.adjacent(hero.pos, cell)
                || !level.pit[cell] || level.solid[cell] || Actor.findChar(cell) != null
                || !(lead.fov()[cell] || lead.visited()[cell] || lead.mapped()[cell]))) {
            return "That jump is no longer available";
        }
        if (passage && (!Dungeon.interfloorTeleportAllowed() || hero.buff(AscensionChallenge.class) != null)) {
            return "Passage cannot be used on this floor";
        }
        int depth = passage ? Math.max(1, source.depth - 1 - (source.depth - 2) % 5)
                : FloorRoutes.fallDepth(source.depth, source.branch);
        int branch = passage ? 0 : source.branch;
        if (depth == source.depth && !passage) return "There is no floor beneath the chasm";
        LevelWorldContext destination = floors.get(((long) branch << 32) | (depth & 0xffffffffL));
        if (passage && destination != null && destination.level != null && destination.level.locked) {
            return "The Passage destination is sealed";
        }

        List<Player> travelers = new ArrayList<>(source.members.size());
        travelers.add(lead);
        for (Player teammate : source.members) {
            if (teammate == lead || !teammate.alive()) continue;
            if (kind != Authority.Travel.FALL && online.test(teammate.seat.id) && level.distance(hero.pos, teammate.hero.pos) > 1) {
                return passage ? "Gather your teammates before reading Passage" : "Gather your teammates before jumping";
            }
            if (passage && (hasAmulet(teammate.hero) || teammate.hero.buff(AscensionChallenge.class) != null)) {
                return "Passage cannot carry an ascending hero or Amulet bearer";
            }
            travelers.add(teammate);
        }
        boolean intoPit = !passage && level instanceof RegularLevel && ((RegularLevel) level).room(cell) instanceof WeakFloorRoom;
        partyTravel.put(source, new PartyTravel(lead, travelers, kind, depth, branch, -1, intoPit));
        return null;
    }

    private String requestTransit(Hero hero, int depth, int branch, int cell) {
        LevelWorldContext source = activeFloor;
        Player lead = hero == null || source == null ? null : player(hero);
        if (lead == null || !lead.alive() || lead.floor != source) return "You cannot travel";
        if (partyTravel.containsKey(source)) return "The party is already leaving this floor";
        if (!FloorRoutes.canTravel(depth, branch) || cell < -1) return "Unknown transit destination";
        if (!Dungeon.interfloorTeleportAllowed() || hero.buff(AscensionChallenge.class) != null) {
            return "Transit cannot be used on this floor";
        }
        List<Player> travelers = new ArrayList<>();
        travelers.add(lead);
        if (mode == Wire.Mode.GROUP) {
            for (Player teammate : source.members) {
                if (teammate == lead || !teammate.alive()) continue;
                if (online.test(teammate.seat.id) && source.level.distance(hero.pos, teammate.hero.pos) > 1) return "Gather your teammates before traveling";
                if (hasAmulet(teammate.hero) || teammate.hero.buff(AscensionChallenge.class) != null) {
                    return "Transit cannot carry an ascending hero or Amulet bearer";
                }
                travelers.add(teammate);
            }
        }
        partyTravel.put(source, new PartyTravel(lead, travelers, Authority.Travel.SCRIPTED, depth, branch, cell, false));
        return null;
    }

    private void transferParty(LevelWorldContext source, PartyTravel travel) {
        List<Player> travelers = travel.travelers;
        travelers.removeIf(player -> player.floor != source || !player.alive() || !source.members.contains(player));
        if (travelers.isEmpty()) return;
        Player lead = travelers.get(0);
        boolean passage = travel.kind == Authority.Travel.PASSAGE;
        boolean scripted = travel.kind == Authority.Travel.SCRIPTED;
        boolean controlled = passage || scripted;
        if (travel.kind != Authority.Travel.FALL && lead != travel.lead) return;

        int depth = travel.depth, branch = travel.branch;
        int requestedCell = travel.cell;
        if (ModRuntime.events().hasListeners(Events.LevelTransition.class)) {
            try (Authority.Scope mounted = mount(source); Authority.Scope member = authority.route(lead)) {
                Events.LevelTransition event = GameEvents.levelTransition(lead.hero, depth, branch);
                if (event != null) {
                    if (event.cancelled()) {
                        rejectTravel(lead, "Travel was cancelled");
                        return;
                    }
                    if (depth != event.toDepth() || branch != event.toBranch()) requestedCell = -1;
                    depth = event.toDepth();
                    branch = event.toBranch();
                    if (!FloorRoutes.canTravel(depth, branch)) {
                        rejectTravel(lead, "Unknown transit destination");
                        return;
                    }
                }
            }
        }
        LevelWorldContext destination = floor(depth, branch);
        generateFloor(destination, lead);
        int[] cells;
        try (Authority.Scope mounted = mount(destination)) {
            Level level = destination.level;
            if (controlled && level.locked) {
                rejectTravel(lead, passage ? "The Passage destination is sealed" : "The transit destination is sealed");
                return;
            }
            int target = scripted && requestedCell >= 0 ? requestedCell : level.entrance();
            if (scripted && (target < 0 || target >= level.length() || !level.passable[target] || level.pit[target]
                    || level.invalidHeroPos(target) || level.traps.get(target) != null
                    || !canClaim(Actor.findChar(target), source == destination ? travelers : null))) {
                rejectTravel(lead, "The transit destination cell is not available");
                return;
            }
            cells = controlled ? arrivalCells(level, target, travelers.size(),
                    source == destination ? travelers : null, true) : fallArrivalCells(level, travel.intoPit, travelers.size());
            if (cells == null) {
                rejectTravel(lead, "There is no free space for the party to land");
                return;
            }
        }

        try (Authority.Scope mounted = mount(source)) {
            try (Authority.Scope member = authority.route(lead)) {
                Dungeon.updateLevelExplored();
            }
            for (Player player : travelers) {
                transitions.remove(player); // Any stair intent was for the floor they are leaving.
                if (travel.intoPit) {
                    try (Authority.Scope member = authority.route(player)) {
                        Notes.remove(Notes.Landmark.DISTANT_WELL);
                    }
                }
                depart(player);
            }
            refreshVision(source);
        }
        try (Authority.Scope mounted = mount(destination)) {
            for (int i = 0; i < travelers.size(); i++) {
                Player player = travelers.get(i);
                arrive(player, destination, cells[i]);
                player.arrival = controlled ? "RETURN" : "FALL";
            }
            if (!controlled) {
                for (Player player : travelers) {
                    if (!player.alive()) continue;
                    try (Authority.Scope member = authority.route(player)) {
                        Chasm.heroLand();
                    }
                }
            }
            applyAscensionOnArrival(destination, travelers);
            refreshVision(destination);
            updateNotices();
        }
        notices.add(passage ? "The party used Passage to reach floor " + destination.depth + "."
                : scripted ? "Arrived on floor " + destination.depth + "." : "The party fell to floor " + destination.depth + ".");
    }

    private static int[] fallArrivalCells(Level level, boolean intoPit, int count) {
        if (intoPit && level instanceof RegularLevel) {
            for (Room room : ((RegularLevel) level).rooms()) {
                if (!(room instanceof PitRoom)) continue;
                for (Point point : room.getPoints()) {
                    int cell = level.pointToCell(point);
                    if (!level.passable[cell] || level.pit[cell] || level.invalidHeroPos(cell)
                            || Actor.findChar(cell) != null || level.traps.get(cell) != null) continue;
                    int[] cells = arrivalCells(level, cell, count, null, true);
                    if (cells != null) return cells;
                }
            }
        }
        // Prefer a vanilla respawn anchor; avoid fallCell's unbounded retries on a crowded resident floor.
        int[] cells = arrivalCells(level, level.randomRespawnCell(null), count, null, true);
        if (cells == null) cells = arrivalCells(level, level.entrance(), count, null, true);
        if (cells != null) return cells;
        boolean[] seen = new boolean[level.length()];
        for (int cell = 0; cell < level.length(); cell++) {
            if (seen[cell] || !level.passable[cell] || level.pit[cell] || level.invalidHeroPos(cell)) continue;
            cells = arrivalCells(level, cell, count, null, true, seen);
            if (cells != null) return cells;
        }
        return null;
    }

    /** Defer migrations until all due floors have settled, so arrivals never get a second turn in this tick. */
    void finishTransitions() {
        if (transitions.isEmpty() && partyTravel.isEmpty() && vaultEscapes.isEmpty() && finishRequested == null) return;
        try (Authority.Scope world = authority.enter()) {
            if (partyLost) return;
            Player winner = finishRequested;
            if (winner != null && winner.alive() && hasAmulet(winner.hero)) {
                try (Authority.Scope mounted = mount(winner.floor)) {
                    win(winner, false);
                }
                return;
            }
            for (Map.Entry<LevelWorldContext, PartyTravel> entry : partyTravel.entrySet()) {
                transferParty(entry.getKey(), entry.getValue());
            }
            for (VaultEscape escape : vaultEscapes.values()) {
                if (escape.lead.alive()) transfer(escape.lead, escape.stairs, escape);
            }
            for (Map.Entry<Player, LevelTransition> entry : transitions.entrySet()) {
                if (partyWon) break;
                Player player = entry.getKey();
                if (player.alive()) transfer(player, entry.getValue(), null);
            }
        } finally {
            transitions.clear();
            partyTravel.clear();
            vaultEscapes.clear();
            confirmedVaultEntries.clear();
            confirmedAscensions.clear();
            finishRequested = null;
        }
    }

    String takeTransitionError(int seat) { return rejectedTransitions.remove(seat); }

    private void transfer(Player lead, LevelTransition stairs, VaultEscape escape) {
        LevelWorldContext source = lead.floor;
        Hero hero = lead.hero;
        List<Player> travelers = new ArrayList<>(Wire.MAX_PLAYERS);
        travelers.add(lead);
        boolean vaultEntry = vaultEntrance(source.level, stairs);
        boolean beginAscent;
        try (Authority.Scope mounted = mount(source); Authority.Scope member = authority.route(lead)) {
            boolean stillAtStairs = mode == Wire.Mode.SPLIT
                    ? Dungeon.level.getTransition(hero.pos) == stairs : teamAtTransition(stairs);
            String error = escape == null
                    ? stillAtStairs ? transitionError(hero, stairs) : "The stairs are no longer usable"
                    : Imp.Quest.isCompleted() || !hero.belongings.contains(escape.crystal)
                        || escape.reward != null && !hero.belongings.contains(escape.reward) ? "The vault escape is no longer available" : null;
            if (error != null) {
                rejectTravel(lead, error);
                return;
            }
            if (stairs.type == LevelTransition.Type.SURFACE) {
                win(lead, true);
                return;
            }
            if (vaultEntry && !confirmedVaultEntries.remove(lead, stairs)) {
                offerVaultEntry(lead, stairs);
                return;
            }
            beginAscent = startsAscension(hero, stairs);
            if (beginAscent && !confirmedAscensions.remove(lead, stairs)) {
                offerAscension(lead, stairs);
                return;
            }
            if (mode == Wire.Mode.GROUP) {
                for (Player player : source.members) if (player != lead && player.alive()) travelers.add(player);
            }
            if (escape != null) {
                for (Player traveler : travelers) {
                    if (!RoomVault.hasStash(traveler.hero.belongings.getItem(EscapeCrystal.class))) {
                        rejectTravel(lead, "A traveler is missing their vault stash");
                        return;
                    }
                }
            }
            LevelTransition resolved = GameEvents.transition(hero, source.level, stairs);
            if (resolved == null) {
                rejectTravel(lead, "Travel was cancelled");
                return;
            }
            if (!FloorRoutes.canTravel(resolved.destDepth, resolved.destBranch)
                    || resolved.destDepth == source.depth && resolved.destBranch == source.branch) {
                rejectTravel(lead, "Unknown transit destination");
                return;
            }
            stairs = resolved;
            Dungeon.updateLevelExplored();
        }

        LevelWorldContext destination = floor(stairs.destDepth, stairs.destBranch);
        generateFloor(destination, lead);
        int[] cells;
        try (Authority.Scope mounted = mount(destination)) {
            LevelTransition landing = destinationTransition(source, destination.level, stairs);
            if (landing == null) {
                rejectTravel(lead, "The destination has no matching stairs");
                return;
            }
            if (destination.level.locked || !openLanding(destination.level, landing)) {
                rejectTravel(lead, "The destination stairs are sealed");
                return;
            }
            cells = arrivalCells(destination.level, landing.cell(), travelers.size());
            if (cells == null) {
                rejectTravel(lead, "There is no free space by the destination stairs");
                return;
            }
        }

        try (Authority.Scope mounted = mount(source)) {
            if (beginAscent) {
                for (Player traveler : travelers) {
                    try (Authority.Scope member = authority.route(traveler)) {
                        Buff.affect(traveler.hero, AscensionChallenge.class);
                        traveler.highestAscent = source.depth;
                    }
                }
                if (Statistics.highestAscent == 0) Statistics.highestAscent = source.depth;
                notices.add(lead.seat.name + " began the Amulet's Ascension challenge.");
            }
            try (Authority.Scope member = authority.route(lead)) {
                if (mineEntrance(source.level, stairs)) Blacksmith.Quest.start();
                if (source.level instanceof MiningLevel && !Blacksmith.Quest.completed()) Blacksmith.Quest.complete();
            }
            if (vaultEntry || escape != null) {
                for (Player player : travelers) {
                    try (Authority.Scope member = authority.route(player)) {
                        if (vaultEntry) RoomVault.enter(player.hero);
                        else RoomVault.restore(player.hero.belongings.getItem(EscapeCrystal.class),
                                player == lead ? RoomVault.takeOneReward(escape.reward) : null, escape.score);
                    }
                }
                if (escape != null) {
                    try (Authority.Scope member = authority.route(lead)) {
                        Imp.Quest.complete(escape.score);
                    }
                }
            }
            for (Player player : travelers) depart(player);
            refreshVision(source);
        }
        try (Authority.Scope mounted = mount(destination)) {
            for (int i = 0; i < travelers.size(); i++) {
                Player player = travelers.get(i);
                arrive(player, destination, cells[i]);
                player.arrival = direction(stairs) == Wire.Stair.DOWN ? "DESCEND" : "ASCEND";
            }
            applyAscensionOnArrival(destination, travelers);
            refreshVision(destination);
        }
        if (mode == Wire.Mode.GROUP) {
            String verb = direction(stairs) == Wire.Stair.DOWN ? " descended to floor " : " ascended to floor ";
            notices.add("The party" + verb + destination.depth + (destination.branch == 0 ? "." : " (branch " + destination.branch + ")."));
        }
    }

    private static LevelTransition destinationTransition(LevelWorldContext source, Level level, LevelTransition from) {
        // Level.getTransition(Type) falls back to an unrelated entrance if no matching type exists.
        for (LevelTransition landing : level.transitions) {
            if (landing.type == from.destType && landing.destDepth == source.depth && landing.destBranch == source.branch
                    && landing.destType == from.type) return landing;
        }
        return null;
    }

    private void rejectTravel(Player lead, String message) {
        if (mode == Wire.Mode.GROUP) notices.add(message);
        else rejectedTransitions.put(lead.seat.id, message);
    }

    private void win(Player winner, boolean ascended) {
        // Do not call Dungeon.win or switch scenes: those are solo rankings/UI operations.
        try (Authority.Scope member = authority.route(winner)) {
            Dungeon.updateLevelExplored();
            Statistics.gameWon = true;
            Statistics.ascended = ascended;
        }
        partyWon = true;
        notices.add(winner.seat.name + (ascended ? " brought the Amulet to the surface!" : " claimed victory with the Amulet!"));
    }

    private void applyAscensionOnArrival(LevelWorldContext floor, List<Player> travelers) {
        for (Player player : travelers) {
            AscensionChallenge curse = player.hero.buff(AscensionChallenge.class);
            if (curse == null || !player.alive()) continue;
            int roomBest = Statistics.highestAscent;
            int personalBest = player.highestAscent;
            boolean prepare = !floor.ascentPrepared && floor.depth < personalBest;
            List<Mob> residents = prepare ? new ArrayList<>(floor.level.mobs) : List.of();
            try (Authority.Scope member = authority.route(player)) {
                Statistics.highestAscent = personalBest;
                RoomAscension.levelSwitch(curse, prepare);
                player.highestAscent = Statistics.highestAscent;
                if (prepare) {
                    floor.ascentPrepared = true;
                    // Vanilla rebuilds the actor registry at this point. Our floor is live:
                    // unregister just the residents discarded by vanilla's reset.
                    for (Mob mob : residents) {
                        if (!floor.level.mobs.contains(mob) && Actor.findById(mob.id()) == mob) {
                            for (Buff buff : mob.buffs()) access(buff).authorityUnregister();
                            access(mob).authorityUnregister();
                        }
                    }
                }
                curse.saySwitch();
            } finally {
                Statistics.highestAscent = roomBest == 0 ? player.highestAscent : Math.min(roomBest, player.highestAscent);
            }
        }
    }

    private void depart(Player player) {
        Hero hero = player.hero;
        try (Authority.Scope member = authority.route(player)) {
            if (Dungeon.level instanceof RegisteredLevel) ((RegisteredLevel) Dungeon.level).exited(hero);
            Level.beforeTransition();
            hero.interrupt();
            hero.curAction = hero.lastAction = null;
            ((Authority.HeroAccess) hero).authorityClearFloorState();
            com.shatteredpixel.shatteredpixeldungeon.ui.QuickSlotButton.lastTarget = null;
            unregisterForTravel(hero);
            for (Buff buff : hero.buffs()) unregisterForTravel(buff);
            player.fog.statics.leaving(Dungeon.level, player.fov(), null);
            Arrays.fill(player.fov(), false);
        }
        leave(player);
    }

    private static void leave(Player player) {
        stopAutomaticAction(player);
        player.queuedStep = null;
        player.prompt = null;
        player.giftGeneration++;
        LevelWorldContext floor = player.floor;
        floor.members.remove(player);
        floor.rosterChanged = true;
        for (Mob mob : floor.level.mobs) ((Authority.MobAccess) mob).authorityForgetEnemy(player.hero);
        for (Player other : floor.members) if (other.target == player.hero) other.target = null;
    }

    private static void unregisterForTravel(Actor actor) {
        float time = access(actor).authorityTime();
        actor.fixTime(Math.min(time, Actor.now()));
        access(actor).authorityUnregister();
    }

    private void startFloor(Player lead, int depth) {
        LevelWorldContext initial = floor(depth, 0);
        generateFloor(initial, lead);
        try (Authority.Scope mounted = mount(initial)) {
            int[] cells = arrivalCells(initial.level, initial.level.entrance(), players.size());
            if (cells == null) throw new IllegalStateException("No free initial spawn tile");
            int i = 0;
            for (Player player : players.values()) arrive(player, initial, cells[i++]);
            refreshVision(initial);
        }
    }


    private static int[] arrivalCells(Level level, int center, int count) {
        return arrivalCells(level, center, count, null, false);
    }

    private static int[] arrivalCells(Level level, int center, int count, List<Player> relocating, boolean validatePosition) {
        return arrivalCells(level, center, count, relocating, validatePosition, null);
    }

    private static int[] arrivalCells(Level level, int center, int count, List<Player> relocating,
                                      boolean validatePosition, boolean[] explored) {
        if (center < 0 || center >= level.length()) return null;
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        boolean[] seen = explored == null ? new boolean[level.length()] : explored;
        int[] cells = new int[count];
        int found = 0;
        queue.add(center);
        seen[center] = true;
        while (!queue.isEmpty()) {
            int cell = queue.remove();
            if (level.passable[cell] && !level.pit[cell] && level.traps.get(cell) == null
                    && (!validatePosition || !level.invalidHeroPos(cell)) && canClaim(Actor.findChar(cell), relocating)) {
                cells[found++] = cell;
                if (found == count) return cells;
            }
            for (int neighbor : PathFinder.NEIGHBOURS8) {
                int next = cell + neighbor;
                if (level.insideMap(next) && level.adjacent(cell, next) && !seen[next] && level.passable[next]
                        && !level.pit[next] && (!validatePosition || !level.invalidHeroPos(next))) {
                    seen[next] = true;
                    queue.add(next);
                }
            }
        }
        return null;
    }

    private static boolean canClaim(Char occupant, List<Player> relocating) {
        if (occupant == null) return true;
        if (relocating != null) for (Player player : relocating) if (player.hero == occupant) return true;
        return false;
    }

    /** Exact, reusable inputs to vanilla Level.updateFieldOfView. A mob moving on an
     * ordinary floor doesn't affect hero sight. Under mind vision or linked ally sight,
     * those same moves (and births, deaths and hidden mimics) must be observed at once. */
    static final class SightInputs {
        private Level lastLevel;
        private int[] terrain, values = new int[32];
        private boolean[] blocking, discoverable;
        private int size, used;
        private boolean dirty;

        private void add(int value) {
            if (used == values.length) values = Arrays.copyOf(values, used * 2);
            dirty |= value != values[used];
            values[used++] = value;
        }

        boolean changed(LevelWorldContext floor, Authority authority) {
            Level level = floor.level;
            dirty = lastLevel != level;
            used = 0;
            if (dirty || terrain.length != level.length()) {
                lastLevel = level;
                blocking = level.losBlocking.clone();
                terrain = level.map.clone();
                discoverable = level.discoverable.clone();
                dirty = true;
            } else {
                // Direct writes by vanilla actors/mod callbacks need no notification hook.
                if (!Arrays.equals(terrain, level.map)) {
                    System.arraycopy(level.map, 0, terrain, 0, terrain.length);
                    dirty = true;
                }
                if (!Arrays.equals(blocking, level.losBlocking)) {
                    System.arraycopy(level.losBlocking, 0, blocking, 0, blocking.length);
                    dirty = true;
                }
                if (!Arrays.equals(discoverable, level.discoverable)) {
                    System.arraycopy(level.discoverable, 0, discoverable, 0, discoverable.length);
                    dirty = true;
                }
            }

            boolean trackMobs = false, trackHeaps = false, smokeBlocks = false;
            if (level instanceof MiningLevel) add(Blacksmith.Quest.Type());
            add(floor.members.size());
            for (Player player : floor.members) {
                Hero hero = player.hero;
                add(player.seat.id);
                add(player.alive() ? hero.pos : -1);
                if (!player.alive()) continue;
                add(BuffHooks.view(hero));
                add(hero.alignment.ordinal());
                add(hero.subClass.ordinal());
                add(hero.pointsInTalent(Talent.FARSIGHT));
                add(hero.buff(Blindness.class) != null || hero.buff(Shadows.class) != null ? 1 : 0);
                add(hero.buff(MagicalSight.class) != null ? 1 : 0);
                int senses = hero.pointsInTalent(Talent.HEIGHTENED_SENSES);
                add(senses);
                trackMobs |= senses > 0;
                boolean divine = hero.buff(DivineSense.DivineSenseTracker.class) != null;
                add(divine ? hero.pointsInTalent(Talent.DIVINE_SENSE) : -1);
                if (divine) add(hero.heroClass.ordinal());
                trackMobs |= divine;
                int eye = -1;
                EyeOfNewt trinket = hero.belongings.getItem(EyeOfNewt.class);
                if (trinket != null) {
                    try (Authority.Scope member = authority.route(player)) { eye = trinket.buffedLvl(); }
                }
                add(eye);
                trackMobs |= eye >= 0;
                smokeBlocks |= hero.alignment != Char.Alignment.ALLY;
                boolean awareness = hero.buff(Awareness.class) != null;
                add(awareness ? 1 : 0);
                trackHeaps |= awareness;

                // These buffs can carry multiple independent positions/actor IDs.
                if (hero.buff(MindVision.class) != null) {
                    int distance = 1;
                    for (MindVision b : hero.buffs(MindVision.class)) distance = Math.max(distance, b.distance);
                    add(distance);
                    trackMobs = true;
                } else add(0);
                trackMobs |= addMarkedCells(hero) || awareness;
            }
            if (trackHeaps) {
                add(level.heaps.size);
                for (Heap heap : level.heaps.values()) add(heap.pos);
            }
            Blob smoke = level.blobs.get(SmokeScreen.class);
            if (smokeBlocks && smoke != null && smoke.volume > 0) {
                for (int density : smoke.cur) add(density > 0 ? 1 : 0);
            }
            for (Mob mob : level.mobs) {
                boolean linked = mob instanceof WandOfWarding.Ward || mob instanceof WandOfRegrowth.Lotus
                        || mob instanceof SpiritHawk.HawkAlly || mob.buff(PowerOfMany.PowerBuff.class) != null;
                if (linked) {
                    trackMobs = true;
                    add(mob.id());
                    add(mob.buff(DivineSense.DivineSenseTracker.class) != null ? 1 : 0);
                    if (mob.fieldOfView != null) for (boolean cell : mob.fieldOfView) add(cell ? 1 : 0);
                }
            }
            if (trackMobs) for (Mob mob : level.mobs) {
                add(mob.id());
                add(mob.pos);
                add(mob.isAlive() ? 1 : 0);
                add(Char.hasProp(mob, Char.Property.OBJECT) || mob instanceof Mimic
                        && mob.alignment == Char.Alignment.NEUTRAL && ((Mimic) mob).stealthy() ? 1 : 0);
            }
            dirty |= used != size;
            size = used;
            return dirty;
        }

        private boolean addMarkedCells(Hero hero) {
            int start = used;
            if (hero.buff(TalismanOfForesight.CharAwareness.class) != null) {
                for (TalismanOfForesight.CharAwareness b : hero.buffs(TalismanOfForesight.CharAwareness.class)) {
                    Actor actor = Actor.findById(b.charID);
                    if (actor instanceof Char && ((Char) actor).isAlive() && !Char.hasProp((Char) actor, Char.Property.OBJECT)) {
                        add(b.charID);
                        add(((Char) actor).pos);
                    }
                }
            }
            add(-1);
            if (hero.buff(TalismanOfForesight.HeapAwareness.class) != null) {
                for (TalismanOfForesight.HeapAwareness b : hero.buffs(TalismanOfForesight.HeapAwareness.class)) {
                    if (b.depth == Dungeon.depth && b.branch == Dungeon.branch) add(b.pos);
                }
            }
            if (hero.buff(RevealedArea.class) != null) {
                for (RevealedArea b : hero.buffs(RevealedArea.class)) {
                    if (b.depth == Dungeon.depth && b.branch == Dungeon.branch) add(b.pos);
                }
            }
            add(-1);
            return used > start + 2;
        }
    }

    /** Recompute sight for the mounted floor, then update each seat's explored memory. */
    void refreshVision(LevelWorldContext floor) {
        refreshVisionIfNeeded(floor, true);
    }

    private void refreshVisionIfNeeded(LevelWorldContext floor, boolean forced) {
        long start = FrameTrace.begin();
        try {
            refreshVisionMounted(floor, forced);
        } finally {
            FrameTrace.end(FrameTrace.Phase.HOST_VISION, start);
        }
    }

    private void refreshVisionMounted(LevelWorldContext floor, boolean forced) {
        // Sample even when forced, so subsequent automatic actors compare with the
        // floor we actually observed, including arrivals, revivals and talent upgrades.
        if (!floor.sightInputs.changed(floor, authority) && !forced) {
            // Preserve native exploration side effects without raycasting: new drops
            // become seen and e.g. Foresight can map tiles outside the shared FOV.
            for (Heap heap : floor.level.heaps.values()) {
                if (!heap.seen && floor.sharedVision[heap.pos]) heap.seen = true;
            }
            for (Player player : floor.members) player.fog.rememberTerrain(floor.level, false);
            return;
        }
        FrameTrace.add(FrameTrace.Value.VISION_REFRESHES, 1);
        observeFloor(floor);
    }

    private void observeFloor(LevelWorldContext floor) {
        Level level = floor.level;
        boolean[] shared = floor.sharedVision;
        if (shared == null) shared = floor.sharedVision = new boolean[level.length()];
        else Arrays.fill(shared, false);
        for (Player player : floor.members) {
            if (!player.alive()) continue;
            try (Authority.Scope member = authority.route(player)) {
                Dungeon.observe();
                boolean[] direct = player.directFov();
                for (int i = 0; i < shared.length; i++) shared[i] |= direct[i];
            }
        }
        for (Player player : floor.members) {
            Fog fog = player.fog;
            try (Authority.Scope member = authority.route(player)) {
                fog.statics.leaving(level, fog.fov, shared);
                System.arraycopy(shared, 0, fog.fov, 0, shared.length);
                fog.rememberTerrain(level, true);
                fog.statics.observe(player, level);
            }
        }
    }

    WorldMirror mirror(int seat) {
        Player player = players.get(seat);
        if (closed || player == null) throw new IllegalArgumentException("Unknown seat");
        try (Authority.Scope world = authority.enter(); Authority.Scope mounted = mount(player.floor);
             Authority.Scope member = authority.route(player)) {
            prepareMirrorItemIds(player);
            return mirrorMounted(player);
        }
    }

    private WorldMirror mirrorMounted(Player player) {
        long start = FrameTrace.begin();
        try {
            FrameTrace.add(FrameTrace.Value.MIRROR_CAPTURES, 1);
            return WorldMirror.capture(player, floorMembers(), player.fog.remembered, player.fog.statics,
                    player.fog.metadata, player.mirrorItemIds);
        } finally {
            FrameTrace.end(FrameTrace.Phase.HOST_MIRROR_CAPTURE, start);
        }
    }

    private static void prepareMirrorItemIds(Player player) {
        int count = 0;
        for (Item item : player.hero.belongings) addMirrorItemId(player, count++, itemId(player, item));
        finishMirrorItemIds(player, count);
    }

    private static int itemId(Player player, Item item) {
        Integer id = player.ids.get(item);
        if (id == null) player.ids.put(item, id = player.nextItem++);
        return id;
    }

    private static void addMirrorItemId(Player player, int index, int id) {
        int[] ids = player.itemIdScratch;
        if (index == ids.length) player.itemIdScratch = ids = Arrays.copyOf(ids, ids.length * 2);
        ids[index] = id;
    }

    private static void finishMirrorItemIds(Player player, int count) {
        int[] ids = player.itemIdScratch;
        int[] old = player.mirrorItemIds;
        if (old.length == count) {
            int i = 0;
            while (i < count && old[i] == ids[i]) i++;
            if (i == count) return;
        }
        player.mirrorItemIds = Arrays.copyOf(ids, count);
    }

    static final class Publication {
        final Wire.Snapshot snapshot;
        final WorldMirror mirror;
        final Wire.Prompt prompt;

        Publication(Wire.Snapshot snapshot, WorldMirror mirror, Wire.Prompt prompt) {
            this.snapshot = snapshot;
            this.mirror = mirror;
            this.prompt = prompt;
        }
    }

    Publication publication(int seat, int revision, int round, boolean combat, int remainingMillis,
                            Map<Integer, Wire.Decision> decisions, Map<Integer, Integer> waitRounds,
                            Map<Integer, Wire.Action> actions, boolean captureMirror, int lastPromptId, Wire.Snapshot previous) {
        return publication(seat, revision, round, combat, remainingMillis, decisions, waitRounds,
                Collections.emptyMap(), Collections.emptyMap(), actions, captureMirror, lastPromptId, previous);
    }

    Publication publication(int seat, int revision, int round, boolean combat, int remainingMillis,
                            Map<Integer, Wire.Decision> decisions, Map<Integer, Integer> waitRounds,
                            Map<Integer, Integer> memberRemaining, Map<Integer, Wire.Activity> clientActivities,
                            Map<Integer, Wire.Action> actions, boolean captureMirror, int lastPromptId, Wire.Snapshot previous) {
        Player player = players.get(seat);
        if (closed || player == null) throw new IllegalArgumentException("Unknown seat");
        try (Authority.Scope world = authority.enter(); Authority.Scope mounted = mount(player.floor);
             Authority.Scope member = authority.route(player)) {
            boolean prepareMirror = captureMirror || authority.hasPendingEffects(player);
            Wire.Snapshot snapshot = snapshotMounted(player, revision, round, combat, remainingMillis, decisions, waitRounds,
                    memberRemaining, clientActivities, actions, prepareMirror, previous);
            if (!prepareMirror && authority.hasPendingEffects(player)) {
                prepareMirrorItemIds(player);
                prepareMirror = true;
            }
            WorldMirror mirror = prepareMirror ? mirrorMounted(player) : null;
            int id = promptId(seat);
            return new Publication(snapshot, mirror, id == lastPromptId ? null : promptMounted(player, id));
        }
    }

    public Wire.Snapshot snapshot(int seat, int revision, int round, boolean combat, int remainingMillis,
                                  Map<Integer, Wire.Decision> decisions, Map<Integer, Integer> waitRounds,
                                  Map<Integer, Wire.Action> actions) {
        Player player = players.get(seat);
        if (closed || player == null) throw new IllegalArgumentException("Unknown seat");
        try (Authority.Scope world = authority.enter(); Authority.Scope mounted = mount(player.floor);
             Authority.Scope member = authority.route(player)) {
            return snapshotMounted(player, revision, round, combat, remainingMillis, decisions, waitRounds,
                    Collections.emptyMap(), Collections.emptyMap(), actions, false, null);
        }
    }

    private Wire.Snapshot snapshotMounted(Player player, int revision, int round, boolean combat, int remainingMillis,
                                          Map<Integer, Wire.Decision> decisions, Map<Integer, Integer> waitRounds,
                                          Map<Integer, Integer> memberRemaining, Map<Integer, Wire.Activity> clientActivities,
                                          Map<Integer, Wire.Action> actions, boolean prepareMirror, Wire.Snapshot previous) {
        long start = FrameTrace.begin();
        try {
            return projectSnapshot(player, revision, round, combat, remainingMillis, decisions, waitRounds,
                    memberRemaining, clientActivities, actions, prepareMirror, previous);
        } finally {
            FrameTrace.end(FrameTrace.Phase.HOST_SNAPSHOT, start);
        }
    }

    private Wire.Snapshot projectSnapshot(Player player, int revision, int round, boolean combat, int remainingMillis,
                                          Map<Integer, Wire.Decision> decisions, Map<Integer, Integer> waitRounds,
                                          Map<Integer, Integer> memberRemaining, Map<Integer, Wire.Activity> clientActivities,
                                          Map<Integer, Wire.Action> actions, boolean prepareMirror, Wire.Snapshot previous) {
        Level level = Dungeon.level;
        boolean reuseWorld = previous != null && !prepareMirror;
        List<Wire.Entity> entities = reuseWorld ? previous.entities : snapshotEntities(player, level);
        List<Wire.Stack> inventory = reuseWorld ? previous.inventory : snapshotInventory(player, prepareMirror,
                previous == null ? List.of() : previous.inventory);
        Wire.Stair stairs = reuseWorld ? previous.stair : partyWon || !player.alive() ? Wire.Stair.NONE : stair(player.hero);
        byte[] remembered = player.fog.remembered;
        byte[] tiles = previous != null && (reuseWorld || Arrays.equals(remembered, previous.tiles))
                ? previous.tiles : remembered.clone();
        byte[] visible = reuseWorld ? previous.visible : snapshotVisibility(player.fov(), previous == null ? null : previous.visible);
        return Wire.Snapshot.projected(revision, round, Dungeon.depth, Dungeon.branch, mode, stairs,
                level.width(), level.height(), combat, remainingMillis, tiles, entities, inventory,
                Math.min(4, (Dungeon.depth - 1) / 5), visible,
                snapshotMembers(player, decisions, waitRounds, memberRemaining, clientActivities, actions), previous);
    }

    private List<Wire.Entity> snapshotEntities(Player player, Level level) {
        List<Wire.Entity> entities = new ArrayList<>();
        for (Player other : floorMembers()) {
            Hero hero = other.hero;
            if (hero.pos >= 0 && hero.pos < level.length() && (player == other || other.alive() && player.fov()[hero.pos])) {
                entities.add(entity(other.seat.id, Wire.Kind.PLAYER, other.seat.name, hero));
            }
            Grave grave = other.grave;
            if (grave != null && player.fov()[grave.cell]) {
                entities.add(new Wire.Entity(other.seat.id, Wire.Kind.TOMB, other.seat.name, grave.cell,
                        0, 0, "", ItemSpriteSheet.TOMB));
            }
        }
        List<Mob> mobs = new ArrayList<>(level.mobs);
        mobs.sort(Comparator.comparingInt(Actor::id));
        for (Mob mob : mobs) {
            if (mob.isAlive() && mob.invisible <= 0 && player.fov()[mob.pos]
                    && !RoomVisuals.hiddenMimic(mob)) {
                entities.add(new Wire.Entity(mob.id(), Wire.Kind.MOB, wireName(mob.name()), mob.pos,
                        Math.max(0, mob.HP), Math.max(Math.max(0, mob.HP), mob.HT),
                        spriteKey(mob), 0));
            }
        }
        for (Heap heap : level.heaps.valueList()) {
            if (!player.fov()[heap.pos] || heap.hidden || heap.peek() == null) continue;
            String name = heap.type == Heap.Type.HEAP ? heap.peek().name() : heap.type.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
            entities.add(new Wire.Entity(heap.pos + 1, Wire.Kind.HEAP, wireName(name), heap.pos,
                    0, 0, heap.type.name(), heapImage(heap)));
        }
        return entities;
    }

    private static List<Wire.Stack> snapshotInventory(Player player, boolean prepareMirror, List<Wire.Stack> previous) {
        List<Wire.Stack> changed = null;
        int count = 0, mirrorCount = 0;
        boolean lost = player.hero.belongings.lostInventory();
        IdentityHashMap<Item, Boolean> seen = player.seenItems;
        try {
            for (Item item : player.hero.belongings) {
                // Match Belongings.contains' lost-inventory semantics without searching the bag per ID.
                if (!lost || item.keptThroughLostInventory()) seen.put(item, Boolean.TRUE);
                int quantity = item.quantity();
                if (quantity <= 0 && !prepareMirror) continue;
                int id = itemId(player, item);
                if (prepareMirror) addMirrorItemId(player, mirrorCount++, id);
                if (quantity <= 0 || count >= 256) continue;
                String name = wireName(item.name()), content = ContentBundles.id(item);
                if (content == null) content = "";
                boolean equipped = item.isEquipped(player.hero);
                int image = nativeImage(item);
                Wire.Stack old = count < previous.size() ? previous.get(count) : null;
                if (old == null || old.id != id || old.quantity != quantity || old.equipped != equipped
                        || old.image != image || !old.contentId.equals(content) || !old.name.equals(name)) {
                    if (changed == null) changed = new ArrayList<>(previous.subList(0, count));
                    changed.add(new Wire.Stack(id, name, quantity, equipped, content, image));
                } else if (changed != null) changed.add(old);
                count++;
            }
            player.ids.keySet().retainAll(seen.keySet());
        } finally {
            seen.clear();
        }
        if (prepareMirror) finishMirrorItemIds(player, mirrorCount);
        if (changed != null) return changed;
        return count == previous.size() ? previous : new ArrayList<>(previous.subList(0, count));
    }

    private static byte[] snapshotVisibility(boolean[] fov, byte[] previous) {
        int common = 0;
        if (previous != null && previous.length == fov.length) {
            while (common < fov.length && previous[common] == (fov[common] ? 1 : 0)) common++;
            if (common == fov.length) return previous;
        }
        byte[] visible = new byte[fov.length];
        if (common != 0) System.arraycopy(previous, 0, visible, 0, common);
        for (int i = common; i < fov.length; i++) visible[i] = (byte) (fov[i] ? 1 : 0);
        return visible;
    }

    private List<Wire.Member> snapshotMembers(Player player, Map<Integer, Wire.Decision> decisions,
                                               Map<Integer, Integer> waitRounds,
                                               Map<Integer, Integer> memberRemaining,
                                               Map<Integer, Wire.Activity> clientActivities,
                                               Map<Integer, Wire.Action> actions) {
        int cells = Dungeon.level.length();
        List<Wire.Member> members = new ArrayList<>(players.size());
        for (Player other : players.values()) {
            Hero hero = other.hero;
            boolean sameFloor = other.floor == player.floor;
            int depth = other.floor == null ? Dungeon.depth : other.floor.depth;
            int branch = other.floor == null ? Dungeon.branch : other.floor.branch;
            List<Wire.Effect> effects = new ArrayList<>();
            for (Buff buff : hero.buffs()) {
                int icon = buff.icon();
                if (icon >= 0 && icon < BuffIndicator.NONE && effects.size() < Wire.MAX_EFFECTS) {
                    effects.add(new Wire.Effect(icon, wireName(buff.name())));
                }
            }
            effects.sort(Comparator.comparingInt((Wire.Effect effect) -> effect.icon).thenComparing(effect -> effect.name));
            int hp = Math.max(0, hero.HP);
            int shield = Math.max(0, hero.shielding());
            int exp = Math.max(0, hero.exp);
            int maxExp = Math.max(1, hero.maxExp());
            int str = Math.max(0, hero.STR());
            int subClass = hero.subClass == null ? 0 : hero.subClass.ordinal();
            int rawPos = other.grave != null ? other.grave.cell : hero.pos;
            int cell = sameFloor ? Math.max(0, Math.min(rawPos, cells - 1)) : -1;
            Wire.Decision decision = decisions.getOrDefault(other.seat.id, Wire.Decision.OFFLINE);
            Wire.Intent intent = sameFloor ? preview(player, other, actions.get(other.seat.id)) : null;
            Wire.Activity activity = memberActivity(other, decision, clientActivities.getOrDefault(other.seat.id, Wire.Activity.NONE));
            boolean autoActing = other.alive() && other.automatic != null;
            int remaining = memberRemaining.getOrDefault(other.seat.id, 0);
            members.add(new Wire.Member(other.seat.id, other.seat.name, depth, branch, cell,
                    hp, Math.max(hp, hero.HT), shield, hero.lvl, exp, maxExp, str,
                    other.seat.heroClass, subClass, hero.tier(), effects,
                    decision, waitRounds.getOrDefault(other.seat.id, 0), remaining,
                    other.seat.color, intent, activity, autoActing));
        }
        return members;
    }

    private static Wire.Activity memberActivity(Player member, Wire.Decision decision, Wire.Activity clientActivity) {
        if (!member.alive() || decision == Wire.Decision.OFFLINE || decision == Wire.Decision.DOWN) {
            return Wire.Activity.NONE;
        }
        if (member.prompt != null) {
            RoomPrompts.Request req = member.prompt.action;
            if (req.alchemy || req.kind == RoomPrompts.Kind.ALCHEMY) return Wire.Activity.ALCHEMY;
            if (req.kind == RoomPrompts.Kind.BUY || req.kind == RoomPrompts.Kind.SELL) return Wire.Activity.SHOP;
            return Wire.Activity.PROMPT;
        }
        if (clientActivity != null && clientActivity != Wire.Activity.NONE) return clientActivity;
        if (member.automatic != null) {
            if (member.automatic.following()) return Wire.Activity.FOLLOWING;
            if (member.automatic.grave != null) return Wire.Activity.REVIVING;
            if (member.automatic.cellAction == null) return Wire.Activity.RESTING;
        }
        return Wire.Activity.NONE;
    }

    Wire.MemberProfile memberProfile(int seatId) {
        Player target = players.get(seatId);
        if (closed || target == null || target.hero == null || target.floor == null) return null;
        try (Authority.Scope world = authority.enter(); Authority.Scope mounted = mount(target.floor);
             Authority.Scope member = authority.route(target)) {
            Hero hero = target.hero;
            List<Wire.ProfileItem> equipment = new ArrayList<>(6);
            addProfileItem(equipment, 0, hero.belongings.weapon);
            addProfileItem(equipment, 1, hero.belongings.armor);
            addProfileItem(equipment, 2, hero.belongings.artifact);
            addProfileItem(equipment, 3, hero.belongings.misc);
            addProfileItem(equipment, 4, hero.belongings.ring);
            addProfileItem(equipment, 5, hero.belongings.secondWep);

            List<Wire.ProfileItem> backpack = new ArrayList<>();
            boolean lost = hero.belongings.lostInventory();
            collectBagItems(hero.belongings.backpack, lost, backpack);

            List<Wire.ProfileEffect> effects = new ArrayList<>();
            for (Buff buff : hero.buffs()) {
                int icon = buff.icon();
                if (icon >= 0 && icon < BuffIndicator.NONE && effects.size() < Wire.MAX_EFFECTS) {
                    String desc = "";
                    try { desc = boundedRewardText(buff.desc(), Wire.MAX_EFFECT_DESC); }
                    catch (RuntimeException ignored) { }
                    effects.add(new Wire.ProfileEffect(icon, wireName(buff.name()), desc));
                }
            }
            effects.sort(Comparator.comparingInt((Wire.ProfileEffect e) -> e.icon).thenComparing(e -> e.name));

            int hp = Math.max(0, hero.HP);
            int maxHp = Math.max(hp, hero.HT);
            int shield = Math.max(0, hero.shielding());
            int subClass = hero.subClass == null ? 0 : hero.subClass.ordinal();
            return new Wire.MemberProfile(target.seat.id, wireName(target.seat.name), target.seat.heroClass, subClass,
                    Math.max(0, Math.min(6, hero.tier())), Math.max(0, Math.min(30, hero.lvl)),
                    Math.max(0, hero.exp), Math.max(1, hero.maxExp()), hp, maxHp, shield,
                    Math.max(0, hero.STR()), Math.max(0, hero.STR), Math.max(0, Dungeon.gold),
                    Math.max(1, target.floor.depth), Math.max(0, target.floor.branch),
                    target.seat.color, equipment, backpack, effects);
        }
    }

    private static void collectBagItems(Bag bag, boolean lost, List<Wire.ProfileItem> out) {
        if (bag == null || bag.items == null) return;
        for (Item item : bag.items) {
            if (out.size() >= 128) return;
            if (item == null || item.quantity() <= 0) continue;
            if (lost && !item.keptThroughLostInventory()) continue;
            if (item instanceof Bag) {
                collectBagItems((Bag) item, lost, out);
            } else {
                addProfileItem(out, 6, item);
            }
        }
    }

    private static void addProfileItem(List<Wire.ProfileItem> out, int slot, Item item) {
        if (item == null || item.quantity() <= 0) return;
        String content = ContentBundles.id(item);
        if (content == null) content = "";
        int glowColor = 0;
        float glowPeriod = 0f;
        try {
            com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite.Glowing glow = item.glowing();
            if (glow != null && Float.isFinite(glow.period) && glow.period > 0) {
                glowColor = glow.color & 0xFFFFFF;
                glowPeriod = Math.min(10f, glow.period);
            }
        } catch (RuntimeException ignored) { }
        String title;
        try { title = wireName(item.title()); }
        catch (RuntimeException ignored) { title = wireName(item.name()); }
        String info = "";
        try { info = boundedRewardText(item.info(), Wire.MAX_PROFILE_INFO); }
        catch (RuntimeException ignored) { }
        out.add(new Wire.ProfileItem(slot, title, Math.max(1, item.quantity()), nativeImage(item), content,
                glowColor, glowPeriod, item.level(), item.levelKnown, item.cursed, item.cursedKnown, info));
    }

    private Wire.Intent preview(Player viewer, Player owner, Wire.Action action) {
        if (!owner.alive()) return null;
        if (action == null) {
            AutoAction ongoing = owner.automatic;
            if (ongoing != null && canContinue(owner, ongoing)) {
                if (ongoing.following()) {
                    PathFinder.Path path = followPath(owner, ongoing.follow);
                    return path == null ? null : moveIntent(viewer, owner, path.getLast(), path);
                }
                if (ongoing.gotoCell) {
                    PathFinder.Path path = gotoPath(owner, ongoing.target);
                    return path == null ? null : moveIntent(viewer, owner, path.getLast(), path);
                }
                if (ongoing.approachingGrave()) return graveIntent(viewer, owner, ongoing.grave);
                if (ongoing.grave != null) {
                    int cell = ongoing.grave.cell;
                    if (!viewer.fov()[cell]) return null;
                    return new Wire.Intent(Wire.IntentKind.INTERACT, cell, wireName(ongoing.grave.owner.seat.name),
                            ongoing.turnsLeft, List.of());
                }
                if (ongoing.cellAction == null) {
                    return new Wire.Intent(Wire.IntentKind.REST, known(viewer, owner.hero.pos) ? owner.hero.pos : -1,
                            "", 0, List.of());
                }
                int destination = ongoing.target;
                PathFinder.Path path = ((Authority.HeroAccess) owner.hero).authorityPath();
                if (path == null || path.isEmpty() || path.getLast() != destination
                        || !Dungeon.level.adjacent(owner.hero.pos, path.getFirst())) path = null;
                if (ongoing.cellAction instanceof HeroAction.Move) {
                    return moveIntent(viewer, owner, destination, path != null ? path : movePath(owner, destination));
                }
                if (path != null) return moveIntent(viewer, owner, destination, path);
                return new Wire.Intent(Wire.IntentKind.INTERACT,
                        known(viewer, destination) ? destination : -1, "", 0, List.of());
            }
            if (owner.prompt != null && owner.prompt.action.kind != RoomPrompts.Kind.CELL) {
                return new Wire.Intent(Wire.IntentKind.INTERACT, known(viewer, owner.hero.pos) ? owner.hero.pos : -1,
                        "", 0, List.of());
            }
            return null;
        }
        Level level = Dungeon.level;
        Hero hero = owner.hero;
        Wire.IntentKind kind;
        int destination = hero.pos, turns = 1;
        String detail = "";
        switch (action.command) {
            case NATIVE_CELL:
            case MOVE:
                destination = action.target;
                if (!cell(destination)) return null;
                if (action.command == Wire.Command.NATIVE_CELL) {
                    Grave tomb = graveAt(owner, destination);
                    if (tomb != null) return graveIntent(viewer, owner, tomb);
                }
                Char target = owner.fov()[destination] ? Actor.findChar(destination) : null;
                if (target instanceof Mob && target.invisible <= 0 && !((Mob) target).heroShouldInteract()) {
                    kind = Wire.IntentKind.ATTACK;
                } else if (action.command == Wire.Command.NATIVE_CELL && owner.fov()[destination]
                        && (target instanceof Hero && target != hero || target instanceof Mob && target.invisible <= 0
                        || level.heaps.get(destination) != null
                        && !level.heaps.get(destination).hidden || level.getTransition(destination) != null
                        || level.map[destination] == Terrain.ALCHEMY || level.map[destination] == Terrain.LOCKED_DOOR
                        || level.map[destination] == Terrain.HERO_LKD_DR
                        || level.map[destination] == Terrain.CRYSTAL_DOOR || level.map[destination] == Terrain.LOCKED_EXIT)) {
                    kind = Wire.IntentKind.INTERACT;
                } else {
                    kind = Wire.IntentKind.MOVE;
                }
                if (kind == Wire.IntentKind.MOVE) return moveIntent(viewer, owner, destination, movePath(owner, destination));
                break;
            case ATTACK:
                kind = Wire.IntentKind.ATTACK;
                Mob foe = enemy(owner, action.target);
                destination = foe == null ? -1 : foe.pos;
                break;
            case ITEM_ACTION:
                kind = Wire.IntentKind.ITEM;
                Item selected = item(owner, action.target);
                if (selected != null) detail = wireName(selected.name());
                break;
            case OFFER_GIFT: kind = Wire.IntentKind.INTERACT; break;
            case SWAP:
                kind = Wire.IntentKind.INTERACT;
                Player partner = players.get(action.target);
                destination = partner == null || partner.floor != owner.floor ? -1 : partner.hero.pos;
                break;
            case FOLLOW: {
                Player leader = players.get(action.target);
                PathFinder.Path fPath = leader != null && canFollow(owner, leader) ? followPath(owner, leader) : null;
                return fPath == null ? null : moveIntent(viewer, owner, fPath.getLast(), fPath);
            }
            case GOTO_CELL: {
                PathFinder.Path gPath = gotoPath(owner, action.target);
                return gPath == null ? null : moveIntent(viewer, owner, gPath.getLast(), gPath);
            }
            case CANCEL: return null;
            case REVIVE:
                kind = Wire.IntentKind.INTERACT;
                Grave grave = grave(action.target);
                if (grave == null || grave.owner.floor != viewer.floor || !viewer.fov()[grave.cell]) return null;
                destination = grave.cell;
                detail = wireName(grave.owner.seat.name);
                break;
            case ACTIVATE_SKILL: kind = Wire.IntentKind.SKILL; break;
            case SEARCH: kind = Wire.IntentKind.SEARCH; break;
            case ASCEND: case DESCEND: kind = Wire.IntentKind.STAIRS; break;
            case REST:
                kind = Wire.IntentKind.REST;
                if (action.target == 1 || owner.queuedStep == action) turns = 0;
                break;
            case WAIT: kind = Wire.IntentKind.WAIT; break;
            case PROMPT_RESPONSE:
                kind = Wire.IntentKind.INTERACT;
                if (owner.prompt != null && action.target > 0 && owner.prompt.action.kind == RoomPrompts.Kind.CELL) {
                    destination = action.target - 1;
                }
                break;
            default: return null;
        }
        if (!known(viewer, destination) || kind == Wire.IntentKind.ATTACK && !viewer.fov()[destination]) destination = -1;
        return new Wire.Intent(kind, destination, detail, turns, List.of());
    }

    private Wire.Intent graveIntent(Player viewer, Player owner, Grave grave) {
        if (atGrave(owner, grave)) {
            return viewer.fov()[grave.cell] ? new Wire.Intent(Wire.IntentKind.INTERACT, grave.cell,
                    wireName(grave.owner.seat.name), 1, List.of()) : null;
        }
        PathFinder.Path path = gravePath(owner, grave);
        return path == null ? null : moveIntent(viewer, owner, path.getLast(), path);
    }

    private Wire.Intent moveIntent(Player viewer, Player owner, int destination, PathFinder.Path path) {
        List<Integer> route = List.of();
        if (path != null && known(viewer, owner.hero.pos)) {
            route = new ArrayList<>(Math.min(path.size(), Wire.MAX_PREVIEW_STEPS));
            for (int step : path) {
                if (route.size() == Wire.MAX_PREVIEW_STEPS || !known(viewer, step)) break;
                route.add(step);
            }
        }
        return new Wire.Intent(Wire.IntentKind.MOVE, known(viewer, destination) ? destination : -1, "",
                Math.max(1, route.size()), route);
    }

    private PathFinder.Path movePath(Player owner, int destination) {
        Level level = Dungeon.level;
        Hero hero = owner.hero;
        if (!cell(destination) || hero.pos == destination) return null;
        if (level.adjacent(hero.pos, destination)) {
            Char occupant = owner.fov()[destination] ? Actor.findChar(destination) : null;
            int flags = Terrain.flags[owner.fog.remembered[destination] & 255];
            if (occupant != null && occupant.invisible <= 0 || (flags & (Terrain.PASSABLE | Terrain.AVOID)) == 0) return null;
            PathFinder.Path path = new PathFinder.Path();
            path.add(destination);
            return path;
        }
        boolean[] passable = routeTerrain(owner, true);
        return passable[destination] ? PathFinder.find(hero.pos, destination, passable) : null;
    }

    private boolean[] routeTerrain(Player owner, boolean nativeMovement) {
        Level level = Dungeon.level;
        boolean[] passable = new boolean[level.length()];
        for (int i = 0; i < passable.length; i++) {
            int flags = Terrain.flags[owner.fog.remembered[i] & 255];
            passable[i] = (owner.visited()[i] || owner.mapped()[i]) && (nativeMovement
                    ? (flags & Terrain.PASSABLE) != 0 || owner.hero.flying && (flags & Terrain.AVOID) != 0
                    : level.passable[i] && !level.pit[i]);
        }
        for (Char actor : Actor.chars()) {
            if (cell(actor.pos) && owner.fov()[actor.pos] && actor.invisible <= 0) passable[actor.pos] = false;
        }
        return passable;
    }

    private static boolean known(Player player, int cell) {
        return cell(cell) && (player.fov()[cell] || player.visited()[cell] || player.mapped()[cell]);
    }

    private static Wire.Entity entity(int id, Wire.Kind kind, String name, Char character) {
        int hp = Math.max(0, character.HP);
        return new Wire.Entity(id, kind, wireName(name), character.pos, hp, Math.max(hp, character.HT), "", 0);
    }

    private static String spriteKey(Mob mob) {
        if (mob.spriteClass == null) return "";
        String name = mob.spriteClass.getName();
        return wireName(name.substring(name.lastIndexOf('.') + 1));
    }

    private static int nativeImage(Item item) {
        int image = item.image();
        return image >= 0 && image <= 511 ? image : ItemSpriteSheet.SOMETHING;
    }

    private static int heapImage(Heap heap) {
        switch (heap.type) {
            case CHEST: return ItemSpriteSheet.CHEST;
            case LOCKED_CHEST: return ItemSpriteSheet.LOCKED_CHEST;
            case CRYSTAL_CHEST: return ItemSpriteSheet.CRYSTAL_CHEST;
            case TOMB: return ItemSpriteSheet.TOMB;
            case SKELETON: return ItemSpriteSheet.BONES;
            case REMAINS: return ItemSpriteSheet.REMAINS;
            default: return nativeImage(heap.peek());
        }
    }

    private static String wireName(String name) {
        if (name == null || name.isEmpty()) return "Unknown";
        int bytes = 0;
        int end = 0;
        while (end < name.length()) {
            int cp = name.codePointAt(end);
            if (cp >= 0xd800 && cp <= 0xdfff) return "Unknown";
            bytes += cp < 0x80 ? 1 : cp < 0x800 ? 2 : cp < 0x10000 ? 3 : 4;
            if (bytes > 96) break;
            end += Character.charCount(cp);
        }
        return name.substring(0, end);
    }

    public void remove(int seat) {
        if (closed) return;
        Player player = players.get(seat);
        if (player == null) return;
        LevelWorldContext floor = player.floor;
        try (Authority.Scope world = authority.enter(); Authority.Scope mounted = mount(floor)) {
            try (Authority.Scope member = authority.route(player)) {
                if (player.alive()) player.hero.destroy();
                for (Buff buff : player.hero.buffs()) buff.detach();
                if (floor != null) leave(player);
            }
            players.remove(seat);
            transitions.remove(player);
            rejectedTransitions.remove(seat);
            if (floor != null) refreshVision(floor);
            updateNotices();
        }
    }

    private void updateNotices() {
        for (Player player : floorMembers()) {
            if (player.alive() || player.grave != null) continue;
            player.grave = new Grave(player);
            stopAutomaticAction(player);
            player.queuedStep = null;
            player.prompt = null;
            forgetGiftOffers(player.seat.id);
        }
        if (activeFloor != null && activeFloor.goo != null && !activeFloor.goo.isAlive()) {
            notices.add("Goo has been defeated!");
            activeFloor.goo = null;
        }
        if (!partyLost && !partyWon && players.values().stream().noneMatch(Player::alive)) {
            partyLost = true;
            notices.add("The party has fallen.");
        }
    }

    public String takeNotice() { return notices.poll(); }

    private Player firstLiving() {
        for (Player player : floorMembers()) if (player.alive()) return player;
        return null;
    }

    private Player firstLivingOrSeat() {
        Player player = firstLiving();
        return player != null ? player : floorMembers().iterator().next();
    }

    private Player player(Hero hero) {
        for (Player player : floorMembers()) if (player.hero == hero) return player;
        return null;
    }

    private static Authority.ActorAccess access(Actor actor) { return (Authority.ActorAccess) actor; }

    @Override public void close() {
        if (closed) return;
        authority.release();
        closed = true;
        players.clear();
        floors.clear();
        transitions.clear();
        partyTravel.clear();
        rejectedTransitions.clear();
        notices.clear();
    }
}
