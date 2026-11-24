package dev.spdmaker.mp.client;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.QuickSlot;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Barrier;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Burning;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Invisibility;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Levitation;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Light;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Belongings;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.ArmorAbility;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.ClericSpell;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.DivineIntervention;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.GuidingLight;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.CrystalGuardian;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.CrystalSpire;
import com.shatteredpixel.shatteredpixeldungeon.effects.TargetedCell;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.KindOfWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.KindofMisc;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.CloakOfShadows;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import com.shatteredpixel.shatteredpixeldungeon.items.bombs.Bomb;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blocking;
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
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CrystalGuardianSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CrystalSpireSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CrystalWispSprite;
import com.shatteredpixel.shatteredpixeldungeon.tiles.CustomTilemap;
import com.shatteredpixel.shatteredpixeldungeon.ui.ActionIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.BossHealthBar;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;
import com.watabou.noosa.Game;
import com.watabou.noosa.Gizmo;
import com.watabou.utils.Bundlable;
import com.watabou.utils.Bundle;
import com.watabou.utils.Reflection;
import com.watabou.utils.SparseArray;
import com.watabou.utils.PathFinder;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.level.FloorSpec;
import dev.spdmaker.bridge.ContentBundles;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.bridge.LevelFeatures;
import dev.spdmaker.bridge.MirrorBundles;
import dev.spdmaker.bridge.MirrorMapArt;
import dev.spdmaker.bridge.MirrorTerrain;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RegisteredBlob;
import dev.spdmaker.bridge.RegisteredPlant;
import dev.spdmaker.bridge.RegisteredTrap;
import dev.spdmaker.bridge.RegisteredLevel;
import dev.spdmaker.bridge.RegisteredWeapon;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.bridge.RoomEffects.SpritePresentation;
import dev.spdmaker.bridge.RoomMusic;
import dev.spdmaker.bridge.RoomVisuals;
import dev.spdmaker.bridge.SentryPresentation;
import dev.spdmaker.mp.protocol.Wire;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.CodeSource;
import java.security.ProtectionDomain;
import java.util.ArrayList;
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
    private static final int MAX_SIDE = 160;
    private static final int MAX_CELLS = 16_384;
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
    private byte[] parsedMapBytes;
    private MapData parsedMap;
    private final IdentityHashMap<Item, Integer> itemIds = new IdentityHashMap<>();
    private Map<Integer, Saved<Item>> inventory = new HashMap<>();
    private Map<Integer, Saved<Mob>> mobs = new LinkedHashMap<>();
    private Map<Integer, Saved<Heap>> heaps = new LinkedHashMap<>();
    private final Map<Integer, Ally> allies = new LinkedHashMap<>();
    private List<AllyData> allyData = List.of();
    private JSONObject lastEntities;
    private int heroId;
    private int bossId;
    private boolean bossBleeding;
    private RoomMusic playing;

    int itemId(Item item) { return itemIds.getOrDefault(item, 0); }
    boolean hasItem(int id) { return inventory.containsKey(id); }

    int[] vaultLocks() { return geometry.vaultLocks; }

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

    List<AllyData> visibleAllies() {
        return installed != null && level == Dungeon.level && installed.depth == Dungeon.depth
                && installed.branch == Dungeon.branch ? allyData : List.of();
    }

    boolean requiresScene(MirrorState state) throws IOException {
        MapData next = map(state);
        return installed == null || installed.depth != state.depth || installed.branch != state.branch
                || next.width != geometry.width || next.height != geometry.height || !next.type.equals(geometry.type)
                || next.variance != geometry.variance || next.theme != geometry.theme
                || !Objects.equals(next.tiles, geometry.tiles) || !Objects.equals(next.water, geometry.water);
    }

    InterlevelScene.Mode arrivalMode(MirrorState state) throws IOException {
        try {
            String mode = json(state.section(MirrorState.HERO)).getString("arrival");
            switch (mode) {
                case "ASCEND": case "DESCEND": case "FALL": case "RETURN":
                    return InterlevelScene.Mode.valueOf(mode);
                default: throw invalid("unknown floor arrival kind");
            }
        } catch (JSONException failure) {
            throw new IOException("Missing native floor arrival kind", failure);
        }
    }

    void install(MirrorState state) throws IOException {
        MapData map = map(state);
        Check check = new Check(map);
        try {
            check.map();
            HeroData self = check.hero(json(state.section(MirrorState.HERO)));
            EntityData actors = check.entities(json(state.section(MirrorState.ENTITIES)));
            check.seat(self, actors);
            BossHealthBar.assignBoss(null);
            playing = null;
            try (MirrorBundles scope = check.scope()) {
                Level next = map.theme == null ? LEVELS.get(map.type).get()
                        : RegisteredLevel.mirror(map.theme, map.tiles, map.water);
                next.version = map.version;
                next.feeling = map.feeling;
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
                NativePlay.varianceSeed(map.variance);
                TargetedCell.cells.clear();
                itemIds.clear();
                inventory.clear();
                mobs.clear();
                heaps.clear();
                allies.clear();
                lastEntities = null;
                level = next;
                applyMap(map, true);
                level.buildFlagMaps();
                level.cleanWalls();
                applyHero(self, scope);
                applyEntities(actors, null, null, false, false);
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
        }
    }

    void update(MirrorState state, NativePlay.SceneAccess scene) throws IOException {
        commit(frame(state), scene, null);
    }

    Frame frame(MirrorState state) throws IOException {
        if (requiresScene(state) || Dungeon.level != level) throw invalid("floor changed during update");
        return new Frame(state, map(state));
    }

    final class Frame {
        final MirrorState state;
        private final MapData map;
        private final Check check;
        private EntityData entities;
        private boolean geometryApplied;
        private boolean featuresStaged, blobsStaged;
        private Map<Integer, Saved<Mob>> entering;

        Frame(MirrorState state, MapData map) {
            this.state = state;
            this.map = map;
            this.check = new Check(map);
            geometryApplied = !state.changed(installed, MirrorState.MAP);
        }

        boolean[] nextFov() { return geometryApplied ? null : map.fov; }

        Char actor(int id) {
            Saved<Mob> arrival = entering == null ? null : entering.get(id);
            return arrival == null ? NativeMirror.this.actor(id) : arrival.object;
        }

        private EntityData entities() throws IOException, JSONException {
            if (entities == null) {
                entities = check.entities(json(state.section(MirrorState.ENTITIES)));
                if (entities.actorIds.contains(heroId) || entities.reveal != null && entities.reveal.actorIds.contains(heroId)) {
                    throw invalid("duplicate seat actor ID");
                }
            }
            return entities;
        }

        private void geometry(NativePlay.SceneAccess scene) throws IOException, JSONException {
            if (!geometryApplied) {
                check.map();
                try (MirrorBundles scope = check.scope()) {
                    updateGeometry(map, scene);
                }
                geometryApplied = true;
            }
        }

        private void reveal(RevealData step, NativePlay.SceneAccess scene) throws IOException, JSONException {
            if (geometryApplied) return;
            boolean[] oldFov = geometry.fov;
            geometry(scene);
            try (MirrorBundles scope = check.scope()) {
                if (step != null) {
                    BitSet cells = (BitSet) step.cells.clone();
                    // This may be a coalesced client frame; don't overwrite records we already saw.
                    for (int cell = cells.nextSetBit(0); cell >= 0; cell = cells.nextSetBit(cell + 1)) {
                        if (oldFov[cell]) cells.clear(cell);
                    }
                    Map<Integer, Saved<Heap>> next = new LinkedHashMap<>(heaps);
                    next.keySet().removeIf(cells::get);
                    for (Map.Entry<Integer, Saved<Heap>> entry : records(step.heaps, "pos", Heap.class, heaps).entrySet()) {
                        if (cells.get(entry.getKey())) next.put(entry.getKey(), entry.getValue());
                    }
                    applyHeaps(next, scene);
                    revealFeatures(level.plants, step.plants, cells, Plant.class);
                    featuresStaged = !cells.isEmpty();
                    revealFeatures(level.traps, step.traps, cells, Trap.class);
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
            if (entering == null) entering = new HashMap<>();
            entering.put(id, actor);
        }
        Char beginMotion(RoomEffects.Event cue, NativePlay.SceneAccess scene) throws IOException {
            try {
                Char actor = actor(cue.actor);
                if (!geometryApplied) {
                    EntityData incoming = state.changed(installed, MirrorState.ENTITIES) ? entities() : null;
                    RevealData step = incoming == null ? null : incoming.reveal;
                    if (step != null && step.matches(cue) && (actor instanceof Hero || incoming.hasAlly(cue.actor))) {
                        reveal(step, scene);
                    } else if (step == null && actor == Dungeon.hero) {
                        reveal(null, scene);
                    }
                }
                if (actor != null || !state.changed(installed, MirrorState.ENTITIES)) return actor;
                // Only materialize the arriving actor. HP comes from the motion cue, not the final frame.
                EntityData incoming = entities();
                for (int i = 0; i < incoming.mobs.length(); i++) {
                    JSONObject record = incoming.mobs.getJSONObject(i);
                    if (record.getInt("id") != cue.actor) continue;
                    Mob mob;
                    try (MirrorBundles scope = check.scope()) {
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
        boolean changedHero = state.changed(installed, MirrorState.HERO);
        boolean changedEntities = state.changed(installed, MirrorState.ENTITIES);
        Check check = frame.check;
        try {
            HeroData self = changedHero ? check.hero(json(state.section(MirrorState.HERO))) : null;
            EntityData actors = changedEntities ? frame.entities() : null;
            check.seat(self, actors);
            frame.geometry(scene);
            try (MirrorBundles scope = check.scope()) {
                if (self != null) applyHero(self, scope);
                if (actors != null) {
                    frame.commitArrivals(actors);
                    applyEntities(actors, scene, effects, frame.featuresStaged, frame.blobsStaged);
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
            if (map.music != playing) {
                map.music.play();
                playing = map.music;
            }
            if (state.changed(installed, MirrorState.MAP) || changedEntities) GameScene.afterObserve();
            if (changedHero || changedEntities) GameScene.sortMobSprites();
            if (changedHero) GameScene.updateItemDisplays = true;
            geometry = map;
            installed = state;
            projectActors();
        } catch (IOException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IOException("Could not update native mirror", failure);
        }
    }

    private void updateGeometry(MapData map, NativePlay.SceneAccess scene) throws JSONException, IOException {
        boolean changedCustom = !equalLayers(geometry.raw, map.raw);
        BitSet terrainDirty = new BitSet();
        BitSet fogDirty = new BitSet();
        for (int i = 0; i < map.cells; i++) {
            if (geometry.terrain[i] != map.terrain[i]) terrainDirty.set(i);
            if (geometry.fov[i] != map.fov[i] || geometry.visited[i] != map.visited[i]
                    || geometry.mapped[i] != map.mapped[i]) fogDirty.set(i);
        }
        applyMap(map, changedCustom);
        for (int cell = terrainDirty.nextSetBit(0); cell >= 0; cell = terrainDirty.nextSetBit(cell + 1)) {
            if (level.insideMap(cell)) level.updateCellFlags(cell);
            updateDiscoverable(cell);
        }
        if (changedCustom) {
            scene.rebuildCustomTiles();
            GameScene.updateMap();
        } else {
            for (int cell = terrainDirty.nextSetBit(0); cell >= 0; cell = terrainDirty.nextSetBit(cell + 1)) {
                GameScene.updateMap(cell);
            }
            if (!fogDirty.isEmpty()) refreshFog(fogDirty, map.width);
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

    private void projectActors(Map<Integer, Saved<Mob>> entering) {
        Map<Integer, Char> actors = new HashMap<>();
        if (Dungeon.hero.isAlive()) actors.put(heroId, Dungeon.hero);
        for (Map.Entry<Integer, Saved<Mob>> entry : mobs.entrySet()) {
            Mob mob = entry.getValue().object;
            if (mob.isAlive() && level.heroFOV[mob.pos]) actors.put(entry.getKey(), mob);
        }
        if (entering != null) {
            for (Map.Entry<Integer, Saved<Mob>> entry : entering.entrySet()) {
                Mob mob = entry.getValue().object;
                if (mob.isAlive() && level.heroFOV[mob.pos]) actors.put(entry.getKey(), mob);
            }
        }
        for (Map.Entry<Integer, Ally> entry : allies.entrySet()) {
            Hero hero = entry.getValue().hero;
            if (hero.isAlive() && level.heroFOV[hero.pos]) actors.put(entry.getKey(), hero);
        }
        NativePlay.projectActors(actors);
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
            level.discoverable[cell] = visible;
        }
    }

    private static void refreshFog(BitSet dirty, int width) {
        int left = width, right = 0, top = dirty.nextSetBit(0) / width, bottom = top;
        for (int cell = dirty.nextSetBit(0); cell >= 0; cell = dirty.nextSetBit(cell + 1)) {
            left = Math.min(left, cell % width);
            right = Math.max(right, cell % width);
            bottom = cell / width;
        }
        GameScene.updateFog(left, top, right - left + 1, bottom - top + 1);
    }

    /** Refresh the vanilla bag while AlchemyScene is open. No floor view lives in that scene. */
    void updateAlchemyInventory(MirrorState state, MirrorState previous) throws IOException {
        if (!state.changed(previous, MirrorState.HERO)) return;
        try {
            Check check = new Check(map(state));
            HeroData self = check.hero(json(state.section(MirrorState.HERO)));
            try (MirrorBundles scope = check.scope()) {
                applyHero(self, scope);
            }
        } catch (IOException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IOException("Could not update alchemy mirror inventory", failure);
        }
    }

    private MapData map(MirrorState state) throws IOException {
        byte[] bytes = state.section(MirrorState.MAP);
        if (state.depth < 1 || state.depth > FloorSpec.MAX_DEPTH || state.branch < 0 || state.branch > FloorSpec.MAX_BRANCH) {
            throw invalid("floor identifier");
        }
        if (parsedMapBytes != bytes) {
            try {
                parsedMap = new MapData(json(bytes));
                parsedMapBytes = bytes;
            } catch (JSONException failure) {
                throw new IOException("Invalid native map", failure);
            }
        }
        return parsedMap;
    }

    private void applyMap(MapData map, boolean custom) throws JSONException, IOException {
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
        level.locked = map.locked;
        level.feeling = map.feeling;
        level.viewDistance = map.distance;
        if (Dungeon.hero != null) Dungeon.hero.fieldOfView = level.heroFOV;
        level.transitions.clear();
        level.transitions.addAll(loadList(map.raw, "transitions", LevelTransition.class));
        if (custom) {
            replace(level.customTiles, loadList(map.raw, TILE_LAYERS[0], CustomTilemap.class));
            replace(level.customTerrain, loadList(map.raw, TILE_LAYERS[1], CustomTilemap.class));
            replace(level.customWalls, loadList(map.raw, TILE_LAYERS[2], CustomTilemap.class));
        }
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
        if (buff instanceof Barrier || buff instanceof Blocking.BlockBuff || buff instanceof DivineIntervention.DivineShield) {
            return CharSprite.State.SHIELDED;
        }
        return null;
    }

    private static int refreshHeroBuffFx(Set<Buff> buffs, boolean on) {
        int states = 0;
        for (Buff buff : buffs) {
            CharSprite.State persistent = persistentHeroState(buff);
            if (persistent == null) buff.fx(on);
            else states |= 1 << persistent.ordinal();
        }
        return states;
    }

    private void applyHero(HeroData self, MirrorBundles scope) throws JSONException, IOException {
        Hero hero = Dungeon.hero;
        int oldPos = hero.pos;
        int oldTier = hero.tier();
        HeroClass oldClass = hero.heroClass;
        boolean alive = hero.isAlive();
        CharSprite sprite = hero.sprite;
        Bundle bundle = MirrorBundles.wrap(self.raw);
        Dungeon.quickslot = new QuickSlot();
        Potion.restore(bundle);
        Ring.restore(bundle);
        Scroll.restore(bundle);
        Dungeon.gold = self.gold;
        Dungeon.energy = self.energy;
        NativePlay.ghostQuestCompleted(self.ghostQuestCompleted);
        boolean changedArt = NativePlay.localHeroArt(self.sheet, self.portrait);

        // Reuse exact same server item across hero-only frames without running additive item restores again.
        // A reused bag covers its entire subtree, which is itself checked against the transmitted item IDs.
        for (int i = 0; i < self.items.size(); i++) {
            JSONObject record = self.items.get(i);
            // Vanilla reconstructs a cloak's active buff through item restore. Reusing an
            // attached cloak would leave Hero.restoreFromBundle unable to reattach that buff.
            if (activeCloak(record)) continue;
            Saved<Item> saved = inventory.get(self.ids[i]);
            if (saved == null || !saved.matches(record)) continue;
            if (saved.object instanceof Bag) {
                List<JSONObject> children = new ArrayList<>();
                inventoryRecords(record.getJSONArray("inventory"), children);
                Iterator<Item> restored = ((Bag) saved.object).iterator();
                boolean identical = i + children.size() < self.items.size();
                for (int j = 0; identical && j < children.size(); j++) {
                    Saved<Item> child = inventory.get(self.ids[i + j + 1]);
                    identical = restored.hasNext() && child != null && child.object == restored.next()
                            && child.matches(children.get(j)) && !activeCloak(children.get(j));
                }
                identical &= !restored.hasNext();
                if (!identical) continue;
            }
            scope.remember(record, saved.object);
        }
        // Rebuild buff data, but leave persistent sprite resources alone unless their state changes.
        Set<Buff> oldBuffs = hero.buffs();
        int oldBuffStates = sprite == null ? 0 : refreshHeroBuffFx(oldBuffs, false);
        hero.sprite = null;
        try {
            for (Buff buff : oldBuffs) hero.remove(buff);
            // Removing buffs without detach leaves derived state behind; rebuild it from this snapshot.
            hero.invisible = 0;
            hero.viewDistance = level.viewDistance;
            hero.flying = false;
            hero.needsShieldUpdate = true;
            hero.needsIncomingDOTUpdate = true;
            hero.belongings.lostInventory(false);
            // As in a fresh vanilla load, let serialized buffs attach before restoring the
            // subclass; an earlier Invisibility buff must not create a duplicate Preparation.
            if (hero.subClass == HeroSubClass.ASSASSIN) hero.subClass = HeroSubClass.NONE;
            hero.restoreFromBundle(bundle.getBundle("hero"));
            hero.resting = self.resting;
            for (JSONObject record : self.items) {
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
        hero.fieldOfView = level.heroFOV;
        hero.ready = hero.isAlive();
        heroId = self.actor;
        ActionIndicator.clearAction();
        if (self.actionBuff > 0 && hero.isAlive()) {
            for (Buff buff : hero.buffs()) {
                if (buff instanceof ActionIndicator.Action && buff.id() == self.actionBuff) {
                    ActionIndicator.setAction((ActionIndicator.Action) buff);
                    break;
                }
            }
        }

        IdentityHashMap<Item, JSONObject> bound = new IdentityHashMap<>();
        Map<Integer, Saved<Item>> next = new HashMap<>();
        itemIds.clear();
        for (int i = 0; i < self.items.size(); i++) {
            JSONObject record = self.items.get(i);
            Item item = Item.class.cast(scope.object(record));
            if (item == null || bound.put(item, record) != null) throw invalid("inventory restore changed item identity");
            next.put(self.ids[i], new Saved<>(record, item));
            itemIds.put(item, self.ids[i]);
        }
        int restoredCount = 0;
        for (Item item : hero.belongings) {
            if (!bound.containsKey(item)) throw invalid("inventory restore changed membership");
            restoredCount++;
        }
        if (restoredCount != next.size()) throw invalid("inventory restore changed item count");
        inventory = next;
        Dungeon.quickslot.reset();
        Dungeon.quickslot.restorePlaceholders(bundle);
        for (Map.Entry<Item, JSONObject> entry : bound.entrySet()) {
            JSONObject record = entry.getValue();
            if (record.has("quickslotpos")) Dungeon.quickslot.setSlot(record.getInt("quickslotpos"), entry.getKey());
        }
        Notes.restoreFromBundle(bundle);
        if (sprite != null) {
            if (oldPos != hero.pos) {
                sprite.turnTo(oldPos, hero.pos);
                sprite.place(hero.pos);
            }
            if (sprite instanceof HeroSprite && (oldTier != hero.tier() || oldClass != hero.heroClass || changedArt)) {
                ((HeroSprite) sprite).disguise(hero.heroClass);
                GameScene.updateAvatar();
            } else if (alive && !hero.isAlive()) {
                sprite.die();
            }
            if (!alive && hero.isAlive()) sprite.idle();
            int newBuffStates = refreshHeroBuffFx(hero.buffs(), true);
            for (int changed = oldBuffStates ^ newBuffStates; changed != 0; changed &= changed - 1) {
                int bit = Integer.lowestOneBit(changed);
                CharSprite.State state = SPRITE_STATES[Integer.numberOfTrailingZeros(bit)];
                if ((newBuffStates & bit) != 0) sprite.add(state);
                else sprite.remove(state);
            }
            BuffIndicator.refreshHero();
        }
    }

    private void applyEntities(EntityData data, NativePlay.SceneAccess scene, NativeEffects effects,
                               boolean featuresStaged, boolean blobsStaged) throws JSONException, IOException {
        Map<Integer, Saved<Mob>> nextMobs = records(data.mobs, "id", Mob.class, mobs);
        Map<Integer, Saved<Heap>> nextHeaps = records(data.heaps, "pos", Heap.class, heaps);
        boolean changedPlants = featuresStaged || changedRecords(lastEntities, data.raw, "plants");
        boolean changedTraps = featuresStaged || changedRecords(lastEntities, data.raw, "traps");
        boolean changedTargets = changedRecords(lastEntities, data.raw, "targeted_cells");
        boolean changedBlobs = blobsStaged || changedRecords(lastEntities, data.raw, "blobs");

        level.mobs.clear();
        for (Saved<Mob> saved : nextMobs.values()) level.mobs.add(saved.object);
        applyHeaps(nextHeaps, scene);
        if (changedPlants) {
            int[] previous = level.plants.keyArray();
            level.plants.clear();
            for (Plant plant : loadList(data.raw, "plants", Plant.class)) level.plants.put(plant.pos, plant);
            if (scene != null) {
                for (int cell : previous) GameScene.updateMap(cell);
                for (int cell : level.plants.keyArray()) GameScene.updateMap(cell);
            }
        }
        if (changedTraps) {
            int[] previous = level.traps.keyArray();
            level.traps.clear();
            for (Trap trap : loadList(data.raw, "traps", Trap.class)) level.traps.put(trap.pos, trap);
            if (scene != null) {
                for (int cell : previous) GameScene.updateMap(cell);
                for (int cell : level.traps.keyArray()) GameScene.updateMap(cell);
            }
        }

        if (scene != null) {
            for (Map.Entry<Integer, Saved<Mob>> entry : mobs.entrySet()) {
                Mob old = entry.getValue().object;
                Saved<Mob> replacement = nextMobs.get(entry.getKey());
                if (old.sprite == null || replacement != null && replacement.object == old) continue;
                Mob incoming = replacement == null ? null : replacement.object;
                if (incoming != null && incoming.getClass() == old.getClass()
                        && incoming.spriteClass == old.spriteClass) {
                    CharSprite sprite = old.sprite;
                    if (!entry.getValue().sameBuffs(replacement)) for (Buff buff : old.buffs()) buff.fx(false);
                    ((SpritePresentation) sprite).spdBridge$roomRelink(incoming, old.pos == incoming.pos);
                    if (entry.getValue().spritePhase != replacement.spritePhase) {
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
            for (Saved<Mob> saved : nextMobs.values()) {
                Mob mob = saved.object;
                if (mob.sprite == null) scene.addMob(mob);
            }
        }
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

    private void applyHeaps(Map<Integer, Saved<Heap>> next, NativePlay.SceneAccess scene) {
        level.heaps.clear();
        for (Saved<Heap> saved : next.values()) {
            if (!saved.object.isEmpty()) level.heaps.put(saved.object.pos, saved.object);
        }
        if (scene != null) {
            for (Map.Entry<Integer, Saved<Heap>> entry : heaps.entrySet()) {
                Heap old = entry.getValue().object;
                Saved<Heap> replacement = next.get(entry.getKey());
                if (old.sprite == null || replacement != null && replacement.object == old) continue;
                if (replacement != null && !replacement.object.isEmpty()) {
                    replacement.object.sprite = old.sprite;
                    old.sprite = null;
                    replacement.object.sprite.link(replacement.object);
                } else {
                    remove(old.sprite);
                }
            }
            for (Heap heap : level.heaps.valueList()) if (heap.sprite == null) scene.addHeap(heap);
        }
        heaps = next;
    }

    private static <T extends Bundlable> void revealFeatures(SparseArray<T> layer, JSONArray records, BitSet cells,
            Class<T> type) throws JSONException, IOException {
        for (int cell = cells.nextSetBit(0); cell >= 0; cell = cells.nextSetBit(cell + 1)) {
            if (layer.get(cell) != null) {
                layer.remove(cell);
                GameScene.updateMap(cell);
            }
        }
        for (int i = 0; i < records.length(); i++) {
            JSONObject record = records.getJSONObject(i);
            int cell = record.getInt("pos");
            if (cells.get(cell)) {
                layer.put(cell, load(record, type));
                GameScene.updateMap(cell);
            }
        }
    }

    private boolean stageBlobs(List<BlobData> reveal, BitSet cells, boolean[] fov, NativePlay.SceneAccess scene)
            throws IOException {
        if (reveal.isEmpty() && level.blobs.values().isEmpty()) return false;
        Map<Object, BlobData> next = new LinkedHashMap<>();
        boolean changed = false;
        for (Blob blob : level.blobs.values()) {
            RegisteredBlob.RoomArt art = blob instanceof RegisteredBlob ? ((RegisteredBlob) blob).roomArt() : null;
            BlobData data = new BlobData(blob.getClass(), art, fov.length);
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
                BlobData data = next.computeIfAbsent(blob.key(), key -> new BlobData(blob.type, blob.art, fov.length));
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
            } else if (blob == null) blob = Reflection.newInstance(record.type);
            if (blob == null) throw invalid("could not create native blob");
            blob.cur = record.density;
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
        Set<Integer> retained = new HashSet<>();
        for (AllyData data : allyData) {
            retained.add(data.id);
            Ally ally = allies.get(data.id);
            // Keep the same sprite if this ally was introduced during motion playback.
            if (ally == null || ally.hero.heroClass != data.heroClass || ally.tier != data.tier
                    || !Objects.equals(ally.sheet, data.sheet)) {
                if (ally != null) remove(ally.sprite);
                ally = addAlly(data, data.pos, data.hp, scene);
            }
            if (ally.hero.pos != data.pos) {
                ally.sprite.turnTo(ally.hero.pos, data.pos);
                ally.hero.pos = data.pos;
                ally.sprite.place(data.pos);
            }
            RoomVisuals.applyBuffStates(ally.sprite, ally.spriteStates, data.spriteStates);
            ally.spriteStates = data.spriteStates;
            if (ally.hero.HP > 0 && data.hp <= 0) ally.sprite.die();
            ally.hero.HP = data.hp;
            ally.hero.HT = data.ht;
        }
        for (Iterator<Map.Entry<Integer, Ally>> it = allies.entrySet().iterator(); it.hasNext();) {
            Map.Entry<Integer, Ally> entry = it.next();
            if (!retained.contains(entry.getKey())) {
                remove(entry.getValue().sprite);
                it.remove();
            }
        }
    }

    private static boolean changedRecords(JSONObject old, JSONObject next, String key) {
        return old == null || !old.optJSONArray(key).toString().equals(next.optJSONArray(key).toString());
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

    private static <T extends Bundlable> T load(JSONObject record, Class<T> type) throws JSONException, IOException {
        JSONObject wrapper = new JSONObject();
        wrapper.put("entry", record);
        Bundlable restored = MirrorBundles.wrap(wrapper).get("entry");
        if (!type.isInstance(restored)) throw invalid("missing restored " + type.getSimpleName());
        return type.cast(restored);
    }

    private static <T extends Bundlable> Map<Integer, Saved<T>> records(JSONArray records, String key, Class<T> type,
            Map<Integer, Saved<T>> old) throws JSONException, IOException {
        Map<Integer, Saved<T>> next = new LinkedHashMap<>();
        for (int i = 0; i < records.length(); i++) {
            JSONObject record = records.getJSONObject(i);
            int id = record.getInt(key);
            Saved<T> saved = old.get(id);
            next.put(id, saved != null && saved.matches(record) ? saved : new Saved<>(record, load(record, type)));
        }
        return next;
    }

    private static boolean equalLayers(JSONObject old, JSONObject next) {
        for (String key : TILE_LAYERS) {
            if (!old.optJSONArray(key).toString().equals(next.optJSONArray(key).toString())) return false;
        }
        return true;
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
        final String key, buffs;
        final float spritePhase;
        final T object;
        Saved(JSONObject data, T object) {
            key = data.toString();
            buffs = object instanceof Mob ? data.optString("buffs") : null;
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
        boolean sameBuffs(Saved<T> next) { return Objects.equals(buffs, next.buffs); }
        boolean matches(JSONObject data) { return key.equals(data.toString()); }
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

    private static final class MapData {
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
        final int[] terrain, vaultLocks;
        final boolean[] fov, visited, mapped;

        MapData(JSONObject raw) throws IOException {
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
            JSONArray tiles = array(raw, "map", cells, cells);
            terrain = new int[cells];
            fov = booleans(raw, "fov", cells);
            visited = booleans(raw, "visited", cells);
            mapped = booleans(raw, "mapped", cells);
            for (int i = 0; i < cells; i++) {
                int tile = integer(tiles.opt(i), 0, MirrorTerrain.UNKNOWN, "terrain");
                if (tile != MirrorTerrain.UNKNOWN && (tile > Terrain.CUSTOM_DECO_WTR
                        || !fov[i] && !visited[i] && !mapped[i]) || tile == MirrorTerrain.UNKNOWN && fov[i]) {
                    throw invalid("terrain outside map knowledge");
                }
                terrain[i] = tile;
            }
            if (!raw.has("vaultLocks")) {
                vaultLocks = NO_VAULT_LOCKS;
            } else {
                if (!locked || !type.equals(VaultLevel.class.getName())) throw invalid("vault locks outside a sealed vault");
                JSONArray locks = array(raw, "vaultLocks", 2, 3);
                vaultLocks = new int[locks.length()];
                vaultLocks[0] = integer(locks.opt(0), 0, 2, "vault lock style");
                for (int i = 1; i < vaultLocks.length; i++) {
                    int cell = integer(locks.opt(i), 0, cells - 1, "vault lock cell");
                    if (!fov[cell] || terrain[cell] != Terrain.LOCKED_DOOR || i > 1 && cell == vaultLocks[1]) {
                        throw invalid("hidden, duplicate or unsealed vault lock");
                    }
                    vaultLocks[i] = cell;
                }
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
        final JSONObject raw;
        final int gold, energy, actor, actionBuff;
        final boolean ghostQuestCompleted, resting;
        final String sheet, portrait;
        final List<JSONObject> items = new ArrayList<>();
        int[] ids;
        HeroData(JSONObject raw, JSONObject hero) throws IOException {
            this.raw = raw;
            gold = integer(raw, "gold", 0, Integer.MAX_VALUE);
            energy = integer(raw, "energy", 0, Integer.MAX_VALUE);
            actor = integer(hero, "id", 1, Integer.MAX_VALUE);
            actionBuff = integer(raw, "actionBuff", 0, Integer.MAX_VALUE);
            ghostQuestCompleted = bool(raw.opt("ghostQuestCompleted"), "ghost quest completion");
            resting = bool(raw.opt("resting"), "hero resting");
            String owner = archetype(hero);
            sheet = heroArt(raw, HeroArchetypes.ROOM_SHEET, owner);
            portrait = heroArt(raw, HeroArchetypes.ROOM_AVATAR, owner);
        }
    }

    private static final class BlobData {
        final Class<? extends Blob> type;
        final RegisteredBlob.RoomArt art;
        final int[] density;
        int volume;

        BlobData(Class<? extends Blob> type, RegisteredBlob.RoomArt art, int cells) {
            this.type = type;
            this.art = art;
            density = new int[cells];
        }

        Object key() { return art == null ? type : art.id; }
    }

    private static final class RevealData {
        final BitSet cells = new BitSet();
        final Set<Integer> actorIds = new HashSet<>();
        final List<BlobData> blobs = new ArrayList<>();
        JSONArray mobs, heaps, plants, traps;
        int actor, from, to;

        boolean matches(RoomEffects.Event cue) { return actor == cue.actor && from == cue.from && to == cue.to; }
    }

    private static final class EntityData {
        final JSONObject raw;
        final JSONArray mobs, heaps;
        final Set<Integer> actorIds = new HashSet<>();
        final List<AllyData> allies = new ArrayList<>();
        final List<BlobData> blobs = new ArrayList<>();
        final int bossId;
        final boolean bossBleeding;
        RevealData reveal;
        EntityData(JSONObject raw, int cells) throws IOException {
            this.raw = raw;
            mobs = array(raw, "mobs", 0, Math.min(MAX_MOBS, cells));
            heaps = array(raw, "heaps", 0, cells);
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
        private final IdentityHashMap<JSONObject, Class<?>> types = new IdentityHashMap<>();
        private final IdentityHashMap<JSONObject, Map<String, Class<?>>> references = new IdentityHashMap<>();
        private int nodes;
        Check(MapData map) { this.map = map; }
        MirrorBundles scope() { return new MirrorBundles(types, references); }

        void map() throws IOException {
            tree(map.raw, 0);
            JSONArray transitions = array(map.raw, "transitions", 0, 32);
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
                if (!knownRectangle(left, top, right + 1, bottom + 1)) throw invalid("hidden transition bounds");
                integer(data, "dest_depth", 0, FloorSpec.MAX_DEPTH);
                integer(data, "dest_branch", 0, FloorSpec.MAX_BRANCH);
                enumValue(data, "type", LevelTransition.Type.class);
                if (data.has("dest_type")) enumValue(data, "dest_type", LevelTransition.Type.class);
            }
            for (String key : TILE_LAYERS) each(array(map.raw, key, 0, 128), CustomTilemap.class, data -> {
                int x = integer(data, "tileX", -map.width, map.width - 1);
                int y = integer(data, "tileY", -map.height, map.height - 1);
                int w = integer(data, "tileW", 1, map.width + 4);
                int h = integer(data, "tileH", 1, map.height + 4);
                if (w * h > MAX_CELLS || x + w <= 0 || y + h <= 0) throw invalid("custom tile bounds");
                if (!knownRectangle(x, y, x + w, y + h)) throw invalid("hidden custom tiles");
                if (types.get(data).getEnclosingClass() == CityBossLevel.class
                        && (x != 0 || y != 0 || w != map.width || h != map.height || h < 22)) {
                    throw invalid("city boss tile bounds");
                }
                if (data.has("overrides_keys") || data.has("overrides_values")) {
                    JSONArray keys = array(data, "overrides_keys", 0, w * h);
                    JSONArray values = array(data, "overrides_values", keys.length(), keys.length());
                    for (int i = 0; i < keys.length(); i++) {
                        integer(keys.opt(i), 0, w * h - 1, "custom override cell");
                        integer(values.opt(i), -1, 79, "custom override tile");
                    }
                }
            });
        }

        private boolean knownRectangle(int left, int top, int right, int bottom) {
            for (int y = Math.max(0, top); y < Math.min(map.height, bottom); y++) {
                for (int x = Math.max(0, left); x < Math.min(map.width, right); x++) {
                    if (map.terrain[x + y * map.width] == MirrorTerrain.UNKNOWN) return false;
                }
            }
            return true;
        }

        HeroData hero(JSONObject raw) throws IOException {
            tree(raw, 0);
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
            for (int i = 0; i < EQUIPMENT.length; i++) {
                String key = EQUIPMENT[i];
                if (data.has(key)) {
                    JSONObject equipped = object(data.opt(key), key);
                    type(equipped, EQUIPMENT_TYPES[i]);
                    result.items.add(equipped);
                }
            }
            inventoryRecords(array(data, "inventory", 0, MAX_ITEMS), result.items);
            JSONArray ids = array(raw, "itemIds", result.items.size(), result.items.size());
            result.ids = new int[ids.length()];
            Set<Integer> unique = new HashSet<>();
            boolean[] usedSlots = booleans(raw, "placements", QuickSlot.SIZE);
            int placeholders = 0;
            for (boolean used : usedSlots) if (used) placeholders++;
            each(array(raw, "placeholders", placeholders, placeholders), Item.class, entry -> {
                integer(entry, "quantity", 0, 0);
            });
            each(array(raw, "records", 0, 1024), Notes.Record.class, ignored -> {});
            integer(raw, "next_custom_id", 0, Integer.MAX_VALUE);
            for (int i = 0; i < ids.length(); i++) {
                result.ids[i] = integer(ids.opt(i), 1, Integer.MAX_VALUE, "item ID");
                if (!unique.add(result.ids[i])) throw invalid("duplicate item ID");
                JSONObject record = result.items.get(i);
                type(record, Item.class);
                integer(record, "quantity", 1, MAX_COUNTER);
                if (record.has("quickslotpos")) {
                    int slot = integer(record, "quickslotpos", 0, QuickSlot.SIZE - 1);
                    if (usedSlots[slot]) throw invalid("duplicate quickslot binding");
                    usedSlots[slot] = true;
                }
            }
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
            return result;
        }

        EntityData entities(JSONObject raw) throws IOException {
            tree(raw, 0);
            EntityData result = new EntityData(raw, map.cells);
            mobs(result.mobs, result.actorIds, cell -> map.fov[cell]);
            if (result.bossId != 0 && !result.actorIds.contains(result.bossId)) throw invalid("boss outside visibility");
            java.util.function.IntPredicate seen = cell -> map.terrain[cell] != MirrorTerrain.UNKNOWN
                    && (map.visited[cell] || map.fov[cell]);
            staticEntities(raw, result.heaps, seen);
            positions(array(raw, "targeted_cells", 0, Math.min(1024, map.cells)), TargetedCell.class,
                    cell -> map.fov[cell], data -> finite(data.opt("time"), "time"));
            blobs(raw, result.blobs, result.actorIds, cell -> map.fov[cell]);
            if (raw.has("reveal")) result.reveal = reveal(object(raw.opt("reveal"), "motion reveal"));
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
                if (!map.fov[ally.pos]) throw invalid("ally outside visibility");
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
            result.heaps = array(raw, "heaps", 0, map.cells);
            result.plants = array(raw, "plants", 0, Math.min(1024, map.cells));
            result.traps = array(raw, "traps", 0, Math.min(1024, map.cells));
            mobs(result.mobs, result.actorIds, result.cells::get);
            staticEntities(raw, result.heaps, result.cells::get);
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

        private void staticEntities(JSONObject raw, JSONArray heaps, java.util.function.IntPredicate allowed) throws IOException {
            positions(heaps, Heap.class, allowed, data -> {
                enumValue(data, "type", Heap.Type.class);
                if (!bool(data.opt("seen"), "heap visibility")) throw invalid("unseen heap");
                each(array(data, "items", 1, MAX_ITEMS), Item.class, ignored -> {});
            });
            positions(array(raw, "plants", 0, Math.min(1024, map.cells)), Plant.class, allowed, data -> {
                if (types.get(data) == RegisteredPlant.class) featureArt(data, 15);
            });
            positions(array(raw, "traps", 0, Math.min(1024, map.cells)), Trap.class, allowed, data -> {
                if (!bool(data.opt("visible"), "trap visibility")) throw invalid("hidden trap");
                bool(data.opt("active"), "trap state");
                if (types.get(data) == RegisteredTrap.class) {
                    featureArt(data, 8);
                    integer(data, MirrorMapArt.SHAPE, 0, 6);
                }
            });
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
                BlobData blob = new BlobData(type, art, map.cells);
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

        void seat(HeroData self, EntityData actors) throws IOException {
            if (self != null && actors != null && (actors.actorIds.contains(self.actor)
                    || actors.reveal != null && actors.reveal.actorIds.contains(self.actor))) throw invalid("duplicate seat actor ID");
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

        private void tree(Object value, int depth) throws IOException {
            if (++nodes > MAX_NODES || depth > MAX_DEPTH) throw invalid("snapshot structure is too large");
            if (value instanceof JSONObject) {
                JSONObject data = (JSONObject) value;
                if (data.length() > 512) throw invalid("unsupported native record");
                Class<?> owner = null;
                if (data.has(ContentBundles.ID) || data.has(ContentBundles.KIND)) {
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
                for (Iterator<String> it = data.keys(); it.hasNext();) {
                    String key = it.next();
                    if (key.length() > 160) throw invalid("record key too long");
                    Object child = data.opt(key);
                    if (owner == SentryRoom.Sentry.class && key.equals("room")) continue; // Validated as a leaf above.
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
                        continue;
                    }
                    if (owner != null && !key.equals(TYPE)) reference(data, owner, key, child);
                    tree(child, depth + 1);
                }
                if (owner != null) {
                    if (Item.class.isAssignableFrom(owner) || owner == Hero.class) {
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
                    if (Weapon.class.isAssignableFrom(owner) && data.has("enchantment")) {
                        type(object(data.opt("enchantment"), "weapon enchantment"), Weapon.Enchantment.class);
                    }
                    if (DriedRose.class.isAssignableFrom(owner)) {
                        if (data.has("weapon")) type(object(data.opt("weapon"), "ghost weapon"), MeleeWeapon.class);
                        if (data.has("armor")) type(object(data.opt("armor"), "ghost armor"), Armor.class);
                    }
                }
            } else if (value instanceof JSONArray) {
                JSONArray array = (JSONArray) value;
                if (array.length() > MAX_CELLS) throw invalid("array too long");
                for (int i = 0; i < array.length(); i++) tree(array.opt(i), depth + 1);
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

    private static JSONObject json(byte[] bytes) throws IOException, JSONException {
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        // The platform JSON parser recurses. Bound nesting before giving it remote text.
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
