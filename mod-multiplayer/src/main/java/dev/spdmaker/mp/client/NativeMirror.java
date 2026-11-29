package dev.spdmaker.mp.client;

import com.badlogic.gdx.utils.IntMap;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.QuickSlot;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Barrier;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Bleeding;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Degrade;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.EnhancedRings;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Burning;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Frost;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Hunger;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Invisibility;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Levitation;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Light;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Paralysis;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Momentum;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Regeneration;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Poison;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.ScrollEmpower;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.TimeStasis;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Belongings;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.ArmorAbility;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.mage.WildMagic;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.ClericSpell;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.DivineIntervention;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.GuidingLight;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.Stasis;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.CrystalGuardian;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.CrystalSpire;
import com.shatteredpixel.shatteredpixeldungeon.effects.TargetedCell;
import com.shatteredpixel.shatteredpixeldungeon.items.Dewdrop;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.Gold;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.KindOfWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.KindofMisc;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.CloakOfShadows;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HornOfPlenty;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.TimekeepersHourglass;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import com.shatteredpixel.shatteredpixeldungeon.items.bombs.Bomb;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.EscapeCrystal;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfMagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blocking;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MagesStaff;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MeleeWeapon;
import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import com.shatteredpixel.shatteredpixeldungeon.levels.*;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.SentryRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.standard.EmptyRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.Trap;
import com.shatteredpixel.shatteredpixeldungeon.plants.Plant;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.InterlevelScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CrystalGuardianSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CrystalSpireSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CrystalWispSprite;
import com.shatteredpixel.shatteredpixeldungeon.tiles.CustomTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.custom.Carpet;
import com.shatteredpixel.shatteredpixeldungeon.ui.ActionIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.BossHealthBar;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;
import com.watabou.noosa.Game;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Image;
import com.watabou.noosa.MovieClip;
import com.watabou.utils.Bundlable;
import com.watabou.utils.Bundle;
import com.watabou.utils.Reflection;
import com.watabou.utils.SparseArray;
import com.watabou.utils.PathFinder;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.level.FloorSpec;
import dev.spdmaker.bridge.ContentBundles;
import dev.spdmaker.bridge.FrameTrace;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.bridge.LevelFeatures;
import dev.spdmaker.bridge.MirrorBundles;
import dev.spdmaker.bridge.MirrorMapArt;
import dev.spdmaker.bridge.MirrorTerrain;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RegisteredBlob;
import dev.spdmaker.bridge.RegisteredBuff;
import dev.spdmaker.bridge.RegisteredPlant;
import dev.spdmaker.bridge.RegisteredTrap;
import dev.spdmaker.bridge.RegisteredLevel;
import dev.spdmaker.bridge.RegisteredWeapon;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.bridge.RoomEffects.SpritePresentation;
import dev.spdmaker.bridge.RoomItemArt;
import dev.spdmaker.bridge.RoomMusic;
import dev.spdmaker.bridge.RoomVisuals;
import dev.spdmaker.bridge.SentryPresentation;
import dev.spdmaker.lua.LuaProxyRuntime;
import dev.spdmaker.mp.protocol.MirrorGrid;
import dev.spdmaker.mp.protocol.MirrorSections;
import dev.spdmaker.mp.protocol.Wire;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.lang.reflect.Field;
import java.security.CodeSource;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/** A render-thread projection of the authority's per-seat state; never schedules actors. */
final class NativeMirror {
    private static final String GAME_PACKAGE = "com.shatteredpixel.shatteredpixeldungeon.";
    private static final String TYPE = "__className";
    private static final int MAX_SIDE = MirrorGrid.MAX_SIDE;
    private static final int MAX_CELLS = MirrorGrid.MAX_CELLS;
    private static final int MAX_DEPTH = 32;
    private static final int MAX_NODES = 250_000;
    private static final int MAX_ITEMS = 256;
    private static final int MAX_MOBS = 512;
    private static final int MAX_BLOBS = 64;
    private static final int MAX_COUNTER = 1_000_000;
    private static final CodeSource VANILLA_SOURCE = codeSource(Hero.class);
    private static final Map<String, Supplier<? extends Level>> LEVELS = levels();
    private static final String[] EQUIPMENT = {"weapon", "armor", "artifact", "misc", "ring", "second_wep"};
    private static final Class<?>[] EQUIPMENT_TYPES = {KindOfWeapon.class, Armor.class, Artifact.class,
            KindofMisc.class, Ring.class, KindOfWeapon.class};
    private static final String[] TILE_LAYERS = {"customTiles", "customTerrain", "customWalls"};
    private static final CharSprite.State[] SPRITE_STATES = CharSprite.State.values();
    private static final Set<String> COLORS = Set.of("crimson", "amber", "golden", "jade", "turquoise", "azure",
            "indigo", "magenta", "bistre", "charcoal", "silver", "ivory");
    private static final Set<String> GEMS = Set.of("garnet", "ruby", "topaz", "emerald", "onyx", "opal",
            "tourmaline", "sapphire", "amethyst", "quartz", "agate", "diamond");
    private static final Set<String> RUNES = Set.of("KAUNAN", "SOWILO", "LAGUZ", "YNGVI", "GYFU", "RAIDO",
            "ISAZ", "MANNAZ", "NAUDIZ", "BERKANAN", "ODAL", "TIWAZ");

    private MirrorState installed;
    private Level level;
    private MapData geometry;
    private Snapshot validated;
    private final BitSet terrainDirty = new BitSet(), fogDirty = new BitSet(), featureDirty = new BitSet();
    private final IdentityHashMap<Item, Integer> itemIds = new IdentityHashMap<>();
    private Map<Integer, Saved<Item>> inventory = new HashMap<>();
    private IntMap<Saved<Mob>> mobs = new IntMap<>(), spareMobs = new IntMap<>();
    private IntMap<Saved<Heap>> heaps = new IntMap<>(), spareHeaps = new IntMap<>();
    private final IntMap<Saved<Plant>> plants = new IntMap<>();
    private final IntMap<Saved<Trap>> traps = new IntMap<>();
    private final BitSet missingFeatures = new BitSet();
    private final IntMap<Char> projected = new IntMap<>();
    private final Map<Integer, Ally> allies = new LinkedHashMap<>();
    private List<AllyData> allyData = List.of();
    private JSONObject lastEntities;
    private HeroData lastHero;
    private InventoryData lastInventory;
    private JSONObject lastJournal;
    private Buff[] savedBuffs;
    private Set<Buff> attachedBuffs;
    private int buffRevision;
    private final List<BuffStatus> heroHud = new ArrayList<>();
    private final Image buffTint = new Image();
    private final Item[] placeholders = new Item[QuickSlot.SIZE];
    private int heroId;
    private int bossId;
    private boolean bossBleeding;
    private RoomMusic playing;

    int heroId() { return heroId; }

    int itemId(Item item) { return itemIds.getOrDefault(item, 0); }
    boolean hasItem(int id) { return inventory.containsKey(id); }

    int[] vaultLocks() { return geometry.meta.vaultLocks; }

    Char actor(int id) {
        if (id <= 0 || installed == null) return null;
        if (id == heroId) return Dungeon.hero;
        Saved<Mob> mob = mobs.get(id);
        if (mob != null) return mob.object;
        Ally ally = allies.get(id);
        return ally == null ? null : ally.hero;
    }

    HeroSprite partySprite(int seat) {
        for (Ally ally : allies.values()) if (ally.seat == seat) return ally.sprite;
        return null;
    }

    int allySeat(int actorId) {
        Ally ally = allies.get(actorId);
        if (ally != null) return ally.seat;
        for (AllyData data : allyData) if (data.id == actorId) return data.seat;
        return 0;
    }

    List<AllyData> visibleAllies() {
        return installed != null && level == Dungeon.level && installed.depth == Dungeon.depth
                && installed.branch == Dungeon.branch ? allyData : List.of();
    }

    boolean requiresScene(MirrorState state) throws IOException {
        MapData next = snapshot(state).map;
        // A resumed baseline must replace the projection even on the same floor: disconnect
        // can interrupt a frame after it has already staged geometry, actors or cues.
        return installed == null || installed.depth != state.depth || installed.branch != state.branch
                || installed.baselineRevision != state.baselineRevision
                || next.width != geometry.width || next.height != geometry.height || !next.meta.type.equals(geometry.meta.type)
                || next.meta.variance != geometry.meta.variance || next.meta.theme != geometry.meta.theme
                || !Objects.equals(next.meta.tiles, geometry.meta.tiles) || !Objects.equals(next.meta.water, geometry.meta.water);
    }

    InterlevelScene.Mode arrivalMode(MirrorState state) throws IOException {
        InterlevelScene.Mode arrival = snapshot(state).hero.data.arrival;
        if (arrival == InterlevelScene.Mode.NONE) throw invalid("unknown floor arrival kind");
        return arrival;
    }

    void install(MirrorState state) throws IOException {
        Snapshot snapshot = snapshot(state);
        MapData map = snapshot.map;
        long start = FrameTrace.begin();
        try {
            BossHealthBar.assignBoss(null);
            playing = null;
            try (MirrorBundles scope = snapshot.scope()) {
                Level next = map.meta.theme == null ? LEVELS.get(map.meta.type).get()
                        : RegisteredLevel.mirror(map.meta.theme, map.meta.tiles, map.meta.water);
                next.version = map.meta.version;
                next.feeling = map.meta.feeling;
                next.setSize(map.width, map.height);
                next.transitions = new ArrayList<>();
                next.customTiles = new ArrayList<>();
                next.customTerrain = new ArrayList<>();
                next.customWalls = new ArrayList<>();
                next.mobs = new HashSet<>();
                next.heaps = new SparseArray<>();
                next.plants = new SparseArray<>();
                next.traps = new SparseArray<>();
                next.blobs = new HashMap<>();

                Dungeon.depth = state.depth;
                Dungeon.branch = state.branch;
                Dungeon.droppedItems = new SparseArray<>();
                Dungeon.level = next;
                Dungeon.hero = new Hero();
                NativePlay.varianceSeed(map.meta.variance);
                TargetedCell.cells.clear();
                itemIds.clear();
                inventory.clear();
                mobs.clear();
                heaps.clear();
                plants.clear();
                traps.clear();
                allies.clear();
                lastEntities = null;
                lastHero = null; // A fresh floor/run must install globals even for identical records.
                lastInventory = null;
                lastJournal = null;
                level = next;
                applyMap(map, true, true, 7);
                level.buildFlagMaps();
                level.cleanWalls();
                applyHero(snapshot, scope);
                applyHeaps(snapshot.heaps.data, null, null);
                applyFeatures(snapshot.features.data, null, true, true, null);
                applyEntities(snapshot.entities.data, null, null, false);
                level.buildFlagMaps();
                level.cleanWalls();
            }
            geometry = map;
            installed = state;
            projectActors();
        } catch (IOException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IOException("Could not install native mirror", failure);
        } finally {
            FrameTrace.end(FrameTrace.Phase.MIRROR_COMMIT, start);
        }
    }

    void update(MirrorState state, NativePlay.SceneAccess scene) throws IOException {
        commit(frame(state), scene, null);
    }

    Frame frame(MirrorState state) throws IOException {
        if (requiresScene(state) || Dungeon.level != level) throw invalid("floor changed during update");
        long start = FrameTrace.begin();
        try {
            return new Frame(snapshot(state));
        } finally {
            FrameTrace.end(FrameTrace.Phase.MIRROR_FRAME, start);
        }
    }

    final class Frame {
        final MirrorState state;
        private final MapData map;
        private final Snapshot snapshot;
        private final EntityData entities;
        private boolean geometryApplied;
        private boolean heapsStaged, plantsStaged, trapsStaged, blobsStaged;
        private BitSet revealed;
        private IntMap<Saved<Mob>> entering;
        private IntMap<Heap> cueHeaps;

        /** Display the cue-time heap without touching confirmed contents or consulting the final snapshot. */
        Heap cueHeap(int cell, RoomItemArt art, boolean hidden, boolean stacked, boolean gold, NativePlay.SceneAccess scene) {
            if (cueHeaps == null) cueHeaps = new IntMap<>();
            Heap previous = cueHeaps.remove(cell);
            if (previous != null) remove(previous.sprite);
            suppressHeap(cell, true);
            Heap visual = new Heap();
            cueHeaps.put(cell, visual); // even empty: suppress the previously installed sprite
            if (art != null) {
                visual.pos = cell;
                visual.seen = true;
                visual.hidden = hidden;
                visual.items.add(gold ? new Gold() : art);
                if (stacked) visual.items.add(art);
                scene.addHeap(visual);
                if (gold && art.image() != ItemSpriteSheet.GOLD && visual.sprite != null) {
                    visual.sprite.view(art).place(cell);
                    visual.sprite.alpha(hidden ? .1f : 1f);
                }
            }
            return visual;
        }

        private void suppressHeap(int cell, boolean suppress) {
            Saved<Heap> saved = heaps.get(cell);
            if (saved != null && saved.object.sprite != null) {
                ((RoomItemArt.SpritePresentation) saved.object.sprite).spdBridge$roomSuppressHeap(suppress);
            }
        }

        void takeCueHeap(int cell, ItemSprite sprite) {
            Heap current = cueHeaps == null ? null : cueHeaps.get(cell);
            if (current != null && current.sprite == sprite) {
                cueHeaps.remove(cell);
                suppressHeap(cell, false);
            }
        }

        void clearCueHeaps() {
            if (cueHeaps == null) return;
            for (IntMap.Entry<Heap> entry : cueHeaps) {
                remove(entry.value.sprite);
                suppressHeap(entry.key, false);
            }
            cueHeaps = null;
        }

        Frame(Snapshot snapshot) {
            this.snapshot = snapshot;
            state = snapshot.state;
            map = snapshot.map;
            entities = state.changed(installed, MirrorSections.ENTITIES) ? snapshot.entities.data : null;
            geometryApplied = map == geometry;
        }

        boolean[] nextFov() { return geometryApplied ? null : map.fov; }

        boolean retainsMotion(RoomEffects.Event cue, CharSprite sprite) {
            if (cue.actor == heroId) {
                Hero hero = Dungeon.hero;
                if (hero == null || hero.sprite != sprite || hero.pos != cue.to || !hero.isAlive()
                        || lastHero == null || lastInventory == null) return false;
                HeroData nextHero = snapshot.hero.data;
                JSONObject record = nextHero.record;
                if (record.optInt("pos", -1) != cue.to || record.optInt("HP") <= 0) return false;
                // Keep only when sprite disguise/class/armor tier will not be replaced on commit.
                if (!Objects.equals(lastHero.sheet, nextHero.sheet)
                        || !Objects.equals(lastHero.portrait, nextHero.portrait)
                        || !Objects.equals(lastHero.record.opt("class"), record.opt("class"))) return false;
                InventoryData nextBag = snapshot.inventory.data;
                if (nextBag != lastInventory && (lastInventory.equipped[1] != nextBag.equipped[1]
                        || !jsonEquals(lastInventory.raw.opt("armor"), nextBag.raw.opt("armor")))) return false;
                return true;
            }
            Ally ally = allies.get(cue.actor);
            if (ally != null) {
                if (ally.hero.sprite != sprite || ally.hero.pos != cue.to || ally.hero.HP <= 0 || !map.fov[cue.to]) return false;
                List<AllyData> nextAllies = entities != null ? entities.allies : allyData;
                for (int i = 0; i < nextAllies.size(); i++) {
                    AllyData data = nextAllies.get(i);
                    if (data.id != cue.actor) continue;
                    // Keep only an intact ally at the motion's final cell with the same sprite identity.
                    return data.seat == ally.seat && data.pos == cue.to && data.hp > 0
                            && data.heroClass == ally.hero.heroClass && data.tier == ally.tier
                            && Objects.equals(data.sheet, ally.sheet);
                }
                return false;
            }
            Saved<Mob> saved = mobs.get(cue.actor);
            if (saved == null || saved.object.sprite != sprite || saved.object.pos != cue.to
                    || saved.object.HP <= 0 || !map.fov[cue.to]) return false;
            if (entities == null) return saved.record.optInt("pos", -1) == cue.to;
            for (int i = 0; i < entities.mobs.length(); i++) {
                JSONObject record = entities.mobs.optJSONObject(i);
                if (record.optInt("id") != cue.actor) continue;
                // Keep only identical actor/art state at the motion's final cell.
                return record.optInt("pos", -1) == cue.to && record.optInt("HP") == saved.object.HP
                        && jsonEqualsExcept(saved.record, record, MOTION_FIELDS);
            }
            return false;
        }

        Char actor(int id) {
            Saved<Mob> arrival = entering == null ? null : entering.get(id);
            return arrival == null ? NativeMirror.this.actor(id) : arrival.object;
        }

        private void geometry(NativePlay.SceneAccess scene) throws IOException, JSONException {
            if (!geometryApplied) {
                try (MirrorBundles scope = snapshot.metadata.scope()) {
                    updateGeometry(map, scene);
                }
                geometryApplied = true;
            }
        }

        private void reveal(RevealData step, NativePlay.SceneAccess scene) throws IOException, JSONException {
            if (geometryApplied) return;
            boolean[] oldFov = geometry.fov;
            geometry(scene);
            try (MirrorBundles scope = snapshot.entities.scope()) {
                if (step != null) {
                    BitSet cells = (BitSet) step.cells.clone();
                    // This may be a coalesced client frame; don't overwrite records we already saw.
                    for (int cell = cells.nextSetBit(0); cell >= 0; cell = cells.nextSetBit(cell + 1)) {
                        if (oldFov[cell]) cells.clear(cell);
                    }
                    revealed = cells;
                    if (!cells.isEmpty()) {
                        applyHeaps(step.heaps, scene, cells);
                        if (cueHeaps != null) for (IntMap.Entry<Heap> entry : cueHeaps) suppressHeap(entry.key, true);
                        heapsStaged = true;
                    }
                    featureDirty.clear();
                    plantsStaged = updateFeatures(level.plants, plants, step.features.plants, cells, Plant.class);
                    trapsStaged = updateFeatures(level.traps, traps, step.features.traps, cells, Trap.class);
                    refreshFeatures(scene);
                    for (int i = 0; i < step.mobs.length(); i++) {
                        JSONObject record = step.mobs.getJSONObject(i);
                        int id = record.getInt("id");
                        if (!cells.get(record.getInt("pos")) || actor(id) != null) continue;
                        Mob mob = load(record, Mob.class);
                        scene.addMob(mob);
                        level.mobs.add(mob);
                        enter(id, new Saved<>(record, mob));
                    }
                    blobsStaged = stageBlobs(step.blobs, cells, map.fov, scene);
                } else {
                    blobsStaged = stageBlobs(List.of(), null, map.fov, scene);
                }
            }
            for (Mob mob : level.mobs) {
                // Moving actors are made visible by their own cue; do not prolong offscreen actors.
                if (mob.sprite != null && mob.isAlive()) mob.sprite.visible = map.fov[mob.pos];
            }
            projectActors(entering);
        }

        private void enter(int id, Saved<Mob> actor) {
            if (entering == null) entering = new IntMap<>();
            entering.put(id, actor);
        }
        Char beginMotion(RoomEffects.Event cue, NativePlay.SceneAccess scene) throws IOException {
            try {
                Char actor = actor(cue.actor);
                if (!geometryApplied) {
                    EntityData incoming = entities;
                    RevealData step = incoming == null ? null : incoming.reveal;
                    if (step != null && step.matches(cue) && (actor instanceof Hero || incoming.hasAlly(cue.actor))) {
                        reveal(step, scene);
                    } else if (step == null && actor == Dungeon.hero) {
                        reveal(null, scene);
                    }
                }
                if (actor != null || entities == null) return actor;
                // Only materialize the arriving actor. HP comes from the motion cue, not the final frame.
                EntityData incoming = entities;
                for (int i = 0; i < incoming.mobs.length(); i++) {
                    JSONObject record = incoming.mobs.getJSONObject(i);
                    if (record.getInt("id") != cue.actor) continue;
                    Mob mob;
                    try (MirrorBundles scope = snapshot.entities.scope()) {
                        mob = load(record, Mob.class);
                    }
                    Saved<Mob> saved = new Saved<>(record, mob);
                    mob.pos = cue.from;
                    mob.HP = Math.min(mob.HT, cue.value);
                    scene.addMob(mob);
                    enter(cue.actor, saved);
                    return mob;
                }
                for (AllyData ally : incoming.allies) {
                    if (ally.id == cue.actor) return addAlly(ally, cue.from, cue.value, scene).hero;
                }
                return null;
            } catch (JSONException failure) {
                throw new IOException("Could not prepare native room motion", failure);
            }
        }

        private void commitArrivals(EntityData incoming) throws JSONException {
            if (entering == null) return;
            mobs.putAll(entering);
            for (int i = 0; i < incoming.mobs.length(); i++) {
                JSONObject record = incoming.mobs.getJSONObject(i);
                int id = record.getInt("id");
                Saved<Mob> arrival = entering.get(id);
                if (arrival == null) continue;
                Mob mob = arrival.object;
                int pos = record.getInt("pos");
                if (mob.pos != pos && mob.sprite != null) mob.sprite.place(pos);
                mob.pos = pos;
                mob.HP = record.getInt("HP");
            }
        }
    }

    void commit(Frame frame, NativePlay.SceneAccess scene, NativeEffects effects) throws IOException {
        MirrorState state = frame.state;
        MapData map = frame.map;
        Snapshot snapshot = frame.snapshot;
        boolean heroChanged = snapshot.heroChanged(lastHero, lastInventory, lastJournal);
        boolean changedEntities = frame.entities != null;
        long start = FrameTrace.begin();
        try {
            EntityData actors = frame.entities;
            frame.geometry(scene);
            if (effects != null) effects.beforeHeapCommit();
            frame.clearCueHeaps();
            if (heroChanged) {
                try (MirrorBundles scope = snapshot.heroScope()) { applyHero(snapshot, scope); }
            }
            boolean changedHeaps = state.changed(installed, MirrorSections.HEAPS);
            if (frame.heapsStaged || changedHeaps) {
                try (MirrorBundles scope = snapshot.heaps.scope()) {
                    applyHeaps(snapshot.heaps.data, scene, changedHeaps ? null : frame.revealed);
                }
            }
            if (effects != null) effects.afterHeapCommit();
            boolean changedFeatures = state.changed(installed, MirrorSections.FEATURES);
            if (frame.plantsStaged || frame.trapsStaged || changedFeatures) {
                FeatureData next = snapshot.features.data;
                // Staging can replace a retained final record with its pre-impact version.
                try (MirrorBundles scope = snapshot.features.scope()) {
                    applyFeatures(next, scene, frame.plantsStaged || changedFeatures, frame.trapsStaged || changedFeatures,
                            changedFeatures ? null : frame.revealed);
                }
            }
            if (actors != null || frame.blobsStaged) {
                try (MirrorBundles scope = snapshot.entities.scope()) {
                    if (actors != null) {
                        frame.commitArrivals(actors);
                        applyEntities(actors, scene, effects, frame.blobsStaged);
                    } else applyBlobs(snapshot.entities.data.blobs, scene);
                }
            }
            syncAllies(scene); // The initial floor is installed before a GameScene exists.
            Saved<Mob> boss = mobs.get(bossId);
            if (boss == null) {
                if (changedEntities) BossHealthBar.assignBoss(null);
            } else {
                BossHealthBar.assignBoss(boss.object);
                BossHealthBar.bleed(bossBleeding);
            }
            if (map.meta.music != playing) {
                map.meta.music.play();
                playing = map.meta.music;
            }
            if (map != geometry || changedEntities) GameScene.afterObserve();
            if (heroChanged || changedEntities) GameScene.sortMobSprites();
            geometry = map;
            installed = state;
            projectActors();
        } catch (IOException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IOException("Could not update native mirror", failure);
        } finally {
            FrameTrace.end(FrameTrace.Phase.MIRROR_COMMIT, start);
        }
    }

    private void updateGeometry(MapData map, NativePlay.SceneAccess scene) throws JSONException, IOException {
        boolean metadataChanged = geometry.meta != map.meta;
        int changedCustom = metadataChanged ? changedLayers(geometry.meta.raw, map.meta.raw) : 0;
        boolean changedTransitions = metadataChanged && changedRecords(geometry.meta.raw, map.meta.raw, "transitions");
        terrainDirty.clear();
        fogDirty.clear();
        for (int i = 0; geometry.grid != map.grid && i < map.cells; i++) {
            if (geometry.terrain[i] != map.terrain[i]) terrainDirty.set(i);
            if (geometry.fov[i] != map.fov[i] || geometry.visited[i] != map.visited[i]
                    || geometry.mapped[i] != map.mapped[i]) fogDirty.set(i);
        }
        applyMap(map, geometry.grid != map.grid, changedTransitions, changedCustom);
        for (int cell = terrainDirty.nextSetBit(0); cell >= 0; cell = terrainDirty.nextSetBit(cell + 1)) {
            if (level.insideMap(cell)) level.updateCellFlags(cell);
            updateDiscoverable(cell);
            int x = cell % map.width, y = cell / map.width;
            for (int row = Math.max(0, y - 1); row <= Math.min(map.height - 1, y + 1); row++) {
                fogDirty.set(row * map.width + Math.max(0, x - 1), row * map.width + Math.min(map.width, x + 2));
            }
        }
        if (scene != null) {
            if (changedCustom != 0) scene.rebuildCustomTiles();
            if (!terrainDirty.isEmpty()) scene.updateTerrainCells(terrainDirty);
            if (!fogDirty.isEmpty()) scene.updateFogCells(fogDirty);
        }
    }

    private Ally addAlly(AllyData data, int cell, int hp, NativePlay.SceneAccess scene) {
        Hero hero = new Hero();
        hero.heroClass = data.heroClass;
        hero.pos = cell;
        hero.HT = data.ht;
        hero.HP = Math.min(hp, data.ht);
        HeroSprite sprite = NativePlay.allySprite(hero, data.tier, data.sheet);
        scene.addAlly(sprite);
        Ally ally = new Ally(hero, sprite, data.tier, data.seat, data.sheet);
        allies.put(data.id, ally);
        return ally;
    }

    private void projectActors() { projectActors(null); }

    private void projectActors(IntMap<Saved<Mob>> entering) {
        projected.clear();
        projected.put(heroId, Dungeon.hero);
        for (IntMap.Entry<Saved<Mob>> entry : mobs) projected.put(entry.key, entry.value.object);
        if (entering != null) {
            for (IntMap.Entry<Saved<Mob>> entry : entering) projected.put(entry.key, entry.value.object);
        }
        for (Map.Entry<Integer, Ally> entry : allies.entrySet()) {
            projected.put(entry.getKey(), entry.getValue().hero);
        }
        NativePlay.projectActors(projected);
    }

    private void updateDiscoverable(int changed) {
        for (int offset : PathFinder.NEIGHBOURS9) {
            int cell = changed + offset;
            if (cell < 0 || cell >= level.length()) continue;
            boolean visible = false;
            for (int adjacent : PathFinder.NEIGHBOURS9) {
                int n = cell + adjacent;
                if (n >= 0 && n < level.length() && level.map[n] != Terrain.WALL && level.map[n] != Terrain.WALL_DECO) {
                    visible = true;
                    break;
                }
            }
            if (level.discoverable[cell] != visible) fogDirty.set(cell);
            level.discoverable[cell] = visible;
        }
    }

    /** Refresh the vanilla bag while AlchemyScene is open. No floor view lives in that scene. */
    void updateAlchemyInventory(MirrorState state) throws IOException {
        Snapshot snapshot = snapshot(state);
        if (!snapshot.heroChanged(lastHero, lastInventory, lastJournal)) return;
        long start = FrameTrace.begin();
        try (MirrorBundles scope = snapshot.heroScope()) {
            applyHero(snapshot, scope);
        } catch (IOException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IOException("Could not update alchemy mirror inventory", failure);
        } finally {
            FrameTrace.end(FrameTrace.Phase.MIRROR_COMMIT, start);
        }
    }

    private Snapshot snapshot(MirrorState state) throws IOException {
        if (validated != null && validated.state == state) return validated;
        if (state.prepared != null) return validated = state.prepared;
        long start = FrameTrace.begin();
        try {
            return validated = prepare(state, validated);
        } finally {
            FrameTrace.end(FrameTrace.Phase.MIRROR_FRAME, start);
        }
    }

    /** Detached validation only: no object restoration, scene work or upload. */
    static Snapshot prepare(MirrorState state, Snapshot previous) throws IOException {
        try {
            return new Snapshot(state, previous);
        } catch (JSONException failure) {
            throw new IOException("Invalid native room snapshot", failure);
        }
    }

    private static final class Part<T> {
        final T data;
        final int nodes;
        final MirrorBundles.Approval approval;

        Part(T data, Check check) {
            this.data = data;
            nodes = check.nodes;
            approval = new MirrorBundles.Approval(check.types, check.references);
        }

        MirrorBundles scope() { return new MirrorBundles(approval); }
    }

    static final class Snapshot {
        final MirrorState state;
        final MapData map;
        final Part<MapMetadata> metadata;
        final Part<HeroData> hero;
        final Part<InventoryData> inventory;
        final Part<JSONObject> journal;
        final Part<EntityData> entities;
        final Part<HeapData> heaps;
        final Part<FeatureData> features;
        private int remaining;

        Snapshot(MirrorState state, Snapshot previous) throws IOException, JSONException {
            this.state = state;
            if (previous != null && !state.matchedMods.equals(previous.state.matchedMods)) previous = null;
            if (state.depth < 1 || state.depth > FloorSpec.MAX_DEPTH || state.branch < 0 || state.branch > FloorSpec.MAX_BRANCH) {
                throw invalid("floor identifier");
            }
            MirrorState old = previous == null ? null : previous.state;
            MapData oldMap = previous == null ? null : previous.map;
            boolean changedMap = state.changed(old, MirrorSections.MAP);
            boolean changedGrid = state.changed(old, MirrorGrid.SEGMENT);
            MapMetadata meta = changedMap ? new MapMetadata(json(state.text(MirrorSections.MAP))) : previous.metadata.data;
            map = changedMap || changedGrid ? new MapData(meta, state.section(MirrorGrid.SEGMENT), oldMap) : oldMap;
            // Preserve the old charge for the four grid arrays and their leaves.
            remaining = MAX_NODES - 4 * (1 + map.cells);
            metadata = part(MirrorSections.MAP, changedMap ? null : previous.metadata, (check, raw) -> check.map());
            if (!changedMap && changedGrid) map.checkFootprints();

            boolean resized = oldMap == null || oldMap.width != map.width || oldMap.height != map.height;
            hero = part(MirrorSections.HERO, resized || state.changed(old, MirrorSections.HERO) ? null : previous.hero, Check::hero);
            inventory = part(MirrorSections.INVENTORY,
                    resized || state.changed(old, MirrorSections.INVENTORY) ? null : previous.inventory, Check::inventory);
            journal = part(MirrorSections.JOURNAL,
                    resized || state.changed(old, MirrorSections.JOURNAL) ? null : previous.journal, Check::journal);
            entities = part(MirrorSections.ENTITIES,
                    resized || state.changed(old, MirrorSections.ENTITIES) ? null : previous.entities, Check::entities);
            heaps = part(MirrorSections.HEAPS,
                    resized || state.changed(old, MirrorSections.HEAPS) ? null : previous.heaps, Check::heaps);
            features = part(MirrorSections.FEATURES,
                    resized || state.changed(old, MirrorSections.FEATURES) ? null : previous.features, Check::features);

            if (oldMap != map && changedGrid) {
                if (previous != null && entities == previous.entities) checkVisible(entities.data.visible, map);
                if (previous != null && heaps == previous.heaps) checkSeen(heaps.data.seen, map);
                if (previous != null && features == previous.features) checkSeen(features.data.seen, map);
            }
            if (entities.data.actorIds.contains(hero.data.actor)
                    || entities.data.reveal != null && entities.data.reveal.actorIds.contains(hero.data.actor)) {
                throw invalid("duplicate seat actor ID");
            }
        }

        int cells() { return map.cells; }

        private <T> Part<T> part(int id, Part<T> retained, PartReader<T> reader) throws IOException, JSONException {
            if (retained == null) {
                Check check = new Check(map, remaining, state.matchedMods);
                JSONObject raw = id == MirrorSections.MAP ? map.meta.raw : json(state.text(id));
                check.tree(raw, 0, id == MirrorSections.INVENTORY);
                retained = new Part<>(reader.read(check, raw), check);
            }
            remaining -= retained.nodes;
            if (remaining < 0) throw invalid("snapshot structure is too large");
            return retained;
        }

        boolean heroChanged(HeroData self, InventoryData bag, JSONObject notes) {
            return self != hero.data || bag != inventory.data || notes != journal.data;
        }

        MirrorBundles heroScope() {
            return new MirrorBundles(hero.approval, inventory.approval, journal.approval);
        }

        MirrorBundles scope() {
            return new MirrorBundles(metadata.approval, hero.approval, inventory.approval, journal.approval,
                    entities.approval, heaps.approval, features.approval);
        }
    }

    @FunctionalInterface private interface PartReader<T> {
        T read(Check check, JSONObject raw) throws IOException;
    }

    private static void checkSeen(BitSet seen, MapData map) throws IOException {
        for (int i = seen.nextSetBit(0); i >= 0; i = seen.nextSetBit(i + 1)) {
            if (map.terrain[i] == MirrorTerrain.UNKNOWN || !(map.visited[i] || map.fov[i])) throw invalid("hidden retained feature");
        }
    }

    private void applyMap(MapData map, boolean gridChanged, boolean transitions, int layers) throws JSONException, IOException {
        if (gridChanged) {
            int[] render = MirrorTerrain.get(level);
            if (render == null) MirrorTerrain.install(level, map.terrain.clone());
            else System.arraycopy(map.terrain, 0, render, 0, map.cells);
            for (int i = 0; i < map.cells; i++) {
                // Native simulation helpers expect Terrain.flags to be indexable and unseen cells to be solid.
                level.map[i] = map.terrain[i] == MirrorTerrain.UNKNOWN ? Terrain.WALL : map.terrain[i];
            }
            System.arraycopy(map.visited, 0, level.visited, 0, map.cells);
            System.arraycopy(map.mapped, 0, level.mapped, 0, map.cells);
            System.arraycopy(map.fov, 0, level.heroFOV, 0, map.cells);
        }
        level.locked = map.meta.locked;
        level.feeling = map.meta.feeling;
        level.viewDistance = map.meta.distance;
        if (Dungeon.hero != null) Dungeon.hero.fieldOfView = level.heroFOV;
        if (transitions) {
            level.transitions.clear();
            level.transitions.addAll(loadList(map.meta.raw, "transitions", LevelTransition.class));
        }
        if ((layers & 1) != 0) replace(level.customTiles, loadList(map.meta.raw, TILE_LAYERS[0], CustomTilemap.class));
        if ((layers & 2) != 0) replace(level.customTerrain, loadList(map.meta.raw, TILE_LAYERS[1], CustomTilemap.class));
        if ((layers & 4) != 0) replace(level.customWalls, loadList(map.meta.raw, TILE_LAYERS[2], CustomTilemap.class));
    }

    private static boolean activeCloak(JSONObject record) {
        return CloakOfShadows.class.getName().equals(record.opt(TYPE)) && record.has("buff");
    }

    private static CharSprite.State persistentHeroState(Buff buff) {
        if (buff instanceof Light || buff instanceof GuidingLight.Illuminated) return CharSprite.State.ILLUMINATED;
        // Stasis also increments hero.invisible but doesn't fade the sprite.
        if (buff instanceof Invisibility || buff instanceof CloakOfShadows.cloakStealth) return CharSprite.State.INVISIBLE;
        if (buff instanceof Burning) return CharSprite.State.BURNING;
        if (buff instanceof Levitation) return CharSprite.State.LEVITATING;
        if (buff instanceof Paralysis || buff instanceof TimeStasis || buff instanceof TimekeepersHourglass.timeStasis) {
            return CharSprite.State.PARALYSED;
        }
        if (buff instanceof Barrier || buff instanceof Blocking.BlockBuff || buff instanceof DivineIntervention.DivineShield) {
            return CharSprite.State.SHIELDED;
        }
        return null;
    }

    private static int refreshHeroBuffFx(Set<Buff> buffs, boolean on) {
        int states = 0;
        for (Buff buff : buffs) {
            if (buff instanceof Frost) {
                states |= (1 << CharSprite.State.FROZEN.ordinal()) | (1 << CharSprite.State.PARALYSED.ordinal());
                continue;
            }
            CharSprite.State persistent = persistentHeroState(buff);
            if (persistent == null) buff.fx(on);
            else states |= 1 << persistent.ordinal();
        }
        return states;
    }

    // ItemStatusHandler keys are flat fields of the hero section, not item records.
    private static final class Identification {
        static final Identification POTIONS = new Identification(Generator.Category.POTION);
        static final Identification RINGS = new Identification(Generator.Category.RING);
        static final Identification SCROLLS = new Identification(Generator.Category.SCROLL);
        final String[] labels, known;

        Identification(Generator.Category category) {
            labels = new String[category.classes.length];
            known = new String[labels.length];
            for (int i = 0; i < labels.length; i++) {
                String item = category.classes[i].getSimpleName();
                labels[i] = item + "_label";
                known[i] = item + "_known";
            }
        }
    }

    private static boolean anyChanged(JSONObject old, JSONObject next, String[] keys) {
        for (String key : keys) if (changedRecords(old, next, key)) return true;
        return false;
    }

    private static final String[] ITEM_HERO_FIELDS = {"class", "subClass", "lvl", "talents_tier_1",
            "talents_tier_2", "talents_tier_3", "talents_tier_4", "replacements"};

    // ItemSlot derives strength, levels and weapon charges from the hero. Compare the
    // display inputs, not the buff records: a cooldown ticking isn't a bag change.
    private static int itemBuffFlags(Hero hero) {
        return (hero.belongings.lostInventory() ? 1 : 0) | (hero.buff(Degrade.class) != null ? 2 : 0)
                | (hero.buff(EnhancedRings.class) != null ? 4 : 0) | (hero.buff(ScrollEmpower.class) != null ? 8 : 0)
                | (hero.buff(WildMagic.WildMagicTracker.class) != null ? 16 : 0);
    }

    private static int weaponCharges(Hero hero) {
        MeleeWeapon.Charger buff = hero.buff(MeleeWeapon.Charger.class);
        return buff == null ? -1 : buff.charges;
    }

    private static int wandBoost(Hero hero) {
        WandOfMagicMissile.MagicCharge buff = hero.buff(WandOfMagicMissile.MagicCharge.class);
        return buff == null ? 0 : buff.level();
    }

    private static final Set<String> MOTION_HERO = Set.of("pos", "prev_pos", "HP", "time", "buffs");
    private static final Map<Class<?>, BuffTick> BUFF_TICKS = Map.of(
            Hunger.class, new BuffTick(scalar(Hunger.class, "level"), scalar(Hunger.class, "partialDamage")),
            Regeneration.class, new BuffTick(scalar(Regeneration.class, Regeneration.PARTIAL_REGEN, "partialRegen")),
            Poison.class, new BuffTick(scalar(Poison.class, "left")),
            Burning.class, new BuffTick(scalar(Burning.class, "left"), scalar(Burning.class, "acted"),
                    scalar(Burning.class, "burnIncrement"), scalar(Burning.class, "next_dmg", "nextHit")),
            Momentum.class, new BuffTick(scalar(Momentum.class, "stacks", "momentumStacks"),
                    scalar(Momentum.class, "freerun_turns", "freerunTurns"),
                    scalar(Momentum.class, "freerun_CD", "freerunCooldown")),
            // Keep the source for a fading bleed. The scalar also feeds the incoming-damage HUD.
            Bleeding.class, new BuffTick(scalar(Bleeding.class, "level")));
    private static final Set<String> BUFF_TIME = Set.of("time");
    private int restoredViewDistance;
    private final BitSet tickedBuffs = new BitSet();

    private boolean applyHeroMotion(JSONObject next, Hero hero, MirrorBundles scope) throws JSONException {
        JSONObject before = lastHero.record;
        if (((NativePlay.HeroBuffCache) hero).roomBuffRevision() != buffRevision
                || level.viewDistance != restoredViewDistance || !jsonEqualsExcept(before, next, MOTION_HERO)) return false;
        if (before == next) {
            applyHeroScalars(next, hero);
            return true;
        }
        JSONArray old = before.getJSONArray("buffs"), incoming = next.getJSONArray("buffs");
        if (incoming.length() != savedBuffs.length) return false;
        tickedBuffs.clear();
        for (int i = 0; i < incoming.length(); i++) {
            JSONObject was = old.getJSONObject(i), now = incoming.getJSONObject(i);
            if (jsonEquals(was, now)) continue;
            Buff live = savedBuffs[i];
            if (live == null || live.target != hero || !attachedBuffs.contains(live)) return false;
            if (!exactVanilla(now, live, scope)) return false;
            BuffTick tick = BUFF_TICKS.get(live.getClass());
            // Other exact vanilla buffs may only change Actor's timestamp. In all cases
            // leave the ID, attachment, FX, and any non-serialized state alone.
            if (tick == null ? !jsonEqualsExcept(was, now, BUFF_TIME) : !tick.accepts(was, now)) return false;
            tickedBuffs.set(i);
        }
        // Commit only after checking the entire record (including equipment, classes and IDs).
        for (int i = tickedBuffs.nextSetBit(0); i >= 0; i = tickedBuffs.nextSetBit(i + 1)) {
            JSONObject record = incoming.getJSONObject(i);
            Buff live = savedBuffs[i];
            ((NativePlay.MotionTime) live).roomTime((float) record.optDouble("time", 0));
            BuffTick tick = BUFF_TICKS.get(live.getClass());
            if (tick != null) for (Scalar scalar : tick.scalars) scalar.copy(live, record);
        }
        applyHeroScalars(next, hero);
        return true;
    }

    private static boolean exactVanilla(JSONObject record, Object live, MirrorBundles scope) {
        return !record.has(ContentBundles.ID) && !record.has(ContentBundles.KIND)
                && live.getClass().getName().equals(record.opt(TYPE)) && scope.objectType(record) == live.getClass();
    }

    private static final class BuffTick {
        final Set<String> keys = new HashSet<>();
        final Scalar[] scalars;

        BuffTick(Scalar... scalars) {
            this.scalars = scalars;
            keys.add("time");
            for (Scalar scalar : scalars) keys.add(scalar.key);
        }

        boolean accepts(JSONObject before, JSONObject after) {
            if (!jsonEqualsExcept(before, after, keys)) return false;
            for (Scalar scalar : scalars) if (!scalar.accepts(after)) return false;
            return true;
        }
    }

    private static final class Scalar {
        final String key;
        final Field field;

        Scalar(String key, Field field) {
            this.key = key;
            this.field = field;
        }

        boolean accepts(JSONObject record) {
            return isScalar(record.opt(key), field.getType());
        }

        void copy(Object target, JSONObject record) {
            Object value = record.opt(key);
            try {
                if (field.getType() == float.class) field.setFloat(target, ((Number) value).floatValue());
                else if (field.getType() == boolean.class) field.setBoolean(target, (Boolean) value);
                else field.setInt(target, ((Number) value).intValue());
            } catch (IllegalAccessException failure) {
                throw new IllegalStateException("Cannot copy native mirror scalar " + field, failure);
            }
        }
    }

    private static boolean isScalar(Object value, Class<?> type) {
        if (type == float.class) return value instanceof Number && Float.isFinite(((Number) value).floatValue());
        if (type == boolean.class) return value instanceof Boolean;
        return value instanceof Integer || value instanceof Long && ((Long) value).longValue() == ((Long) value).intValue();
    }

    private static Scalar scalar(Class<?> owner, String name) { return scalar(owner, name, name); }

    private static Scalar scalar(Class<?> owner, String key, String name) {
        return new Scalar(key, nativeField(owner, name));
    }

    private static Field nativeField(Class<?> owner, String name) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (NoSuchFieldException failure) {
            throw new IllegalStateException("Missing native mirror field " + owner.getName() + "." + name, failure);
        }
    }

    private static Object nativeValue(Field field, Object target) {
        try {
            return field.get(target);
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException("Cannot read native mirror field " + field, failure);
        }
    }

    private static void applyHeroScalars(JSONObject next, Hero hero) throws JSONException {
        hero.pos = next.getInt("pos");
        hero.HP = next.getInt("HP");
        NativePlay.motionFields(hero, next.optInt("prev_pos"), (float) next.optDouble("time", 0));
        hero.needsIncomingDOTUpdate = true;
    }

    // BuffIndicator keys its buttons by object, not by class, ID or icon. A replacement
    // needs a relayout even when it looks identical, or clicks still inspect the old buff.
    private static final class BuffStatus {
        Buff target;
        int icon, fade;
        Buff.buffType type;
        String text;
        long rg, ba, addRG, addBA;

        boolean update(Buff buff, int index, Image tint) {
            int f = Float.floatToIntBits(buff.iconFadePercent());
            String t = buff.iconTextDisplay();
            tint.resetColor();
            // Mirrored registered art is immutable on this instance. Don't load its PNG to compare it.
            if (!(buff instanceof RegisteredBuff)) buff.tintIcon(tint);
            long r = pair(tint.rm, tint.gm), b = pair(tint.bm, tint.am);
            long ar = pair(tint.ra, tint.ga), ab = pair(tint.ba, tint.aa);
            boolean changed = buff != target || index != icon || f != fade || !Objects.equals(t, text)
                    || type != buff.type || r != rg || b != ba || ar != addRG || ab != addBA;
            target = buff; icon = index; fade = f; text = t;
            type = buff.type;
            rg = r; ba = b; addRG = ar; addBA = ab;
            return changed;
        }

        private static long pair(float a, float b) {
            return (long) Float.floatToIntBits(a) << 32 | (Float.floatToIntBits(b) & 0xffffffffL);
        }
    }

    private void refreshHeroHud() {
        int n = 0;
        boolean changed = false;
        for (Buff buff : attachedBuffs) {
            int icon = buff.icon();
            if (icon == BuffIndicator.NONE) continue;
            if (n == heroHud.size()) heroHud.add(new BuffStatus());
            changed |= heroHud.get(n++).update(buff, icon, buffTint);
        }
        while (heroHud.size() > n) {
            heroHud.remove(heroHud.size() - 1);
            changed = true;
        }
        if (changed) BuffIndicator.refreshHero();
    }

    private void applyHero(Snapshot snapshot, MirrorBundles scope) throws JSONException, IOException {
        HeroData self = snapshot.hero.data;
        InventoryData bag = snapshot.inventory.data;
        JSONObject journal = snapshot.journal.data;
        boolean changedJournal = journal != lastJournal, changedInventory = bag != lastInventory;
        Hero hero = Dungeon.hero;
        int oldPos = hero.pos;
        int oldTier = hero.tier();
        HeroClass oldClass = hero.heroClass;
        boolean alive = hero.isAlive();
        CharSprite sprite = hero.sprite;
        boolean potionLabels = changedJournal && anyChanged(lastJournal, journal, Identification.POTIONS.labels);
        boolean ringLabels = changedJournal && anyChanged(lastJournal, journal, Identification.RINGS.labels);
        boolean scrollLabels = changedJournal && anyChanged(lastJournal, journal, Identification.SCROLLS.labels);
        boolean labelsChanged = potionLabels || ringLabels || scrollLabels;
        boolean potions = potionLabels || changedJournal && anyChanged(lastJournal, journal, Identification.POTIONS.known);
        boolean rings = ringLabels || changedJournal && anyChanged(lastJournal, journal, Identification.RINGS.known);
        boolean scrolls = scrollLabels || changedJournal && anyChanged(lastJournal, journal, Identification.SCROLLS.known);
        boolean newPlaceholders = labelsChanged || changedInventory && (lastInventory == null
                || changedRecords(lastInventory.raw, bag.raw, "placeholders") || changedRecords(lastInventory.raw, bag.raw, "placements"));
        boolean repaint = GameScene.updateItemDisplays || potions || rings || scrolls || newPlaceholders
                || self.gold != Dungeon.gold || self.energy != Dungeon.energy
                || lastHero == null || self != lastHero && anyChanged(lastHero.record, self.record, ITEM_HERO_FIELDS);
        int strength = repaint ? 0 : hero.STR(), flags = repaint ? 0 : itemBuffFlags(hero);
        int charges = repaint ? 0 : weaponCharges(hero), boost = repaint ? 0 : wandBoost(hero);
        if (potions || rings || scrolls) {
            Bundle bundle = MirrorBundles.wrap(journal);
            if (potions) Potion.restore(bundle);
            if (rings) Ring.restore(bundle);
            if (scrolls) Scroll.restore(bundle);
        }
        Dungeon.gold = self.gold;
        Dungeon.energy = self.energy;
        if (changedJournal) {
            boolean completed = journal.getBoolean("ghostQuestCompleted");
            repaint |= NativePlay.ghostQuestCompleted() != completed;
            NativePlay.ghostQuestCompleted(completed);
        }
        boolean changedArt = NativePlay.localHeroArt(self.sheet, self.portrait);

        boolean simple = lastHero != null && !labelsChanged && (!changedInventory || canRebind(bag, scope, newPlaceholders))
                && applyHeroMotion(self.record, hero, scope);
        int oldBuffStates = 0;
        if (!simple) {
            Set<Buff> oldBuffs = hero.buffs();
            if (sprite != null) oldBuffStates = refreshHeroBuffFx(oldBuffs, false);
            repaint = restoreHeroInventory(self, bag, hero, oldBuffs, scope, labelsChanged, newPlaceholders,
                    repaint || changedInventory);
            restoredViewDistance = level.viewDistance;
            attachedBuffs = hero.buffs(); // Includes non-serialized equipment passives, in UI order.
            buffRevision = ((NativePlay.HeroBuffCache) hero).roomBuffRevision();
        } else if (changedInventory) {
            repaint = applyCharges(bag, repaint || !unchangedInventoryLayout);
            if (unchangedInventoryLayout) {
                // Advance the baseline, including enclosing bag records, without rebinding slots or items.
                for (int i = 0; i < bag.ids.length; i++) inventory.get(bag.ids[i]).record = bag.items.get(i);
            } else {
                rebindBackpack(bag, hero, scope);
                repaint = bindInventory(bag, hero, scope, newPlaceholders, repaint, Dungeon.quickslot);
            }
        }
        hero.resting = self.resting;
        hero.fieldOfView = level.heroFOV;
        hero.ready = hero.isAlive();
        heroId = self.actor;
        ActionIndicator.clearAction();
        if (self.actionBuff > 0 && hero.isAlive()) {
            for (Buff buff : attachedBuffs) {
                if (buff instanceof ActionIndicator.Action && buff.id() == self.actionBuff) {
                    ActionIndicator.setAction((ActionIndicator.Action) buff);
                    break;
                }
            }
        }

        if (changedJournal && (changedRecords(lastJournal, journal, "records") || changedRecords(lastJournal, journal, "next_custom_id"))) {
            Notes.restoreFromBundle(MirrorBundles.wrap(journal));
            GameScene.updateKeyDisplay();
        }
        if (sprite != null) {
            boolean spriteDead = !sprite.alive || isDeadAnim(sprite);
            boolean revived = (!alive || spriteDead) && hero.isAlive();
            if (revived) {
                reviveSprite(sprite, hero.pos, true);
                GameScene.updateAvatar();
            } else if (oldPos != hero.pos) {
                sprite.turnTo(oldPos, hero.pos);
                sprite.place(hero.pos);
            }
            if (sprite instanceof HeroSprite && (oldTier != hero.tier() || oldClass != hero.heroClass || changedArt)) {
                if (hero.isAlive() && isDeadAnim(sprite)) sprite.play(null, true);
                ((HeroSprite) sprite).disguise(hero.heroClass);
                GameScene.updateAvatar();
            } else if (alive && !hero.isAlive()) {
                sprite.die();
            }
            if (!simple) updateHeroBuffFx(sprite, oldBuffStates);
            else if (revived && hero.paralysed > 0) sprite.add(CharSprite.State.PARALYSED);
        }
        refreshHeroHud();
        // Vanilla restore can request a refresh while rebuilding unchanged items and buffs.
        // Preserve requests pending on entry and let later UI work add its own.
        GameScene.updateItemDisplays = repaint || strength != hero.STR() || flags != itemBuffFlags(hero)
                || charges != weaponCharges(hero) || boost != wandBoost(hero);
        lastHero = self;
        lastInventory = bag;
        lastJournal = journal;
    }

    private static final Set<String> ITEM_SLOT = Set.of("quickslotpos");
    private static final Set<String> STACK_FIELDS = Set.of("quickslotpos", "quantity");
    private static final Set<String> BAG_FIELDS = Set.of("quickslotpos", "inventory");

    private static final Set<String> WAND_CHARGE = Set.of("curCharges", "curChargeKnown", "partialCharge");
    private static final Set<String> PACK_WAND_CHARGE = Set.of("quickslotpos", "curCharges", "curChargeKnown", "partialCharge");
    private static final Set<String> STAFF_CHARGE = Set.of("quickslotpos", "wand");
    private static final Set<String> ARTIFACT_CHARGE = Set.of("quickslotpos", "charge", "partialcharge");
    private static final Field STAFF_WAND = nativeField(MagesStaff.class, "wand");
    private static final Scalar ARTIFACT_COUNT = scalar(Artifact.class, "charge");
    private static final Scalar ARTIFACT_PARTIAL = scalar(Artifact.class, "partialcharge", "partialCharge");
    private static final Field ROSE_GHOST = nativeField(DriedRose.class, "ghost");
    private static final Field ROSE_GHOST_ID = nativeField(DriedRose.class, "ghostID");
    private static final Field ARTIFACT_COOLDOWN = nativeField(Artifact.class, "cooldown");
    private static final Field SPRITE_CUR_ANIM = nativeField(MovieClip.class, "curAnim");
    private static final Field CHAR_SPRITE_DIE = nativeField(CharSprite.class, "die");

    static boolean isDeadAnim(CharSprite sprite) {
        if (sprite == null) return false;
        Object cur = nativeValue(SPRITE_CUR_ANIM, sprite);
        Object die = nativeValue(CHAR_SPRITE_DIE, sprite);
        return cur != null && cur == die;
    }

    static void reviveSprite(CharSprite sprite, int cell, boolean localHero) {
        if (sprite == null) return;
        if (!sprite.alive) sprite.revive();
        if (sprite.listener == null) sprite.listener = sprite;
        // CharSprite.play(Animation) ignores any animation while curAnim == die; force-clear it first.
        sprite.play(null, true);
        sprite.paused = false;
        sprite.visible = true;
        sprite.resetColor();
        sprite.place(cell);
        if (localHero && sprite instanceof HeroSprite) ((HeroSprite) sprite).updateArmor();
        else sprite.idle();
    }
    private final BitSet chargedItems = new BitSet();
    private boolean unchangedInventoryLayout;

    private boolean canRebind(InventoryData next, MirrorBundles scope, boolean newPlaceholders) {
        if (!Arrays.equals(lastInventory.equipped, next.equipped)) return false;
        int equipped = 0;
        for (int id : next.equipped) if (id != 0) equipped++;
        chargedItems.clear();
        // Preorder item IDs plus each bag's child count describe the full layout.
        unchangedInventoryLayout = !newPlaceholders && Arrays.equals(lastInventory.ids, next.ids);
        for (int i = 0; i < next.ids.length; i++) {
            JSONObject record = next.items.get(i);
            Saved<Item> saved = inventory.get(next.ids[i]);
            if (saved != null) {
                boolean bag = saved.object instanceof Bag;
                if (unchangedInventoryLayout) {
                    JSONArray children = record.optJSONArray("inventory");
                    unchangedInventoryLayout = !changedRecords(saved.record, record, "quickslotpos")
                            && (!bag || children != null && saved.record.optJSONArray("inventory").length() == children.length());
                }
                if (jsonEqualsExcept(saved.record, record, bag ? BAG_FIELDS : ITEM_SLOT)) continue;
                if (canCopyCharges(saved, record, scope)) {
                    chargedItems.set(i);
                    continue;
                }
            }
            unchangedInventoryLayout = false;
            // Do not relink equipment/ghost gear, restore an arbitrary artifact or proxy in place,
            // or change an active cloak's nested buff (including its timer) on the incremental path.
            if (i < equipped || activeCloak(record) || record.has(ContentBundles.ID)
                    || saved != null && (activeCloak(saved.record) || saved.object instanceof Artifact
                    || saved.record.has(ContentBundles.ID))) return false;
        }
        if (unchangedInventoryLayout) return true;
        for (Map.Entry<Integer, Saved<Item>> entry : inventory.entrySet()) {
            JSONObject record = entry.getValue().record;
            if ((activeCloak(record) || record.has(ContentBundles.ID)) && !next.idSet.contains(entry.getKey())) return false;
        }
        return true;
    }

    private static boolean canCopyCharges(Saved<Item> saved, JSONObject record, MirrorBundles scope) {
        Item item = saved.object;
        // A charge target must be a validated vanilla instance, not merely assignable to a base class.
        if (record.has("inventory") || !exactVanilla(record, item, scope)) return false;
        if (item instanceof Wand) return wandChargeRecord(saved.record, record, PACK_WAND_CHARGE);
        if (item.getClass() == MagesStaff.class && jsonEqualsExcept(saved.record, record, STAFF_CHARGE)) {
            Wand wand = (Wand) nativeValue(STAFF_WAND, item);
            JSONObject before = saved.record.optJSONObject("wand"), after = record.optJSONObject("wand");
            return wand != null && after != null && exactVanilla(after, wand, scope)
                    && wandChargeRecord(before, after, WAND_CHARGE);
        }
        return item instanceof Artifact && jsonEqualsExcept(saved.record, record, ARTIFACT_CHARGE)
                && ARTIFACT_COUNT.accepts(record) && ARTIFACT_PARTIAL.accepts(record);
    }

    private static boolean wandChargeRecord(JSONObject before, JSONObject after, Set<String> fields) {
        return jsonEqualsExcept(before, after, fields) && isScalar(after.opt("curCharges"), int.class)
                && isScalar(after.opt("curChargeKnown"), boolean.class) && isScalar(after.opt("partialCharge"), float.class);
    }

    private boolean applyCharges(InventoryData next, boolean repaint) {
        for (int i = chargedItems.nextSetBit(0); i >= 0; i = chargedItems.nextSetBit(i + 1)) {
            Item item = inventory.get(next.ids[i]).object;
            JSONObject record = next.items.get(i);
            if (item instanceof Artifact) {
                repaint = copyArtifactCharge((Artifact) item, record, repaint);
            } else {
                Wand wand = item instanceof Wand ? (Wand) item : (Wand) nativeValue(STAFF_WAND, item);
                if (item != wand) record = record.optJSONObject("wand");
                boolean known = record.optBoolean("curChargeKnown");
                int count = record.optInt("curCharges");
                repaint = repaint || wand.levelKnown && (wand.curChargeKnown != known || known && wand.curCharges != count);
                wand.curCharges = count;
                wand.curChargeKnown = known;
                wand.partialCharge = ((Number) record.opt("partialCharge")).floatValue();
            }
        }
        return repaint;
    }

    private static boolean copyArtifactCharge(Artifact item, JSONObject record, boolean repaint) {
        int next = record.optInt("charge");
        boolean changed = (int) nativeValue(ARTIFACT_COUNT.field, item) != next;
        boolean rose = item.getClass() == DriedRose.class;
        // DriedRose.status() can resolve a live actor and rewrite its link. Do not call it here.
        String oldStatus = changed && !repaint && !rose ? item.status() : null;
        ARTIFACT_COUNT.copy(item, record);
        ARTIFACT_PARTIAL.copy(item, record);
        if (!changed) return repaint;
        repaint = repaint || (rose ? roseChargeVisible(item) : !Objects.equals(oldStatus, item.status()));
        if (item.getClass() == HornOfPlenty.class) {
            // The horn's fill level also changes the icon, even if the charge text is hidden.
            int image = next >= 8 ? ItemSpriteSheet.ARTIFACT_HORN4 : next >= 5 ? ItemSpriteSheet.ARTIFACT_HORN3
                    : next >= 2 ? ItemSpriteSheet.ARTIFACT_HORN2 : ItemSpriteSheet.ARTIFACT_HORN1;
            repaint |= item.image != image;
            item.image = image;
        }
        return repaint;
    }

    private static boolean roseChargeVisible(Artifact rose) {
        if (!rose.isIdentified() || rose.cursed || (int) nativeValue(ARTIFACT_COOLDOWN, rose) != 0
                || nativeValue(ROSE_GHOST, rose) != null) return false;
        int ghostId = (int) nativeValue(ROSE_GHOST_ID, rose);
        if (ghostId == 0) return true;
        Actor linked = Actor.findById(ghostId);
        return !(linked instanceof DriedRose.GhostHero)
                && (linked != null || !(Stasis.getStasisAlly() instanceof DriedRose.GhostHero));
    }

    private void rebindBackpack(InventoryData next, Hero hero, MirrorBundles scope) throws IOException, JSONException {
        QuickSlot liveSlots = Dungeon.quickslot;
        Dungeon.quickslot = new QuickSlot();
        Belongings.bundleRestoring = true;
        try {
            int start = 0;
            for (int id : next.equipped) if (id != 0) {
                scope.remember(next.items.get(start++), inventory.get(id).object);
            }
            rebuildBag(hero.belongings.backpack, next.raw.getJSONArray("inventory"), next, start, scope);
        } finally {
            Belongings.bundleRestoring = false;
            Dungeon.quickslot = liveSlots;
        }
    }

    private int rebuildBag(Bag bag, JSONArray records, InventoryData next, int index, MirrorBundles scope)
            throws IOException, JSONException {
        List<Item> items = bag == null ? null : new ArrayList<>(records.length());
        for (int i = 0; i < records.length(); i++) {
            JSONObject record = records.getJSONObject(i);
            int ordinal = index++;
            Saved<Item> saved = inventory.get(next.ids[ordinal]);
            Item item;
            JSONArray children = record.optJSONArray("inventory");
            boolean rebuildChildren = saved != null && saved.object instanceof Bag
                    && jsonEqualsExcept(saved.record, record, BAG_FIELDS);
            if (rebuildChildren) {
                item = saved.object;
                index = rebuildBag((Bag) item, children, next, index, scope);
            } else {
                // Bind surviving children before native restore of a new bag. An item moved
                // into a newly acquired bag still has its original identity and quickslot.
                if (children != null) index = rebuildBag(null, children, next, index, scope);
                if (children == null && saved != null && (chargedItems.get(ordinal)
                        || jsonEqualsExcept(saved.record, record, ITEM_SLOT))) item = saved.object;
                else if (saved != null && saved.object.stackable && !(saved.object instanceof Dewdrop)
                        && jsonEqualsExcept(saved.record, record, STACK_FIELDS)) item = saved.object.quantity(record.getInt("quantity"));
                else item = load(record, Item.class);
            }
            scope.remember(record, item);
            if (items != null) items.add(item);
        }
        if (items != null && !bag.items.equals(items)) replace(bag.items, items);
        return index;
    }

    private boolean restoreHeroInventory(HeroData self, InventoryData bag, Hero hero, Set<Buff> oldBuffs,
                                         MirrorBundles scope, boolean labelsChanged, boolean newPlaceholders,
                                         boolean repaint) throws JSONException, IOException {
        CharSprite sprite = hero.sprite;
        QuickSlot oldSlots = Dungeon.quickslot;
        Dungeon.quickslot = new QuickSlot(); // Isolate vanilla restore's incidental bindings.

        // Reuse exact same server item across hero-only frames without running additive item restores again.
        // A reused bag covers its entire subtree, which is itself checked against the transmitted item IDs.
        // Item constructors cache appearance labels; a remap must reconstruct those items too.
        for (int i = 0; !labelsChanged && i < bag.items.size(); i++) {
            JSONObject record = bag.items.get(i);
            // Vanilla reconstructs a cloak's active buff through item restore. Reusing an
            // attached cloak would leave Hero.restoreFromBundle unable to reattach that buff.
            if (activeCloak(record)) continue;
            Saved<Item> saved = inventory.get(bag.ids[i]);
            if (saved == null || !saved.matches(record)) continue;
            if (saved.object instanceof Bag) {
                List<JSONObject> children = new ArrayList<>();
                inventoryRecords(record.getJSONArray("inventory"), children);
                Iterator<Item> restored = ((Bag) saved.object).iterator();
                boolean identical = i + children.size() < bag.items.size();
                for (int j = 0; identical && j < children.size(); j++) {
                    Saved<Item> child = inventory.get(bag.ids[i + j + 1]);
                    identical = restored.hasNext() && child != null && child.object == restored.next()
                            && child.matches(children.get(j)) && !activeCloak(children.get(j));
                }
                identical &= !restored.hasNext();
                if (!identical) continue;
            }
            scope.remember(record, saved.object);
        }
        hero.sprite = null;
        try {
            for (Buff buff : oldBuffs) hero.remove(buff);
            // Removing buffs without detach leaves derived state behind; rebuild it from this snapshot.
            hero.invisible = 0;
            hero.paralysed = 0;
            hero.rooted = false;
            hero.deathMarked = false;
            ((NativePlay.HeroBuffCache) hero).roomClearBerserk();
            hero.viewDistance = level.viewDistance;
            hero.flying = false;
            hero.needsShieldUpdate = true;
            hero.needsIncomingDOTUpdate = true;
            hero.belongings.lostInventory(false);
            // As in a fresh vanilla load, let serialized buffs attach before restoring the
            // subclass; an earlier Invisibility buff must not create a duplicate Preparation.
            if (hero.subClass == HeroSubClass.ASSASSIN) hero.subClass = HeroSubClass.NONE;
            // Only the full restore needs a combined root. Its children borrow the approved
            // section nodes, so nested restores use their original identity and allowlists.
            JSONObject root = new JSONObject();
            for (Iterator<String> keys = self.record.keys(); keys.hasNext();) {
                String key = keys.next();
                root.put(key, self.record.get(key));
            }
            root.put("quantity", 1);
            root.put("inventory", bag.raw.get("inventory"));
            for (String key : EQUIPMENT) if (bag.raw.has(key)) root.put(key, bag.raw.get(key));
            hero.restoreFromBundle(MirrorBundles.wrap(root));
            for (JSONObject record : bag.items) {
                if (!activeCloak(record)) continue;
                CloakOfShadows cloak = (CloakOfShadows) scope.object(record);
                // The equipped cloak is already activated by Belongings. Bag restore skips
                // pickup effects, so explicitly restore a backpack cloak used via Light Cloak.
                if (!cloak.isEquipped(hero)) cloak.activate(hero);
            }
        } finally {
            Belongings.bundleRestoring = false;
            hero.sprite = sprite;
        }
        // Serialized order excludes equipment-created passives; don't zip hero.buffs() with the wire array.
        JSONArray records = self.record.getJSONArray("buffs");
        savedBuffs = new Buff[records.length()];
        for (int i = 0; i < savedBuffs.length; i++) savedBuffs[i] = (Buff) scope.object(records.getJSONObject(i));
        return bindInventory(bag, hero, scope, newPlaceholders, repaint, oldSlots);
    }

    private boolean bindInventory(InventoryData bag, Hero hero, MirrorBundles scope, boolean newPlaceholders,
                                  boolean repaint, QuickSlot oldSlots) throws IOException, JSONException {
        IdentityHashMap<Item, JSONObject> bound = new IdentityHashMap<>();
        Map<Integer, Saved<Item>> next = new HashMap<>();
        itemIds.clear();
        for (int i = 0; i < bag.items.size(); i++) {
            JSONObject record = bag.items.get(i);
            Item item = Item.class.cast(scope.object(record));
            if (item == null || bound.put(item, record) != null) throw invalid("inventory restore changed item identity");
            Saved<Item> saved = inventory.get(bag.ids[i]);
            if (saved == null || saved.object != item) {
                repaint = true; // Includes forced rebinds such as an active cloak.
                saved = new Saved<>(record, item);
            } else {
                saved.record = record;
            }
            next.put(bag.ids[i], saved);
            itemIds.put(item, bag.ids[i]);
        }
        int restoredCount = 0;
        for (Item item : hero.belongings) {
            if (!bound.containsKey(item)) throw invalid("inventory restore changed membership");
            restoredCount++;
        }
        if (restoredCount != next.size()) throw invalid("inventory restore changed item count");
        inventory = next;
        Dungeon.quickslot = new QuickSlot();
        if (newPlaceholders) {
            Dungeon.quickslot.restorePlaceholders(MirrorBundles.wrap(bag.raw));
            for (int i = 0; i < placeholders.length; i++) placeholders[i] = Dungeon.quickslot.getItem(i);
        } else {
            // Keep displayed placeholder objects bound even when a hero-only restore runs.
            for (int i = 0; i < placeholders.length; i++) {
                if (placeholders[i] != null) Dungeon.quickslot.setSlot(i, placeholders[i]);
            }
        }
        for (Map.Entry<Item, JSONObject> entry : bound.entrySet()) {
            JSONObject record = entry.getValue();
            if (record.has("quickslotpos")) Dungeon.quickslot.setSlot(record.getInt("quickslotpos"), entry.getKey());
        }
        for (int i = 0; !repaint && i < QuickSlot.SIZE; i++) {
            repaint = oldSlots.getItem(i) != Dungeon.quickslot.getItem(i);
        }
        return repaint;
    }

    private void updateHeroBuffFx(CharSprite sprite, int oldBuffStates) {
        int newBuffStates = refreshHeroBuffFx(attachedBuffs, true);
        for (int changed = oldBuffStates ^ newBuffStates; changed != 0; changed &= changed - 1) {
            int bit = Integer.lowestOneBit(changed);
            CharSprite.State state = SPRITE_STATES[Integer.numberOfTrailingZeros(bit)];
            if ((newBuffStates & bit) != 0) sprite.add(state);
            else sprite.remove(state);
        }
    }

    private void applyEntities(EntityData data, NativePlay.SceneAccess scene, NativeEffects effects,
                               boolean blobsStaged) throws JSONException, IOException {
        IntMap<Saved<Mob>> nextMobs = collectMobs(data.mobs);
        boolean changedTargets = changedRecords(lastEntities, data.raw, "targeted_cells");
        boolean changedBlobs = blobsStaged || changedRecords(lastEntities, data.raw, "blobs");

        for (IntMap.Entry<Saved<Mob>> entry : mobs) {
            if (nextMobs.get(entry.key) != entry.value) level.mobs.remove(entry.value.object);
        }
        for (Saved<Mob> saved : nextMobs.values()) level.mobs.add(saved.object);
        if (scene != null) {
            for (IntMap.Entry<Saved<Mob>> entry : mobs) {
                Mob old = entry.value.object;
                Saved<Mob> replacement = nextMobs.get(entry.key);
                if (old.sprite == null) continue;
                Mob incoming = replacement == null ? null : replacement.object;
                if (incoming != null && effects != null && effects.cancelTerminal(old.sprite)) {
                    for (Buff buff : old.buffs()) buff.fx(false);
                    old.sprite = null;
                    if (replacement.object == old) old.HP = replacement.record.getInt("HP");
                    continue;
                }
                if (incoming == old) continue;
                if (incoming != null && incoming.getClass() == old.getClass()
                        && incoming.spriteClass == old.spriteClass
                        && !changedRecords(entry.value.record, replacement.record, ContentBundles.ID)
                        && !changedRecords(entry.value.record, replacement.record, MirrorBundles.ROOM_SPRITE)) {
                    CharSprite sprite = old.sprite;
                    if (!entry.value.sameBuffs(replacement)) for (Buff buff : old.buffs()) buff.fx(false);
                    ((SpritePresentation) sprite).spdBridge$roomRelink(incoming, old.pos == incoming.pos);
                    if (entry.value.spritePhase != replacement.spritePhase) {
                        if (sprite instanceof CrystalSpireSprite) {
                            ((CrystalSpireSprite) sprite).updateIdle();
                        } else if (sprite instanceof CrystalGuardianSprite && incoming instanceof CrystalGuardian) {
                            CrystalGuardianSprite guardian = (CrystalGuardianSprite) sprite;
                            if (((CrystalGuardian) incoming).recovering()) guardian.crumple();
                            else guardian.endCrumple();
                        } else if (incoming instanceof SentryRoom.Sentry && sprite instanceof SentryPresentation) {
                            ((SentryPresentation) sprite).spdBridge$roomCharge(replacement.spritePhase != 0);
                        }
                    }
                } else if (replacement == null && effects != null && effects.retire(old)) {
                    for (Buff buff : old.buffs()) buff.fx(false);
                } else {
                    remove(old.sprite);
                }
            }
            // Preserve wire order when introducing sprites (stable depth-sort ties).
            for (int i = 0; i < data.mobs.length(); i++) {
                Mob mob = nextMobs.get(data.mobs.getJSONObject(i).getInt("id")).object;
                if (mob.sprite == null) scene.addMob(mob);
            }
        }
        spareMobs = mobs;
        spareMobs.clear();
        mobs = nextMobs;
        if (changedBlobs) applyBlobs(data.blobs, scene);

        if (changedTargets) {
            if (scene != null) for (TargetedCell old : TargetedCell.cells.valueList()) remove(old);
            TargetedCell.cells.clear();
            for (TargetedCell target : loadList(data.raw, "targeted_cells", TargetedCell.class)) {
                target.time = Actor.now();
                if (scene != null) scene.addTarget(target);
                TargetedCell.cells.put(target.pos, target);
            }
        }
        lastEntities = data.raw;
        allyData = data.allies;
        bossId = data.bossId;
        bossBleeding = data.bossBleeding;
    }

    private void applyHeaps(HeapData data, NativePlay.SceneAccess scene, BitSet cells) throws IOException {
        spareHeaps.clear();
        if (cells == null) {
            for (IntMap.Entry<JSONObject> entry : data.records) rememberHeap(entry.key, entry.value);
        } else {
            // Keep fog memory untouched outside pre-impact cells, including when the final
            // HEAPS section was retained by MirrorState and only staged cells need restoring.
            for (IntMap.Entry<Saved<Heap>> entry : heaps) {
                if (!cells.get(entry.key)) spareHeaps.put(entry.key, entry.value);
            }
            for (int cell = cells.nextSetBit(0); cell >= 0; cell = cells.nextSetBit(cell + 1)) {
                JSONObject record = data.records.get(cell);
                if (record != null) rememberHeap(cell, record);
            }
        }
        applyHeaps(spareHeaps, scene);
    }

    private void applyHeaps(IntMap<Saved<Heap>> next, NativePlay.SceneAccess scene) {
        level.heaps.clear();
        for (Saved<Heap> saved : next.values()) {
            if (!saved.object.isEmpty()) level.heaps.put(saved.object.pos, saved.object);
        }
        if (scene != null) {
            for (IntMap.Entry<Saved<Heap>> entry : heaps) {
                Heap old = entry.value.object;
                Saved<Heap> replacement = next.get(entry.key);
                if (old.sprite == null || replacement != null && replacement.object == old) continue;
                if (replacement != null && !replacement.object.isEmpty()) {
                    replacement.object.sprite = old.sprite;
                    old.sprite = null;
                    replacement.object.sprite.link(replacement.object);
                } else {
                    remove(old.sprite);
                }
            }
            for (Saved<Heap> saved : next.values()) {
                if (saved.object.sprite == null && !saved.object.isEmpty()) scene.addHeap(saved.object);
            }
        }
        spareHeaps = heaps;
        spareHeaps.clear();
        heaps = next;
    }

    private void applyFeatures(FeatureData data, NativePlay.SceneAccess scene, boolean applyPlants, boolean applyTraps,
                               BitSet cells) throws IOException {
        featureDirty.clear();
        if (applyPlants) updateFeatures(level.plants, plants, data.plants, cells, Plant.class);
        if (applyTraps) updateFeatures(level.traps, traps, data.traps, cells, Trap.class);
        refreshFeatures(scene);
    }

    private void refreshFeatures(NativePlay.SceneAccess scene) {
        if (scene != null && !featureDirty.isEmpty()) scene.updateFeatureCells(featureDirty);
    }

    private <T extends Bundlable> boolean updateFeatures(SparseArray<T> layer, IntMap<Saved<T>> installed,
            IntMap<JSONObject> records, BitSet reveal, Class<T> type) throws IOException {
        boolean changed = false;
        if (reveal != null) {
            for (int cell = reveal.nextSetBit(0); cell >= 0; cell = reveal.nextSetBit(cell + 1)) {
                changed |= updateFeature(layer, installed, records.get(cell), cell, type);
            }
            return changed;
        }
        missingFeatures.clear();
        for (IntMap.Entry<Saved<T>> entry : installed) {
            if (!records.containsKey(entry.key)) missingFeatures.set(entry.key);
        }
        for (int cell = missingFeatures.nextSetBit(0); cell >= 0; cell = missingFeatures.nextSetBit(cell + 1)) {
            changed |= updateFeature(layer, installed, null, cell, type);
        }
        for (IntMap.Entry<JSONObject> entry : records) {
            changed |= updateFeature(layer, installed, entry.value, entry.key, type);
        }
        return changed;
    }

    private <T extends Bundlable> boolean updateFeature(SparseArray<T> layer, IntMap<Saved<T>> installed,
            JSONObject record, int cell, Class<T> type) throws IOException {
        Saved<T> saved = installed.get(cell);
        if (record == null) {
            if (saved == null) return false;
            installed.remove(cell);
            layer.remove(cell);
        } else {
            if (saved != null && saved.matches(record)) return false;
            T object = load(record, type);
            installed.put(cell, new Saved<>(record, object));
            layer.put(cell, object);
        }
        featureDirty.set(cell);
        return true;
    }

    private boolean stageBlobs(List<BlobData> reveal, BitSet cells, boolean[] fov, NativePlay.SceneAccess scene)
            throws IOException {
        if (reveal.isEmpty() && level.blobs.values().isEmpty()) return false;
        Map<Object, BlobData> next = new LinkedHashMap<>();
        boolean changed = false;
        for (Blob blob : level.blobs.values()) {
            RegisteredBlob.RoomArt art = blob instanceof RegisteredBlob ? ((RegisteredBlob) blob).roomArt() : null;
            BlobData data = new BlobData(blob.getClass(), art, null, fov.length);
            for (int i = 0; i < fov.length; i++) {
                int density = blob.cur[i];
                if (fov[i] && (cells == null || !cells.get(i))) {
                    data.density[i] = density;
                    data.volume += density;
                } else if (density != 0) changed = true;
            }
            next.put(data.key(), data);
        }
        for (BlobData blob : reveal) {
            for (int cell = cells.nextSetBit(0); cell >= 0; cell = cells.nextSetBit(cell + 1)) {
                if (blob.density[cell] == 0) continue;
                BlobData data = next.computeIfAbsent(blob.key(), key -> new BlobData(blob.type, blob.art, blob.lua, fov.length));
                if (blob.lua != null) data.lua = blob.lua;
                data.density[cell] = blob.density[cell];
                data.volume += blob.density[cell];
                changed = true;
            }
        }
        if (changed) {
            List<BlobData> retained = new ArrayList<>(next.values());
            retained.removeIf(blob -> blob.volume == 0);
            applyBlobs(retained, scene);
        }
        return changed;
    }

    private void applyBlobs(List<BlobData> records, NativePlay.SceneAccess scene) throws IOException {
        Map<Object, Blob> oldBlobs = new HashMap<>();
        for (Blob old : level.blobs.values()) {
            oldBlobs.put(old instanceof RegisteredBlob ? ((RegisteredBlob) old).contentId() : old.getClass(), old);
        }
        level.blobs.clear();
        for (BlobData record : records) {
            Blob blob = oldBlobs.remove(record.key());
            if (record.art != null) {
                if (blob == null || !((RegisteredBlob) blob).matchesRoomArt(record.art)) {
                    if (blob != null) remove(blob.emitter);
                    blob = RegisteredBlob.mirror(record.art);
                }
            } else if (blob == null || record.lua != null && !Objects.equals(LuaProxyRuntime.classId(blob),
                    record.lua.optString(LuaProxyRuntime.CLASS_KEY))) {
                if (blob != null) remove(blob.emitter);
                blob = Reflection.newInstance(record.type);
            }
            if (blob == null) throw invalid("could not create native blob");
            if (record.lua != null) {
                LuaProxyRuntime.restoreMirrorState((LuaProxyRuntime.Instance) blob,
                        record.lua.optString(LuaProxyRuntime.CLASS_KEY), record.lua.optString(LuaProxyRuntime.STATE_KEY));
            }
            blob.cur = record.density.clone(); // The validated record can also be read by the receive lane.
            blob.volume = record.volume;
            blob.area.setEmpty();
            LevelFeatures.restoreBlob(level, blob);
            if (scene != null && blob.emitter == null) scene.addBlob(blob);
        }
        for (Blob old : oldBlobs.values()) remove(old.emitter);
        // Certain blobs override LOS and solidity. Only rebuild flags when density changes.
        if (scene != null) level.buildFlagMaps();
    }

    private void syncAllies(NativePlay.SceneAccess scene) {
        if (allyData.isEmpty() && allies.isEmpty()) return;
        for (AllyData data : allyData) {
            Ally ally = allies.get(data.id);
            // Keep the same sprite if this ally was introduced during motion playback.
            if (ally == null || ally.seat != data.seat || ally.hero.heroClass != data.heroClass || ally.tier != data.tier
                    || ally.sprite.parent == null || !ally.sprite.alive || ally.hero.sprite != ally.sprite
                    || !Objects.equals(ally.sheet, data.sheet)) {
                if (ally != null && ally.hero.sprite == ally.sprite) remove(ally.sprite);
                ally = addAlly(data, data.pos, data.hp, scene);
            }
            if (ally.hero.pos != data.pos) {
                ally.sprite.turnTo(ally.hero.pos, data.pos);
                ally.hero.pos = data.pos;
                ally.sprite.place(data.pos);
            }
            if (ally.hero.HP > 0 && data.hp <= 0) {
                ally.sprite.die();
            } else if (data.hp > 0 && (ally.hero.HP <= 0 || isDeadAnim(ally.sprite))) {
                reviveSprite(ally.sprite, data.pos, false);
            }
            RoomVisuals.applyBuffStates(ally.sprite, ally.spriteStates, data.spriteStates);
            ally.spriteStates = data.spriteStates;
            ally.hero.HP = data.hp;
            ally.hero.HT = data.ht;
        }
        for (Iterator<Map.Entry<Integer, Ally>> it = allies.entrySet().iterator(); it.hasNext();) {
            Map.Entry<Integer, Ally> entry = it.next();
            boolean retained = false;
            for (AllyData data : allyData) if (data.id == entry.getKey()) { retained = true; break; }
            if (!retained) {
                Ally ally = entry.getValue();
                if (ally.hero.sprite == ally.sprite) remove(ally.sprite);
                it.remove();
            }
        }
    }

    private static boolean changedRecords(JSONObject old, JSONObject next, String key) {
        return old == null || !jsonEquals(old.opt(key), next.opt(key));
    }

    private static boolean jsonEqualsExcept(JSONObject left, JSONObject right, Set<String> ignored) {
        if (left == right) return true;
        if (left == null || right == null) return false;
        int matched = 0;
        for (Iterator<String> it = left.keys(); it.hasNext();) {
            String key = it.next();
            if (ignored.contains(key)) continue;
            if (!jsonEquals(left.opt(key), right.opt(key))) return false;
            matched++;
        }
        for (String key : ignored) if (right.has(key)) matched++;
        return matched == right.length();
    }

    // Parsed, depth-bounded JSON. Objects are unordered, arrays ordered. Don't coerce
    // scalars (in particular, JSONObject.NULL.equals(null) on some platforms).
    private static boolean jsonEquals(Object a, Object b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a instanceof JSONObject && b instanceof JSONObject) {
            JSONObject left = (JSONObject) a, right = (JSONObject) b;
            if (left.length() != right.length()) return false;
            for (Iterator<String> it = left.keys(); it.hasNext();) {
                String key = it.next();
                if (!jsonEquals(left.opt(key), right.opt(key))) return false;
            }
            return true;
        }
        if (a instanceof JSONArray && b instanceof JSONArray) {
            JSONArray left = (JSONArray) a, right = (JSONArray) b;
            if (left.length() != right.length()) return false;
            for (int i = 0; i < left.length(); i++) {
                if (!jsonEquals(left.opt(i), right.opt(i))) return false;
            }
            return true;
        }
        return a.equals(b);
    }

    private static void remove(Gizmo gizmo) {
        if (gizmo != null) {
            gizmo.killAndErase();
            gizmo.destroy();
        }
    }

    private static <T> void replace(List<T> list, List<T> replacement) {
        list.clear();
        list.addAll(replacement);
    }

    private static <T extends Bundlable> List<T> loadList(JSONObject root, String key, Class<T> type)
            throws JSONException, IOException {
        JSONArray records = root.getJSONArray(key);
        List<T> result = new ArrayList<>(records.length());
        for (int i = 0; i < records.length(); i++) result.add(load(records.getJSONObject(i), type));
        return result;
    }

    private static <T extends Bundlable> T load(JSONObject record, Class<T> type) throws IOException {
        Bundlable restored = MirrorBundles.restore(record);
        if (!type.isInstance(restored)) throw invalid("missing restored " + type.getSimpleName());
        return type.cast(restored);
    }

    private static final Set<String> MOTION_FIELDS = Set.of("pos", "prev_pos", "time");

    private IntMap<Saved<Mob>> collectMobs(JSONArray records) throws JSONException, IOException {
        spareMobs.clear();
        for (int i = 0; i < records.length(); i++) {
            JSONObject record = records.getJSONObject(i);
            int id = record.getInt("id");
            Saved<Mob> saved = mobs.get(id);
            // In particular do not ignore HP, buffs, class, content ID, or subclass fields.
            // They can change derived state, health-dependent sprites or the native actor's type.
            // Playback may have applied a health cue even if both snapshots have the same HP.
            if (saved != null && saved.object.HP == record.getInt("HP")
                    && jsonEqualsExcept(saved.record, record, MOTION_FIELDS)) {
                Mob mob = saved.object;
                int pos = record.getInt("pos");
                if (mob.pos != pos && mob.sprite != null) {
                    mob.sprite.turnTo(mob.pos, pos);
                    mob.sprite.place(pos);
                }
                mob.pos = pos;
                NativePlay.motionFields(mob, record.optInt("prev_pos"), (float) record.optDouble("time", 0));
                saved.record = record;
            } else {
                saved = new Saved<>(record, load(record, Mob.class));
            }
            spareMobs.put(id, saved);
        }
        return spareMobs;
    }

    private void rememberHeap(int cell, JSONObject record) throws IOException {
        Saved<Heap> saved = heaps.get(cell);
        spareHeaps.put(cell, saved != null && saved.matches(record) ? saved : new Saved<>(record, load(record, Heap.class)));
    }

    private static int changedLayers(JSONObject old, JSONObject next) {
        int mask = 0;
        for (int i = 0; i < TILE_LAYERS.length; i++) {
            if (changedRecords(old, next, TILE_LAYERS[i])) mask |= 1 << i;
        }
        return mask;
    }

    private static <T extends Level> void level(Map<String, Supplier<? extends Level>> types,
            Class<T> type, Supplier<T> constructor) {
        types.put(type.getName(), constructor);
    }

    private static Map<String, Supplier<? extends Level>> levels() {
        Map<String, Supplier<? extends Level>> types = new HashMap<>();
        level(types, SewerLevel.class, SewerLevel::new);
        level(types, SewerBossLevel.class, SewerBossLevel::new);
        level(types, PrisonLevel.class, PrisonLevel::new);
        level(types, PrisonBossLevel.class, PrisonBossLevel::new);
        level(types, CavesLevel.class, CavesLevel::new);
        level(types, CavesBossLevel.class, CavesBossLevel::new);
        level(types, CityLevel.class, CityLevel::new);
        level(types, CityBossLevel.class, CityBossLevel::new);
        level(types, HallsLevel.class, HallsLevel::new);
        level(types, HallsBossLevel.class, HallsBossLevel::new);
        level(types, LastShopLevel.class, LastShopLevel::new);
        level(types, LastLevel.class, LastLevel::new);
        level(types, DeadEndLevel.class, DeadEndLevel::new);
        level(types, MiningLevel.class, MiningLevel::new);
        level(types, VaultLevel.class, VaultLevel::new);
        return types;
    }

    private static final class Saved<T> {
        JSONObject record;
        final float spritePhase;
        final T object;
        Saved(JSONObject data, T object) {
            record = data;
            // Keep the snapshot value; playback may already have applied impact HP to the old mob.
            if (object instanceof CrystalSpire) {
                CrystalSpire spire = (CrystalSpire) object;
                spritePhase = spire.HP / (float) spire.HT;
            } else if (object instanceof SentryRoom.Sentry) {
                spritePhase = (float) data.optDouble("cur_delay") != (float) data.optDouble("initial_delay") ? 1f : 0f;
            } else {
                spritePhase = object instanceof CrystalGuardian && ((CrystalGuardian) object).recovering() ? 1f : 0f;
            }
            this.object = object;
        }
        boolean sameBuffs(Saved<T> next) { return !changedRecords(record, next.record, "buffs"); }
        boolean matches(JSONObject data) { return jsonEquals(record, data); }
    }

    private static final class Ally {
        final Hero hero;
        final HeroSprite sprite;
        final int tier, seat;
        final String sheet;
        int spriteStates;
        Ally(Hero hero, HeroSprite sprite, int tier, int seat, String sheet) {
            this.hero = hero;
            this.sprite = sprite;
            this.tier = tier;
            this.seat = seat;
            this.sheet = sheet;
        }
    }
    private static String archetype(JSONObject hero) throws IOException {
        String key = HeroArchetypes.SAVE_ID;
        if (!hero.has(key)) return null;
        String id = string(hero, key, 128);
        if (!Names.isQualifiedId(id)) throw invalid("archetype ID");
        return id;
    }

    private static String heroArt(JSONObject data, String key, String owner) throws IOException {
        if (owner == null && data.has(key)) throw invalid("room hero art without an archetype");
        return textureReference(data, key, owner);
    }

    static final class AllyData {
        final int seat, id, pos, tier, hp, ht, spriteStates;
        final HeroClass heroClass;
        final String name, sheet, portrait;
        AllyData(int seat, JSONObject data, int cells) throws IOException {
            this.seat = seat;
            id = integer(data, "actorId", 1, Integer.MAX_VALUE);
            pos = integer(data, "pos", 0, cells - 1);
            tier = integer(data, "armorTier", 0, 6);
            hp = integer(data, "hp", 0, MAX_COUNTER);
            ht = integer(data, "ht", 1, MAX_COUNTER);
            spriteStates = integer(data, "spriteStates", 0, RoomVisuals.BUFF_STATE_MASK);
            String owner = archetype(data);
            heroClass = HeroArchetypes.restoreClass(enumValue(data, "class", HeroClass.class), null);
            sheet = heroArt(data, HeroArchetypes.ROOM_SHEET, owner);
            portrait = heroArt(data, HeroArchetypes.ROOM_AVATAR, owner);
            name = string(data, "name", 128);
        }
    }

    private static final class MapMetadata {
        private static final int[] NO_VAULT_LOCKS = new int[0];
        final JSONObject raw;
        final String type;
        final FloorSpec.Theme theme;
        final String tiles, water;
        final int width, height, cells, version, distance;
        final long variance;
        final boolean locked;
        final Level.Feeling feeling;
        final RoomMusic music;
        final int[] vaultLocks;
        // Compiled once at metadata validation: grid-only changes must still cover every tile/stair.
        final BitSet known = new BitSet(), centers = new BitSet();

        MapMetadata(JSONObject raw) throws IOException {
            if (raw.has("map") || raw.has("visited") || raw.has("mapped") || raw.has("fov")) {
                throw invalid("grid fields in map metadata");
            }
            this.raw = raw;
            type = string(raw, "levelClass", 160);
            if (type.equals(RegisteredLevel.class.getName())) {
                theme = enumValue(raw, MirrorMapArt.THEME, FloorSpec.Theme.class);
                tiles = textureReference(raw, MirrorMapArt.TILES, null);
                water = textureReference(raw, MirrorMapArt.WATER, null);
            } else {
                if (!LEVELS.containsKey(type)) throw invalid("unsupported level type");
                theme = null;
                tiles = water = null;
            }
            version = integer(raw, "version", Game.versionCode, Game.versionCode);
            width = integer(raw, "width", 3, MAX_SIDE);
            height = integer(raw, "height", 3, MAX_SIDE);
            cells = width * height;
            if (cells > MAX_CELLS) throw invalid("level area too large");
            distance = integer(raw, "viewDistance", 0, MAX_SIDE);
            variance = whole(raw.opt("varianceSeed"), "varianceSeed");
            locked = bool(raw.opt("locked"), "locked");
            feeling = enumValue(raw, "feeling", Level.Feeling.class);
            music = enumValue(raw, "music", RoomMusic.class);
            if (!raw.has("vaultLocks")) {
                vaultLocks = NO_VAULT_LOCKS;
            } else {
                if (!locked || !type.equals(VaultLevel.class.getName())) throw invalid("vault locks outside a sealed vault");
                JSONArray locks = array(raw, "vaultLocks", 2, 3);
                vaultLocks = new int[locks.length()];
                vaultLocks[0] = integer(locks.opt(0), 0, 2, "vault lock style");
                for (int i = 1; i < vaultLocks.length; i++) {
                    int cell = integer(locks.opt(i), 0, cells - 1, "vault lock cell");
                    if (i > 1 && cell == vaultLocks[1]) {
                        throw invalid("duplicate vault lock");
                    }
                    vaultLocks[i] = cell;
                }
            }
        }
    }

    private static final class MapData {
        final MapMetadata meta;
        final byte[] grid;
        final int width, height, cells;
        final int[] terrain;
        final boolean[] fov, visited, mapped;

        MapData(MapMetadata meta, byte[] grid, MapData previous) throws IOException {
            this.meta = meta;
            this.grid = grid; // MirrorState has already checked flags, extent and exact length.
            width = meta.width;
            height = meta.height;
            cells = meta.cells;
            if (MirrorGrid.width(grid) != width || MirrorGrid.height(grid) != height) throw invalid("grid dimensions differ from metadata");
            if (previous != null && previous.grid == grid) {
                terrain = previous.terrain;
                fov = previous.fov;
                visited = previous.visited;
                mapped = previous.mapped;
            } else {
                terrain = new int[cells];
                fov = new boolean[cells];
                mapped = new boolean[cells];
                visited = new boolean[cells];
                MirrorGrid.unpack(grid, width, height, Terrain.CUSTOM_DECO_WTR, terrain, visited, mapped, fov);
            }
            for (int i = 1; i < meta.vaultLocks.length; i++) {
                int cell = meta.vaultLocks[i];
                if (!fov[cell] || terrain[cell] != Terrain.LOCKED_DOOR) throw invalid("hidden or unsealed vault lock");
            }
        }

        void checkFootprints() throws IOException {
            for (int i = meta.known.nextSetBit(0); i >= 0; i = meta.known.nextSetBit(i + 1)) {
                if (terrain[i] == MirrorTerrain.UNKNOWN) throw invalid("hidden transition or custom tile bounds");
            }
            for (int i = meta.centers.nextSetBit(0); i >= 0; i = meta.centers.nextSetBit(i + 1)) {
                if (terrain[i] == Terrain.WALL || terrain[i] == Terrain.WALL_DECO) throw invalid("hidden stair center");
            }
        }
    }

    private static String textureReference(JSONObject data, String key, String owner) throws IOException {
        if (!data.has(key)) return null;
        String value = string(data, key, 384);
        if (!MirrorMapArt.validReference(value, owner)) throw invalid("room texture reference");
        return value;
    }

    private static final class HeroData {
        final JSONObject record;
        final int gold, energy, actor, actionBuff;
        final boolean resting;
        final String sheet, portrait;
        final InterlevelScene.Mode arrival;
        HeroData(JSONObject raw, JSONObject hero) throws IOException {
            record = hero;
            gold = integer(raw, "gold", 0, Integer.MAX_VALUE);
            energy = integer(raw, "energy", 0, Integer.MAX_VALUE);
            actor = integer(hero, "id", 1, Integer.MAX_VALUE);
            actionBuff = integer(raw, "actionBuff", 0, Integer.MAX_VALUE);
            resting = bool(raw.opt("resting"), "hero resting");
            String owner = archetype(hero);
            sheet = heroArt(raw, HeroArchetypes.ROOM_SHEET, owner);
            portrait = heroArt(raw, HeroArchetypes.ROOM_AVATAR, owner);
            switch (string(raw, "arrival", 8)) {
                case "NONE": case "ASCEND": case "DESCEND": case "FALL": case "RETURN":
                    arrival = InterlevelScene.Mode.valueOf(raw.optString("arrival"));
                    break;
                default: throw invalid("unknown floor arrival kind");
            }
        }
    }

    private static final class InventoryData {
        final JSONObject raw;
        final List<JSONObject> items = new ArrayList<>(); // Vanilla Belongings iteration order.
        final int[] equipped = new int[EQUIPMENT.length]; // Item IDs, 0 for an empty slot.
        final Set<Integer> idSet = new HashSet<>();
        int[] ids;

        InventoryData(JSONObject raw) { this.raw = raw; }
    }

    private static final class HeapData {
        final IntMap<JSONObject> records = new IntMap<>();
        final BitSet seen = new BitSet();
    }

    private static final class FeatureData {
        final IntMap<JSONObject> plants = new IntMap<>(), traps = new IntMap<>();
        final BitSet seen = new BitSet();
    }

    private static final class BlobData {
        final Class<? extends Blob> type;
        final RegisteredBlob.RoomArt art;
        JSONObject lua;
        final int[] density;
        int volume;

        BlobData(Class<? extends Blob> type, RegisteredBlob.RoomArt art, JSONObject lua, int cells) {
            this.type = type;
            this.art = art;
            this.lua = lua;
            density = new int[cells];
        }

        Object key() { return art == null ? type : art.id; }
    }

    private static final class RevealData {
        final BitSet cells = new BitSet();
        final Set<Integer> actorIds = new HashSet<>();
        final List<BlobData> blobs = new ArrayList<>();
        JSONArray mobs;
        HeapData heaps;
        FeatureData features;
        int actor, from, to;

        boolean matches(RoomEffects.Event cue) { return actor == cue.actor && from == cue.from && to == cue.to; }
    }

    // Sparse summary for checking a retained section against a new GRID without reading JSON.
    private static void checkVisible(BitSet visible, MapData map) throws IOException {
        for (int i = visible.nextSetBit(0); i >= 0; i = visible.nextSetBit(i + 1)) {
            if (!map.fov[i]) throw invalid("retained entity outside visibility");
        }
    }

    private static final class EntityData {
        final JSONObject raw;
        final JSONArray mobs;
        final Set<Integer> actorIds = new HashSet<>();
        final List<AllyData> allies = new ArrayList<>();
        final List<BlobData> blobs = new ArrayList<>();
        final int bossId;
        final boolean bossBleeding;
        final BitSet visible = new BitSet();
        RevealData reveal;
        EntityData(JSONObject raw, int cells) throws IOException {
            this.raw = raw;
            mobs = array(raw, "mobs", 0, Math.min(MAX_MOBS, cells));
            bossId = integer(raw, "bossId", 0, Integer.MAX_VALUE);
            bossBleeding = bool(raw.opt("bossBleeding"), "bossBleeding");
            if (bossId == 0 && bossBleeding) throw invalid("missing bleeding boss");
        }

        boolean hasAlly(int id) {
            for (AllyData ally : allies) if (ally.id == id) return true;
            return false;
        }
    }

    private static final class Check {
        private final MapData map;
        private final Set<String> matchedMods;
        private final IdentityHashMap<JSONObject, Class<?>> types = new IdentityHashMap<>();
        private final IdentityHashMap<JSONObject, Map<String, Class<?>>> references = new IdentityHashMap<>();
        private int nodes;
        private final int budget;
        Check(MapData map, int budget, Set<String> matchedMods) {
            this.map = map;
            this.budget = budget;
            this.matchedMods = matchedMods;
        }

        MapMetadata map() throws IOException {
            JSONArray transitions = array(map.meta.raw, "transitions", 0, 32);
            for (int i = 0; i < transitions.length(); i++) {
                JSONObject data = object(transitions.opt(i), "transition");
                exact(data, LevelTransition.class);
                int left = integer(data, "left", 0, map.width - 1);
                int right = integer(data, "right", left, map.width - 1);
                int top = integer(data, "top", 0, map.height - 1);
                int bottom = integer(data, "bottom", top, map.height - 1);
                int center = integer(data, "center", 0, map.cells - 1);
                int x = center % map.width, y = center / map.width;
                if (x < left || x > right || y < top || y > bottom) throw invalid("transition bounds");
                footprint(left, top, right + 1, bottom + 1);
                map.meta.centers.set(center);
                integer(data, "dest_depth", 0, FloorSpec.MAX_DEPTH);
                integer(data, "dest_branch", 0, FloorSpec.MAX_BRANCH);
                enumValue(data, "type", LevelTransition.Type.class);
                if (data.has("dest_type")) enumValue(data, "dest_type", LevelTransition.Type.class);
            }
            for (String key : TILE_LAYERS) each(array(map.meta.raw, key, 0, 128), CustomTilemap.class, data -> {
                int x = integer(data, "tileX", -map.width, map.width - 1);
                int y = integer(data, "tileY", -map.height, map.height - 1);
                int w = integer(data, "tileW", 1, map.width + 4);
                int h = integer(data, "tileH", 1, map.height + 4);
                if (w * h > MAX_CELLS || x + w <= 0 || y + h <= 0) throw invalid("custom tile bounds");
                footprint(x, y, x + w, y + h);
                if (types.get(data).getEnclosingClass() == CityBossLevel.class
                        && (x != 0 || y != 0 || w != map.width || h != map.height || h < 22)) {
                    throw invalid("city boss tile bounds");
                }
                if (data.has(Carpet.OVERRIDES_KEYS) || data.has(Carpet.OVERRIDES_VALUES)) {
                    if (types.get(data) != Carpet.class) throw invalid("custom overrides on non-carpet tilemap");
                    JSONArray keys = array(data, Carpet.OVERRIDES_KEYS, 0, w * h);
                    JSONArray values = array(data, Carpet.OVERRIDES_VALUES, keys.length(), keys.length());
                    for (int i = 0; i < keys.length(); i++) {
                        integer(keys.opt(i), 0, w * h - 1, "custom override cell");
                        integer(values.opt(i), Carpet.SKIP, Carpet.CITY_PEDESTAL_TL, "custom override tile");
                    }
                }
            });
            map.checkFootprints();
            return map.meta;
        }

        private void footprint(int left, int top, int right, int bottom) {
            for (int y = Math.max(0, top); y < Math.min(map.height, bottom); y++) {
                int row = y * map.width;
                map.meta.known.set(row + Math.max(0, left), row + Math.min(map.width, right));
            }
        }

        HeroData hero(JSONObject raw) throws IOException {
            JSONObject data = object(raw.opt("hero"), "hero");
            exact(data, Hero.class);
            charData(data, false);
            HeroData result = new HeroData(raw, data);
            enumValue(data, "class", HeroClass.class);
            archetype(data);
            enumValue(data, "subClass", HeroSubClass.class);
            integer(data, "lvl", 1, 30);
            integer(data, "exp", 0, MAX_COUNTER);
            integer(data, "STR", 1, MAX_COUNTER);
            if (data.has("armorAbility")) type(object(data.opt("armorAbility"), "armor ability"), ArmorAbility.class);
            if (data.has("inventory")) throw invalid("inventory in hero section");
            if (data.has("spd_bridge.mod_data") || data.has("spd_bridge.active_skills") || data.has("spd_bridge.identified")
                    || data.has("spd_bridge.generated_artifacts") || data.has("spd_bridge.generated_rooms")
                    || data.has("spd_bridge.challenges")) throw invalid("private hero data");
            for (String key : EQUIPMENT) if (data.has(key)) throw invalid("equipment in hero section");
            return result;
        }

        InventoryData inventory(JSONObject raw) throws IOException {
            InventoryData result = new InventoryData(raw);
            for (int i = 0; i < EQUIPMENT.length; i++) {
                String key = EQUIPMENT[i];
                if (raw.has(key)) {
                    JSONObject equipped = object(raw.opt(key), key);
                    type(equipped, EQUIPMENT_TYPES[i]);
                    result.equipped[i] = result.items.size() + 1; // Resolve ordinals after validating IDs.
                    result.items.add(equipped);
                }
            }
            inventoryRecords(array(raw, "inventory", 0, MAX_ITEMS), result.items);
            JSONArray ids = array(raw, "itemIds", result.items.size(), result.items.size());
            result.ids = new int[ids.length()];
            boolean[] usedSlots = booleans(raw, "placements", QuickSlot.SIZE);
            int placeholders = 0;
            for (boolean used : usedSlots) if (used) placeholders++;
            JSONArray entries = array(raw, "placeholders", placeholders, placeholders);
            for (int slot = 0, i = 0; slot < usedSlots.length; slot++) {
                if (!usedSlots[slot]) continue;
                JSONObject entry = object(entries.opt(i++), "quickslot placeholder");
                type(entry, Item.class);
                integer(entry, "quantity", 0, 0);
                if (entry.has("quickslotpos")) integer(entry, "quickslotpos", slot, slot);
            }
            for (int i = 0; i < ids.length(); i++) {
                result.ids[i] = integer(ids.opt(i), 1, Integer.MAX_VALUE, "item ID");
                if (!result.idSet.add(result.ids[i])) throw invalid("duplicate item ID");
                JSONObject record = result.items.get(i);
                type(record, Item.class);
                integer(record, "quantity", 1, MAX_COUNTER);
                if (record.has("quickslotpos")) {
                    int slot = integer(record, "quickslotpos", 0, QuickSlot.SIZE - 1);
                    if (usedSlots[slot]) throw invalid("duplicate quickslot binding");
                    usedSlots[slot] = true;
                }
            }
            for (int i = 0; i < result.equipped.length; i++) {
                if (result.equipped[i] != 0) result.equipped[i] = result.ids[result.equipped[i] - 1];
            }
            return result;
        }

        private void inventoryRecords(JSONArray records, List<JSONObject> ordered) throws IOException {
            each(records, Item.class, record -> {
                if (ordered.size() == MAX_ITEMS) throw invalid("inventory too large");
                ordered.add(record);
                if (Bag.class.isAssignableFrom(types.get(record))) {
                    inventoryRecords(array(record, "inventory", 0, MAX_ITEMS), ordered);
                } else if (record.has("inventory")) throw invalid("inventory on non-bag item");
            });
        }

        JSONObject journal(JSONObject raw) throws IOException {
            each(array(raw, "records", 0, 1024), Notes.Record.class, ignored -> {});
            integer(raw, "next_custom_id", 0, Integer.MAX_VALUE);
            bool(raw.opt("ghostQuestCompleted"), "ghost quest completion");
            for (Iterator<String> keys = raw.keys(); keys.hasNext();) {
                String key = keys.next();
                if (key.endsWith("_label")) {
                    String label = string(raw, key, 32);
                    Set<String> labels = key.startsWith("Potion") ? COLORS : key.startsWith("Ring") ? GEMS : RUNES;
                    if (!labels.contains(label)) throw invalid("unknown appearance label");
                } else if (key.endsWith("_known")) {
                    bool(raw.opt(key), key);
                }
            }
            return raw;
        }

        EntityData entities(JSONObject raw) throws IOException {
            EntityData result = new EntityData(raw, map.cells);
            if (raw.has("heaps") || raw.has("plants") || raw.has("traps")) throw invalid("static records in entities section");
            java.util.function.IntPredicate visible = cell -> { result.visible.set(cell); return map.fov[cell]; };
            mobs(result.mobs, result.actorIds, visible);
            if (result.bossId != 0 && !result.actorIds.contains(result.bossId)) throw invalid("boss outside visibility");
            positions(array(raw, "targeted_cells", 0, Math.min(1024, map.cells)), TargetedCell.class,
                    visible, data -> finite(data.opt("time"), "time"));
            blobs(raw, result.blobs, result.actorIds, visible);
            if (raw.has("reveal")) {
                result.reveal = reveal(object(raw.opt("reveal"), "motion reveal"));
                result.visible.or(result.reveal.cells);
            }
            Set<Integer> seats = new HashSet<>();
            for (Iterator<String> keys = raw.keys(); keys.hasNext();) {
                String key = keys.next();
                if (!key.startsWith("ally")) continue;
                int seat;
                try {
                    seat = Integer.parseInt(key.substring(4));
                    if (seat < 0 || !key.equals("ally" + seat)) throw invalid("seat ID");
                    addUnique(seats, seat, "seat ID");
                } catch (NumberFormatException error) {
                    throw invalid("seat ID");
                }
                if (seats.size() >= Wire.MAX_PLAYERS) throw invalid("too many allies");
                AllyData ally = new AllyData(seat, object(raw.opt(key), key), map.cells);
                if (!visible.test(ally.pos)) throw invalid("ally outside visibility");
                addUnique(result.actorIds, ally.id, "actor ID");
                result.allies.add(ally);
            }
            return result;
        }

        private RevealData reveal(JSONObject raw) throws IOException {
            RevealData result = new RevealData();
            result.actor = integer(raw, "actor", 1, Integer.MAX_VALUE);
            result.from = integer(raw, "from", 0, map.cells - 1);
            result.to = integer(raw, "to", 0, map.cells - 1);
            if (result.from == result.to) throw invalid("invalid reveal movement");
            JSONArray cells = array(raw, "cells", 1, map.cells);
            for (int i = 0; i < cells.length(); i++) {
                int cell = integer(cells.opt(i), 0, map.cells - 1, "reveal cell");
                if (!map.fov[cell] || result.cells.get(cell)) throw invalid("hidden or duplicate motion reveal cell");
                result.cells.set(cell);
            }
            result.mobs = array(raw, "mobs", 0, Math.min(MAX_MOBS, map.cells));
            mobs(result.mobs, result.actorIds, result.cells::get);
            result.heaps = heaps(raw, result.cells::get);
            result.features = features(raw, result.cells::get);
            blobs(raw, result.blobs, result.actorIds, result.cells::get);
            return result;
        }

        private void mobs(JSONArray records, Set<Integer> ids, java.util.function.IntPredicate allowed) throws IOException {
            each(records, Mob.class, data -> {
                charData(data, true);
                int cell = integer(data, "pos", 0, map.cells - 1);
                if (!allowed.test(cell)) throw invalid("mob outside reveal");
                addUnique(ids, integer(data, "id", 1, Integer.MAX_VALUE), "actor ID");
                if (types.get(data).getSimpleName().equals("CrystalSpire") && cell < 2 * map.width) {
                    throw invalid("crystal spire position");
                }
            });
        }

        HeapData heaps(JSONObject raw) throws IOException { return heaps(raw, this::seen); }

        private HeapData heaps(JSONObject raw, java.util.function.IntPredicate allowed) throws IOException {
            HeapData result = new HeapData();
            JSONArray heaps = array(raw, "heaps", 0, map.cells);
            positions(heaps, Heap.class, allowed, data -> {
                enumValue(data, "type", Heap.Type.class);
                if (!bool(data.opt("seen"), "heap visibility")) throw invalid("unseen heap");
                each(array(data, "items", 1, MAX_ITEMS), Item.class, ignored -> {});
                int cell = data.optInt("pos");
                result.records.put(cell, data);
                result.seen.set(cell);
            });
            return result;
        }

        FeatureData features(JSONObject raw) throws IOException { return features(raw, this::seen); }

        private FeatureData features(JSONObject raw, java.util.function.IntPredicate allowed) throws IOException {
            FeatureData result = new FeatureData();
            positions(array(raw, "plants", 0, Math.min(1024, map.cells)), Plant.class, allowed, data -> {
                if (types.get(data) == RegisteredPlant.class) featureArt(data, 15);
                int cell = data.optInt("pos");
                result.plants.put(cell, data);
                result.seen.set(cell);
            });
            positions(array(raw, "traps", 0, Math.min(1024, map.cells)), Trap.class, allowed, data -> {
                if (!bool(data.opt("visible"), "trap visibility")) throw invalid("hidden trap");
                bool(data.opt("active"), "trap state");
                if (types.get(data) == RegisteredTrap.class) {
                    featureArt(data, 8);
                    integer(data, MirrorMapArt.SHAPE, 0, 6);
                }
                int cell = data.optInt("pos");
                result.traps.put(cell, data);
                result.seen.set(cell);
            });
            return result;
        }

        private void featureArt(JSONObject data, int maxFrame) throws IOException {
            integer(data, MirrorMapArt.FRAME, 0, maxFrame);
            textureReference(data, MirrorMapArt.FEATURE, string(data, ContentBundles.ID, Wire.MAX_CONTENT_ID));
        }

        private void blobs(JSONObject raw, List<BlobData> blobs, Set<Integer> ids,
                           java.util.function.IntPredicate allowed) throws IOException {
            Set<Object> blobTypes = new HashSet<>();
            each(array(raw, "blobs", 0, MAX_BLOBS), Blob.class, data -> {
                addUnique(ids, integer(data, "id", 1, Integer.MAX_VALUE), "actor ID");
                integer(data, "length", map.cells, map.cells);
                int start = integer(data, "start", 0, map.cells - 1);
                JSONArray cur = array(data, "cur", 1, map.cells - start);
                Class<? extends Blob> type = types.get(data).asSubclass(Blob.class);
                RegisteredBlob.RoomArt art = null;
                if (type == RegisteredBlob.class) {
                    String style = string(data, RegisteredBlob.ROOM_STYLE, 5);
                    if (!style.equals("mist") && !style.equals("smoke") && !style.equals("spark")) throw invalid("blob style");
                    art = new RegisteredBlob.RoomArt(string(data, ContentBundles.ID, Wire.MAX_CONTENT_ID),
                            string(data, ContentBundles.ROOM_NAME, ContentBundles.MAX_ROOM_NAME),
                            string(data, ContentBundles.ROOM_DESCRIPTION, ContentBundles.MAX_ROOM_DESCRIPTION),
                            integer(data, RegisteredBlob.ROOM_COLOR, 0, 0xFFFFFF), style);
                }
                BlobData blob = new BlobData(type, art, data.has(LuaProxyRuntime.CLASS_KEY) ? data : null, map.cells);
                if (!blobTypes.add(blob.key())) throw invalid("duplicate blob");
                for (int i = 0; i < cur.length(); i++) {
                    int volume = integer(cur.opt(i), 0, 65_535, "blob volume");
                    if (volume == 0 && (i == 0 || i == cur.length() - 1)) throw invalid("uncropped blob");
                    if (volume != 0 && !allowed.test(start + i)) throw invalid("blob outside visibility");
                    blob.density[start + i] = volume;
                    blob.volume += volume;
                }
                blobs.add(blob);
            });
        }

        private boolean seen(int cell) {
            return map.terrain[cell] != MirrorTerrain.UNKNOWN && (map.visited[cell] || map.fov[cell]);
        }

        private void charData(JSONObject data, boolean visible) throws IOException {
            int pos = integer(data, "pos", 0, map.cells - 1);
            if (visible && !map.fov[pos]) throw invalid("mob outside visibility");
            integer(data, "HP", 0, MAX_COUNTER);
            integer(data, "HT", 1, MAX_COUNTER);
            each(array(data, "buffs", 0, 256), Buff.class, ignored -> {});
        }

        private void positions(JSONArray list, Class<?> type, java.util.function.IntPredicate allowed,
                               RecordCheck check) throws IOException {
            Set<Integer> cells = new HashSet<>();
            each(list, type, data -> {
                int pos = integer(data, "pos", 0, map.cells - 1);
                if (!allowed.test(pos)) throw invalid("entity outside visibility");
                addUnique(cells, pos, "entity position");
                check.validate(data);
            });
        }

        private void charge(int count, int depth) throws IOException {
            nodes += count;
            if (nodes > budget || depth > MAX_DEPTH) throw invalid("snapshot structure is too large");
        }

        private void tree(Object value, int depth, boolean inventoryRoot) throws IOException {
            charge(1, depth);
            if (depth == MAX_DEPTH && (value instanceof JSONObject || value instanceof JSONArray)) {
                throw invalid("snapshot nesting");
            }
            if (value instanceof JSONObject) {
                JSONObject data = (JSONObject) value;
                if (data.length() > 512) throw invalid("unsupported native record");
                Class<?> owner = null;
                if (data.has(LuaProxyRuntime.CLASS_KEY) || data.has(LuaProxyRuntime.STATE_KEY)) {
                    if (data.has(ContentBundles.ID) || data.has(ContentBundles.KIND)) throw invalid("mixed mod record types");
                    String id = string(data, LuaProxyRuntime.CLASS_KEY, Wire.MAX_CONTENT_ID);
                    int split = id.indexOf(':');
                    if (split <= 0 || !matchedMods.contains(id.substring(0, split))) {
                        throw invalid("Lua class owner did not match the room manifest: " + id);
                    }
                    owner = LuaProxyRuntime.mirrorType(id, string(data, TYPE, 200));
                    if (owner == null || !allowedObject(owner) || !(data.opt(LuaProxyRuntime.STATE_KEY) instanceof String)) {
                        throw invalid("unmatched Lua class record: " + id);
                    }
                } else if (data.has(ContentBundles.ID) || data.has(ContentBundles.KIND)) {
                    owner = registeredRecord(data);
                } else if (data.has(TYPE)) {
                    owner = vanillaType(string(data, TYPE, 200));
                    if (!allowedObject(owner)) throw invalid("unsupported native record type");
                }
                if ((data.has(MirrorBundles.ROOM_SPRITE) || data.has(MirrorBundles.ROOM_BUFF_ART))
                        && !(data.has(ContentBundles.ID) && data.has(ContentBundles.KIND))) {
                    throw invalid("presentation without registered owner");
                }
                if (owner != null) types.put(data, owner);
                if (owner == SentryRoom.Sentry.class) sentryRoom(data);
                if (owner == EscapeCrystal.class && data.has(EscapeCrystal.STORED_ITEMS)) throw invalid("private escape crystal stash");
                for (Iterator<String> it = data.keys(); it.hasNext();) {
                    String key = it.next();
                    if (key.length() > 160) throw invalid("record key too long");
                    Object child = data.opt(key);
                    if (owner != null && LuaProxyRuntime.Instance.class.isAssignableFrom(owner)
                            && key.equals(LuaProxyRuntime.STATE_KEY)) continue; // Bounded by mirror payload and scalar state limits.
                    if (owner == SentryRoom.Sentry.class && key.equals("room")) {
                        charge(6, depth + 2); // Fixed object with five validated scalar fields.
                        continue;
                    }
                    if (owner == CloakOfShadows.class && key.equals("buff")) {
                        // This is data for the enclosing item, not an instantiable Bundle object.
                        // CloakOfShadows itself constructs cloakStealth before restoring the fields.
                        JSONObject stealth = object(child, "cloak stealth");
                        if (stealth.length() != 4 || !CloakOfShadows.cloakStealth.class.getName().equals(stealth.opt(TYPE))) {
                            throw invalid("cloak stealth record");
                        }
                        integer(stealth, "id", 0, Integer.MAX_VALUE);
                        finite(stealth.opt("time"), "cloak stealth time");
                        integer(stealth, "turnsToCost", 0, 4);
                        charge(5, depth + 2);
                        continue;
                    }
                    if (owner != null && !key.equals(TYPE)) reference(data, owner, key, child);
                    // Gear and backpack records used to sit one level below the section root.
                    int offset = inventoryRoot && (key.equals("inventory") || isEquipment(key)) ? 2 : 1;
                    tree(child, depth + offset, false);
                }
                if (owner != null) {
                    if (Item.class.isAssignableFrom(owner)) {
                        integer(data, "level", -128, 128);
                        integer(data, "quantity", 0, MAX_COUNTER);
                        if (data.has("quickslotpos")) integer(data, "quickslotpos", 0, QuickSlot.SIZE - 1);
                    }
                    if (Actor.class.isAssignableFrom(owner)) {
                        integer(data, "id", 0, Integer.MAX_VALUE);
                        if (data.has("time")) finite(data.opt("time"), "actor time");
                    }
                    if (Bag.class.isAssignableFrom(owner)) each(array(data, "inventory", 0, MAX_ITEMS), Item.class, ignored -> {});
                    if (Mob.class.isAssignableFrom(owner)) charData(data, false);
                    if (owner.getSimpleName().equals("VaultSentry")) {
                        // Vanilla allocates the scan table using this field, even for nested mobs.
                        integer(data, "scan_dirs_len", 0, 64);
                    }
                    if (Armor.class.isAssignableFrom(owner) && data.has("glyph")) {
                        type(object(data.opt("glyph"), "armor glyph"), Armor.Glyph.class);
                    }
                    if (Armor.class.isAssignableFrom(owner) && data.has(LuaProxyRuntime.CLASS_KEY)) {
                        integer(data, "spd.lua.armor_tier", 1, 5);
                    }
                    if (Weapon.class.isAssignableFrom(owner) && data.has("enchantment")) {
                        type(object(data.opt("enchantment"), "weapon enchantment"), Weapon.Enchantment.class);
                    }
                    if (owner == MagesStaff.class && data.has("wand")) {
                        type(object(data.opt("wand"), "staff wand"), Wand.class);
                    }
                    if (DriedRose.class.isAssignableFrom(owner)) {
                        if (data.has("weapon")) type(object(data.opt("weapon"), "ghost weapon"), MeleeWeapon.class);
                        if (data.has("armor")) type(object(data.opt("armor"), "ghost armor"), Armor.class);
                    }
                }
            } else if (value instanceof JSONArray) {
                JSONArray array = (JSONArray) value;
                if (array.length() > MAX_CELLS) throw invalid("array too long");
                for (int i = 0; i < array.length(); i++) tree(array.opt(i), depth + 1, false);
            } else if (value instanceof String) {
                if (((String) value).length() > 4096) throw invalid("string too long");
            } else if (value instanceof Number) {
                finite(value, "numeric value");
            } else if (!(value instanceof Boolean) && value != JSONObject.NULL) {
                throw invalid("invalid JSON value");
            }
        }

        private Class<?> registeredRecord(JSONObject data) throws IOException {
            String id = string(data, ContentBundles.ID, Wire.MAX_CONTENT_ID);
            String kind = string(data, ContentBundles.KIND, 16);
            // Floors have their own shape; generation rooms never occur as registered records here.
            switch (kind) {
                case "weapon": case "missile": case "armor": case "potion": case "scroll":
                case "artifact": case "wand": case "ring": case "food": case "runestone":
                case "spell": case "trinket": case "item": case "enchantment": case "glyph":
                case "mob": case "npc": case "buff": case "trap": case "plant": case "seed": case "blob":
                    break;
                default: throw invalid("unsupported registered content kind");
            }
            Class<?> owner = ContentBundles.proxyType(kind);
            if (!Names.isQualifiedId(id) || owner == null || !owner.getName().equals(data.opt(TYPE))) {
                throw invalid("invalid registered content type or ID");
            }
            if (!kind.equals("blob") || data.has(ContentBundles.ROOM_NAME) || data.has(ContentBundles.ROOM_DESCRIPTION)) {
                string(data, ContentBundles.ROOM_NAME, ContentBundles.MAX_ROOM_NAME);
                string(data, ContentBundles.ROOM_DESCRIPTION, ContentBundles.MAX_ROOM_DESCRIPTION);
            }
            if (owner == RegisteredWeapon.class || kind.equals("armor") || kind.equals("missile")) {
                integer(data, ContentBundles.ROOM_TIER, 1, 5);
            }
            if (kind.equals("seed") && !RoomEffects.vanillaItemImage(integer(data, MirrorMapArt.FRAME, 0, 511))) {
                throw invalid("seed frame");
            }
            boolean actorSprite = kind.equals("mob") || kind.equals("npc");
            boolean buff = kind.equals("buff");
            try {
                if (data.has(MirrorBundles.ROOM_SPRITE)) {
                    if (!actorSprite) throw invalid("sprite on non-mob record");
                    MirrorBundles.sprite(data.opt(MirrorBundles.ROOM_SPRITE));
                }
                if (buff) MirrorBundles.buffArt(data.opt(MirrorBundles.ROOM_BUFF_ART));
                else if (data.has(MirrorBundles.ROOM_BUFF_ART)) throw invalid("icon on non-buff record");
            } catch (IllegalArgumentException e) {
                throw invalid("registered presentation descriptor");
            }
            if (actorSprite || buff) actorProxyFields(data, buff);
            return owner;
        }

        private void actorProxyFields(JSONObject data, boolean buff) throws IOException {
            for (Iterator<String> it = data.keys(); it.hasNext();) {
                String key = it.next();
                switch (key) {
                    case TYPE: case ContentBundles.ID: case ContentBundles.KIND:
                    case ContentBundles.ROOM_NAME: case ContentBundles.ROOM_DESCRIPTION:
                    case "time": case "id":
                        continue;
                    case MirrorBundles.ROOM_BUFF_ART:
                        if (buff) continue;
                        break;
                    case "mnemonic_extended":
                        if (buff) { bool(data.opt(key), key); continue; }
                        break;
                    case MirrorBundles.ROOM_SPRITE: case "pos": case "HP": case "HT": case "buffs":
                        if (!buff) continue;
                        break;
                    case "state":
                        if (!buff) {
                            switch (string(data, key, 16)) {
                                case "SLEEPING": case "WANDERING": case "HUNTING":
                                case "INVESTIGATING": case "FLEEING": case "PASSIVE":
                                    continue;
                                default: throw invalid("registered mob state");
                            }
                        }
                        break;
                    case "seen": case "using_stealth":
                        if (!buff) { bool(data.opt(key), key); continue; }
                        break;
                    case "prev_pos": case "target": case "max_lvl": case "enemy_id":
                    case "invest_turns": case "wander_pos_idx":
                        if (!buff) { integer(data, key, Integer.MIN_VALUE, Integer.MAX_VALUE); continue; }
                        break;
                    case "swarm_time":
                        if (!buff) { finite(data.opt(key), key); continue; }
                        break;
                    case "wander_positions":
                        if (!buff) {
                            JSONArray cells = array(data, key, 0, MAX_CELLS);
                            for (int i = 0; i < cells.length(); i++) integer(cells.opt(i), Integer.MIN_VALUE, Integer.MAX_VALUE, key);
                            continue;
                        }
                        break;
                    default: break;
                }
                throw invalid("unexpected registered actor field");
            }
        }

        private void sentryRoom(JSONObject sentry) throws IOException {
            // EmptyRoom is only legal in this field of this exact native type. It is
            // a bounds record, not a license to restore rooms or arbitrary children.
            JSONObject room = object(sentry.opt("room"), "sentry room");
            if (room.length() != 5 || !EmptyRoom.class.getName().equals(room.opt(TYPE))) {
                throw invalid("sentry room record");
            }
            int left = integer(room, "left", 0, map.width - 1);
            int top = integer(room, "top", 0, map.height - 1);
            int right = integer(room, "right", left + 2, map.width - 1);
            int bottom = integer(room, "bottom", top + 2, map.height - 1);
            int cell = integer(sentry, "pos", 0, map.cells - 1);
            int x = cell % map.width, y = cell / map.width;
            if (x <= left || x >= right || y <= top || y >= bottom) throw invalid("sentry outside room");
            finite(sentry.opt("initial_delay"), "sentry initial delay");
            finite(sentry.opt("cur_delay"), "sentry current delay");
            float initial = (float) sentry.optDouble("initial_delay");
            float current = (float) sentry.optDouble("cur_delay");
            if (initial <= 0 || current < 0 || current > Math.max(initial, Actor.TICK)) {
                throw invalid("sentry charge delay");
            }
            types.put(room, EmptyRoom.class);
        }

        private void reference(JSONObject data, Class<?> owner, String key, Object value) throws IOException {
            String name = owner.getSimpleName();
            Class<?> expected = null;
            boolean list = false;
            switch (name) {
                case "CrystalGuardian": if (key.equals("sprite")) expected = CrystalGuardianSprite.class; break;
                case "CrystalSpire": if (key.equals("sprite")) expected = CrystalSpireSprite.class; break;
                case "CrystalWisp": if (key.equals("sprite")) expected = CrystalWispSprite.class; break;
                case "YogDzewa":
                    if (key.equals("fist_summons") || key.equals("regular_summons") || key.equals("challenges_summons")) {
                        expected = Mob.class;
                        list = true;
                    }
                    break;
                case "Summoning": if (key.equals("summon")) expected = Mob.class; break;
                case "SummonElemental": if (key.equals("summon_class")) expected = Mob.class; break;
                case "VariedChargeTracker": if (key.equals("weapon")) expected = KindOfWeapon.class; break;
                case "SandalsOfNature":
                    if (key.equals("seeds")) { expected = Plant.Seed.class; list = true; }
                    if (key.equals("cur_seed_effect")) expected = Plant.Seed.class;
                    break;
                case "UnstableSpellbook": if (key.equals("scrolls")) { expected = Scroll.class; list = true; } break;
                case "HolyTome": if (key.equals("quick_cls")) expected = ClericSpell.class; break;
                case "Bleeding": case "Corrosion": case "CorrosiveGas":
                    if (key.equals("source")) expected = Object.class;
                    break;
                default:
                    if (key.equals("item_class") && Notes.Record.class.isAssignableFrom(owner)) expected = Item.class;
                    else if (key.equals("item") && owner.getName().contains(".RecallInscription$")) expected = Item.class;
                    else if (key.equals("trap") && owner.getName().contains(".ReclaimTrap$")) expected = Trap.class;
                    else if (key.equals("gas_type") && owner.getName().contains(".ChaoticCenser$")) expected = Blob.class;
                    else if (key.equals("set_enchants") && owner.getName().contains(".MissileWeapon$")) {
                        expected = Weapon.Enchantment.class;
                        list = true;
                    }
            }
            if (expected != null) {
                if (list) {
                    if (!(value instanceof JSONArray) || ((JSONArray) value).length() > MAX_MOBS) throw invalid("class list");
                    JSONArray names = (JSONArray) value;
                    for (int i = 0; i < names.length(); i++) allowReference(data, names.opt(i), expected);
                } else {
                    allowReference(data, value, expected);
                }
            }
        }

        private void allowReference(JSONObject data, Object value, Class<?> expected) throws IOException {
            if (!(value instanceof String)) throw invalid("class reference");
            String name = ((String) value).replace("class ", "");
            if (name.isEmpty() || name.equals("null")) return;
            Class<?> type = ContentBundles.proxyReference(name);
            if (type == null) type = vanillaType(name);
            if (!expected.isAssignableFrom(type)) throw invalid("incompatible class reference");
            references.computeIfAbsent(data, ignored -> new HashMap<>()).put(name, type);
        }

        private void each(JSONArray records, Class<?> expected, RecordCheck check) throws IOException {
            for (int i = 0; i < records.length(); i++) {
                JSONObject data = object(records.opt(i), "native record");
                type(data, expected);
                check.validate(data);
            }
        }

        private void type(JSONObject data, Class<?> expected) throws IOException {
            Class<?> actual = types.get(data);
            if (actual == null || !expected.isAssignableFrom(actual)) throw invalid("expected " + expected.getSimpleName());
        }

        private void exact(JSONObject data, Class<?> expected) throws IOException {
            if (types.get(data) != expected) throw invalid("expected " + expected.getSimpleName());
        }
    }

    @FunctionalInterface private interface RecordCheck { void validate(JSONObject data) throws IOException; }

    private static boolean allowedObject(Class<?> type) {
        int modifiers = type.getModifiers();
        if (java.lang.reflect.Modifier.isAbstract(modifiers) || type.isMemberClass()
                && !java.lang.reflect.Modifier.isStatic(modifiers)) return false;
        if (!Bundlable.class.isAssignableFrom(type)) return false;
        return type == Hero.class || type == Heap.class || type == LevelTransition.class || type == TargetedCell.class
                || Mob.class.isAssignableFrom(type) || Blob.class.isAssignableFrom(type) || Buff.class.isAssignableFrom(type)
                || Item.class.isAssignableFrom(type) || Plant.class.isAssignableFrom(type) || Trap.class.isAssignableFrom(type)
                || CustomTilemap.class.isAssignableFrom(type) || Notes.Record.class.isAssignableFrom(type)
                || ArmorAbility.class.isAssignableFrom(type) || Armor.Glyph.class.isAssignableFrom(type)
                || Weapon.Enchantment.class.isAssignableFrom(type) || type == Bomb.Fuse.class;
    }

    private static Class<?> vanillaType(String name) throws IOException {
        if (!name.startsWith(GAME_PACKAGE) || name.length() > 200) throw invalid("non-vanilla class");
        try {
            Class<?> type = Class.forName(name, false, Hero.class.getClassLoader());
            if (type.getClassLoader() != Hero.class.getClassLoader()
                    || !Objects.equals(codeSource(type), VANILLA_SOURCE)) {
                throw invalid("non-vanilla class origin");
            }
            return type;
        } catch (ClassNotFoundException | LinkageError failure) {
            throw new IOException("Unknown native mirror class", failure);
        }
    }

    private static CodeSource codeSource(Class<?> type) {
        // ART's application classes need not have JVM protection domains.
        ProtectionDomain domain = type.getProtectionDomain();
        return domain == null ? null : domain.getCodeSource();
    }

    private static JSONObject json(String text) throws IOException, JSONException {
        // The platform JSON parser recurses. Bound nesting before giving it either transport's text.
        boolean quoted = false, escape = false;
        int nesting = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (escape) escape = false;
                else if (c == '\\') escape = true;
                else if (c == '"') quoted = false;
            } else if (c == '"') {
                quoted = true;
            } else if (c == '{' || c == '[') {
                if (++nesting > MAX_DEPTH) throw invalid("snapshot nesting");
            } else if (c == '}' || c == ']') {
                if (--nesting < 0) throw invalid("snapshot syntax");
            } else if (c == '\'' || c == '/' || c == '#' || c == ';' || c == '=' || c == 0) {
                throw invalid("non-JSON snapshot syntax");
            }
        }
        if (quoted || nesting != 0) throw invalid("incomplete snapshot");
        org.json.JSONTokener tokener = new org.json.JSONTokener(text);
        JSONObject result = object(tokener.nextValue(), "section");
        if (tokener.nextClean() != 0) throw invalid("trailing section data");
        return result;
    }

    private static JSONObject object(Object value, String field) throws IOException {
        if (!(value instanceof JSONObject)) throw invalid("expected object: " + field);
        return (JSONObject) value;
    }

    private static JSONArray array(JSONObject data, String key, int min, int max) throws IOException {
        JSONArray list = data.optJSONArray(key);
        if (list == null || list.length() < min || list.length() > max) throw invalid("invalid array: " + key);
        return list;
    }

    private static String string(JSONObject data, String key, int max) throws IOException {
        Object value = data.opt(key);
        if (!(value instanceof String) || ((String) value).length() > max) throw invalid("invalid string: " + key);
        return (String) value;
    }

    private static boolean bool(Object value, String field) throws IOException {
        if (!(value instanceof Boolean)) throw invalid("expected boolean: " + field);
        return (Boolean) value;
    }

    private static boolean[] booleans(JSONObject data, String key, int count) throws IOException {
        JSONArray list = array(data, key, count, count);
        boolean[] flags = new boolean[count];
        for (int i = 0; i < count; i++) flags[i] = bool(list.opt(i), key);
        return flags;
    }

    private static int integer(JSONObject data, String key, int min, int max) throws IOException {
        return integer(data.opt(key), min, max, key);
    }

    private static int integer(Object value, int min, int max, String field) throws IOException {
        long number = whole(value, field);
        if (number < min || number > max) throw invalid("out of range: " + field);
        return (int) number;
    }

    private static long whole(Object value, String field) throws IOException {
        if (value instanceof Integer || value instanceof Long) return ((Number) value).longValue();
        throw invalid("expected integer: " + field);
    }

    private static void finite(Object value, String field) throws IOException {
        if (!(value instanceof Number) || !Float.isFinite(((Number) value).floatValue())) throw invalid("invalid number: " + field);
    }

    private static <T extends Enum<T>> T enumValue(JSONObject data, String key, Class<T> type) throws IOException {
        try { return Enum.valueOf(type, string(data, key, 64)); }
        catch (IllegalArgumentException error) { throw invalid("invalid enum: " + key); }
    }

    private static boolean isEquipment(String key) {
        for (String name : EQUIPMENT) if (name.equals(key)) return true;
        return false;
    }

    private static void inventoryRecords(JSONArray array, List<JSONObject> ordered) throws IOException {
        for (int i = 0; i < array.length(); i++) {
            JSONObject record = object(array.opt(i), "inventory item");
            if (ordered.size() == MAX_ITEMS) throw invalid("inventory too large");
            ordered.add(record);
            JSONArray nested = record.optJSONArray("inventory");
            if (nested != null) inventoryRecords(nested, ordered);
        }
    }

    private static void addUnique(Set<Integer> ids, int id, String label) throws IOException {
        if (!ids.add(id)) throw invalid("duplicate " + label);
    }

    private static IOException invalid(String reason) { return new IOException("Invalid native mirror: " + reason); }
}
