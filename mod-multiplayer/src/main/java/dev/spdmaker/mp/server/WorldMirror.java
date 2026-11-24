package dev.spdmaker.mp.server;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Ghost;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.quest.vault.VaultBossElemental;
import com.shatteredpixel.shatteredpixeldungeon.effects.TargetedCell;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.VaultLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.quest.vault.VaultFinalRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.Trap;
import com.shatteredpixel.shatteredpixeldungeon.plants.Plant;
import com.shatteredpixel.shatteredpixeldungeon.tiles.CustomTilemap;
import com.watabou.noosa.Game;
import com.watabou.utils.Bundlable;
import com.watabou.utils.Bundle;
import dev.spdmaker.bridge.BundlePayload;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.MirrorTerrain;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.bridge.MirrorBundles;
import dev.spdmaker.bridge.ContentBundles;
import dev.spdmaker.bridge.RegisteredBlob;
import dev.spdmaker.bridge.MirrorMapArt;
import dev.spdmaker.bridge.RegisteredLevel;
import dev.spdmaker.bridge.RoomActionIndicator;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.bridge.RoomMusic;
import dev.spdmaker.bridge.RoomVisuals;
import dev.spdmaker.mp.protocol.Wire;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.GZIPOutputStream;

/** Creates per-viewer native save sections while the source floor and seat are mounted. */
final class WorldMirror {
    static final int MAP = 1, ENTITIES = 2, HERO = 3;

    private final String[] sections;
    private byte[] effects;
    final int depth, branch;

    private WorldMirror(String[] sections, byte[] effects) {
        depth = Dungeon.depth;
        branch = Dungeon.branch;
        this.sections = sections;
        this.effects = effects;
    }

    /** Detached records: unseen authority objects must never mutate a seat's memory. */
    static final class Statics {
        private final Map<Integer, JSONObject> heaps = new TreeMap<>();
        private final Map<Integer, JSONObject> plants = new TreeMap<>();
        private final Map<Integer, JSONObject> traps = new TreeMap<>();
        private boolean[] publishedSight;
        private final Map<Integer, Integer> positions = new HashMap<>();
        private Reveal reveal;

        void observe(DungeonWorld.Player player, Level level) {
            MirrorBundles.capture(() -> {
                observeCaptured(player, level);
                return null;
            });
        }

        private void observeCaptured(DungeonWorld.Player player, Level level) {
            boolean[] visible = player.fov();
            heaps.keySet().removeIf(cell -> visible[cell]);
            plants.keySet().removeIf(cell -> visible[cell]);
            traps.keySet().removeIf(cell -> visible[cell]);
            for (Heap heap : level.heaps.valueList()) {
                if (shown(heap.pos, visible) && !heap.hidden && !heap.isEmpty()) {
                    JSONObject record = record(visibleHeap(heap));
                    put(record, "seen", true); // This seat observed it, regardless of vanilla's global heap flag.
                    heaps.put(heap.pos, record);
                }
            }
            for (Plant plant : level.plants.valueList()) {
                if (shown(plant.pos, visible)) plants.put(plant.pos, record(plant));
            }
            for (Trap trap : level.traps.valueList()) {
                if (trap.visible && shown(trap.pos, visible)) traps.put(trap.pos, record(trap));
            }
            int actor = 0, from = 0, to = 0;
            for (DungeonWorld.Player member : player.floor.members) {
                if (!member.alive()) continue;
                int id = member.hero.id(), pos = member.hero.pos;
                Integer before = positions.put(id, pos);
                if (before != null && before != pos && (actor == 0 || member == player)) {
                    actor = id;
                    from = before;
                    to = pos;
                }
            }
            if (reveal == null && publishedSight != null && actor != 0) {
                boolean[] newSight = new boolean[visible.length];
                boolean expanded = false;
                for (int i = 0; i < visible.length; i++) expanded |= newSight[i] = visible[i] && !publishedSight[i];
                if (expanded) {
                    Bundle step = new Bundle();
                    writeMobs(step, visibleMobs(level, newSight));
                    writeStatics(payload(step), newSight);
                    writeBlobs(step, level, newSight);
                    reveal = new Reveal(newSight, payload(step), actor, from, to);
                }
            }
        }

        private void writeStatics(JSONObject data, boolean[] visible) {
            put(data, "heaps", records(heaps, visible));
            put(data, "plants", records(plants, visible));
            put(data, "traps", records(traps, visible));
        }

        private void publish(DungeonWorld.Player player, Bundle entities, byte[] effects) {
            if (effects != null && reveal != null && reveal.playable(effects)) reveal.write(payload(entities), player.fov());
            reveal = null;
            if (publishedSight == null) publishedSight = new boolean[player.fov().length];
            System.arraycopy(player.fov(), 0, publishedSight, 0, publishedSight.length);
        }
    }

    private static final class Reveal {
        private final boolean[] sight;
        private final JSONObject records;
        private final int actor, from, to;

        Reveal(boolean[] sight, JSONObject records, int actor, int from, int to) {
            this.sight = sight;
            this.records = records;
            this.actor = actor;
            this.from = from;
            this.to = to;
        }

        boolean playable(byte[] effects) {
            try {
                for (RoomEffects.Event event : RoomEffects.decode(effects, sight.length)) {
                    if (RoomEffects.motion(event.kind) && event.actor == actor && event.from == from && event.to == to) return true;
                }
                return false;
            } catch (IOException failure) {
                throw new IllegalStateException("Could not find the mirror's motion cue", failure);
            }
        }

        void write(JSONObject entities, boolean[] finalSight) {
            JSONArray cells = new JSONArray();
            for (int i = 0; i < sight.length; i++) {
                sight[i] &= finalSight[i];
                if (sight[i]) cells.put(i);
            }
            if (cells.length() == 0) return;
            JSONObject step = new JSONObject();
            put(step, "actor", actor);
            put(step, "from", from);
            put(step, "to", to);
            put(step, "cells", cells);
            for (String key : List.of("mobs", "heaps", "plants", "traps")) {
                JSONArray entries = new JSONArray();
                JSONArray from = records.optJSONArray(key);
                for (int i = 0; i < from.length(); i++) {
                    JSONObject entry = from.optJSONObject(i);
                    if (sight[entry.optInt("pos")]) entries.put(entry);
                }
                put(step, key, entries);
            }
            JSONArray blobs = new JSONArray();
            JSONArray from = records.optJSONArray("blobs");
            for (int i = 0; i < from.length(); i++) {
                JSONObject blob = from.optJSONObject(i);
                int start = blob.optInt("start");
                JSONArray old = blob.optJSONArray("cur");
                int[] density = new int[sight.length];
                for (int j = 0; j < old.length(); j++) {
                    if (sight[start + j]) density[start + j] = old.optInt(j);
                }
                Bundle cropped = blobRecord((String) blob.opt("__className"), blob.optInt("id"), density, sight);
                if (cropped != null) {
                    JSONObject clipped = payload(cropped);
                    if (blob.has(ContentBundles.ID)) {
                        for (String key : List.of(ContentBundles.ID, ContentBundles.KIND, ContentBundles.ROOM_NAME,
                                ContentBundles.ROOM_DESCRIPTION, RegisteredBlob.ROOM_COLOR, RegisteredBlob.ROOM_STYLE)) {
                            put(clipped, key, blob.opt(key));
                        }
                    }
                    blobs.put(clipped);
                }
            }
            put(step, "blobs", blobs);
            put(entities, "reveal", step);
        }
    }

    private static <T> JSONArray records(Map<Integer, T> source, boolean[] visible) {
        JSONArray result = new JSONArray();
        source.forEach((cell, entry) -> { if (visible == null || visible[cell]) result.put(entry); });
        return result;
    }

    private static JSONObject record(Bundlable object) {
        Bundle wrapper = new Bundle();
        wrapper.put("record", object);
        return payload(wrapper).optJSONObject("record");
    }

    private static void put(JSONObject target, String key, Object value) {
        try { target.put(key, value); }
        catch (JSONException e) { throw new IllegalStateException("Could not store mirror " + key, e); }
    }

    static WorldMirror capture(DungeonWorld.Player player, Iterable<DungeonWorld.Player> members, byte[] remembered,
                               Statics statics) {
        return MirrorBundles.capture(() -> captureVisible(player, members, remembered, statics));
    }

    private static WorldMirror captureVisible(DungeonWorld.Player player, Iterable<DungeonWorld.Player> members,
                                              byte[] remembered, Statics statics) {
        Level level = Dungeon.level;
        statics.observeCaptured(player, level);
        boolean[] visible = player.fov();
        boolean[] visited = player.visited();
        boolean[] mapped = player.mapped();
        int[] terrain = new int[level.length()];
        for (int cell = 0; cell < terrain.length; cell++) {
            terrain[cell] = visible[cell] ? revealedTerrain(level.map[cell])
                    : visited[cell] || mapped[cell] ? Byte.toUnsignedInt(remembered[cell]) : MirrorTerrain.UNKNOWN;
        }

        Bundle map = new Bundle();
        map.put("levelClass", level.getClass().getName());
        if (level instanceof RegisteredLevel) {
            RegisteredLevel registered = (RegisteredLevel) level;
            map.put(MirrorMapArt.THEME, registered.roomTheme());
            map.put(MirrorMapArt.TILES, registered.roomTiles());
            map.put(MirrorMapArt.WATER, registered.roomWater());
        }
        map.put("version", Game.versionCode);
        map.put("width", level.width());
        map.put("height", level.height());
        map.put("map", terrain);
        map.put("visited", visited);
        map.put("mapped", mapped);
        map.put("fov", visible);
        map.put("locked", level.locked);
        map.put("feeling", level.feeling);
        map.put("viewDistance", level.viewDistance);
        map.put("varianceSeed", player.floor.cosmeticSeed);
        map.put("music", RoomMusic.capture(level));

        List<LevelTransition> transitions = new ArrayList<>();
        for (LevelTransition transition : level.transitions) {
            // A transition inside fog is map topology. Only advertise an explored stair.
            int cell = transition.cell();
            if (!known(cell, terrain) || terrain[cell] == Terrain.WALL || terrain[cell] == Terrain.WALL_DECO) continue;
            boolean boundsKnown = rectangleKnown(transition.left, transition.top, transition.right + 1,
                    transition.bottom + 1, level, terrain);
            if (transition.getClass() == LevelTransition.class && boundsKnown) {
                transitions.add(transition);
            } else {
                LevelTransition copy = new LevelTransition(level, cell, transition.type, transition.destDepth,
                        transition.destBranch, transition.destType);
                if (boundsKnown) copy.set(transition);
                transitions.add(copy);
            }
        }
        map.put("transitions", transitions);
        map.put("customTiles", revealedTiles(level.customTiles, level, terrain));
        map.put("customTerrain", revealedTiles(level.customTerrain, level, terrain));
        map.put("customWalls", revealedTiles(level.customWalls, level, terrain));
        writeVaultLocks(map, level, terrain, visible);

        Bundle entities = new Bundle();
        List<Mob> mobs = visibleMobs(level, visible);
        writeMobs(entities, mobs);
        Mob boss = Authority.assignedBoss();
        int bossId = boss != null && mobs.contains(boss) ? boss.id() : 0;
        entities.put("bossId", bossId);
        entities.put("bossBleeding", bossId != 0 && Authority.bossBleeding());
        statics.writeStatics(payload(entities), null);
        List<TargetedCell> targets = new ArrayList<>();
        for (TargetedCell target : TargetedCell.cells.valueList()) {
            if (shown(target.pos, visible)) targets.add(target);
        }
        entities.put("targeted_cells", targets);
        writeBlobs(entities, level, visible);

        // A teammate's complete Hero bundle would also send their inventory. Only expose
        // the fields HeroSprite and the team overlay need, separately from the own hero.
        for (DungeonWorld.Player other : members) {
            if (other == player || !other.alive() || !shown(other.hero.pos, visible)) continue;
            Bundle ally = new Bundle();
            ally.put("pos", other.hero.pos);
            ally.put("actorId", other.hero.id());
            HeroArchetypes.storeClass(ally, "class", other.hero.heroClass, null);
            HeroArchetypes.storeRoomArt(ally, other.hero);
            ally.put("armorTier", other.hero.tier());
            ally.put("hp", other.hero.HP);
            ally.put("ht", other.hero.HT);
            ally.put("spriteStates", RoomVisuals.buffStates(other.hero));
            ally.put("name", other.seat.name);
            entities.put("ally" + other.seat.id, ally);
        }

        Bundle self = new Bundle();
        self.put("hero", player.hero);
        HeroArchetypes.storeRoomArt(self, player.hero);
        self.put("resting", player.hero.resting);
        self.put("arrival", player.arrival);
        self.put("actionBuff", RoomActionIndicator.offeredBuffId());
        self.put("gold", Dungeon.gold);
        self.put("energy", Dungeon.energy);
        self.put("ghostQuestCompleted", Ghost.Quest.completed());
        Dungeon.quickslot.storePlaceholders(self);
        Notes.storeInBundle(self);
        Potion.save(self);
        Ring.save(self);
        Scroll.save(self);
        ArrayList<Integer> ids = new ArrayList<>();
        for (Item item : player.hero.belongings) ids.add(player.ids.computeIfAbsent(item, ignored -> player.nextItem++));
        self.put("itemIds", ids.stream().mapToInt(Integer::intValue).toArray());
        RoomEffects room = Authority.effects();
        byte[] effects = room == null ? null : room.drain(player);
        statics.publish(player, entities, effects);
        return new WorldMirror(new String[]{map.toString(), entities.toString(), self.toString()}, effects);
    }

    Wire.Mirror packet(WorldMirror previous, int sequence, int baseRevision) throws IOException {
        boolean reset = previous == null || previous.depth != depth || previous.branch != branch;
        List<Wire.MirrorSegment> replacements = new ArrayList<>();
        for (int i = 0; i < sections.length; i++) {
            if (!reset && sections[i].equals(previous.sections[i])) continue;
            replacements.add(segment(i + 1, sections[i].getBytes(StandardCharsets.UTF_8)));
        }
        if (!reset && effects != null) {
            Wire.MirrorSegment event = segment(RoomEffects.SEGMENT, effects);
            int compressed = event.data.length, plain = event.uncompressedLength;
            for (Wire.MirrorSegment section : replacements) {
                compressed += section.data.length;
                plain += section.uncompressedLength;
            }
            if (compressed <= Wire.MAX_MIRROR_COMPRESSED_BYTES && plain <= Wire.MAX_MIRROR_UNCOMPRESSED_BYTES) replacements.add(event);
        }
        effects = null;
        return replacements.isEmpty() ? null : new Wire.Mirror(sequence, reset ? 0 : baseRevision, depth, branch, replacements);
    }

    private static Wire.MirrorSegment segment(int id, byte[] plain) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try (GZIPOutputStream zipped = new GZIPOutputStream(data)) { zipped.write(plain); }
        return new Wire.MirrorSegment(id, plain.length, data.toByteArray());
    }

    private static boolean shown(int cell, boolean[] visible) {
        return cell >= 0 && cell < visible.length && visible[cell];
    }

    private static boolean known(int cell, int[] terrain) {
        return cell >= 0 && cell < terrain.length && terrain[cell] != MirrorTerrain.UNKNOWN;
    }

    private static int revealedTerrain(int terrain) {
        if (terrain == Terrain.SECRET_DOOR) return Terrain.WALL;
        if (terrain == Terrain.SECRET_TRAP) return Terrain.EMPTY;
        return terrain;
    }

    private static List<Mob> visibleMobs(Level level, boolean[] visible) {
        List<Mob> mobs = new ArrayList<>();
        for (Mob mob : level.mobs) {
            if (shown(mob.pos, visible) && mob.isAlive() && mob.invisible <= 0
                    && !RoomVisuals.hiddenMimic(mob)) mobs.add(mob);
        }
        mobs.sort(Comparator.comparingInt(Mob::id));
        return mobs;
    }

    private static void writeMobs(Bundle entities, List<Mob> mobs) {
        entities.put("mobs", mobs);
        JSONArray mobData = payload(entities).optJSONArray("mobs");
        for (int i = 0; i < mobData.length(); i++) {
            JSONObject mob = mobData.optJSONObject(i);
            mob.remove("wander_positions");
            mob.remove("wander_pos_idx");
            mob.remove("enemy_id");
            mob.remove("target");
            // Sentry's room is simulation-only. Release no bounds past the visible sentry itself.
            JSONObject room = mob.optJSONObject("room");
            if (room != null) {
                int pos = mob.optInt("pos"), width = Dungeon.level.width();
                int x = pos % width, y = pos / width;
                put(room, "left", x - 1);
                put(room, "right", x + 1);
                put(room, "top", y - 1);
                put(room, "bottom", y + 1);
            }
        }
    }

    private static void writeVaultLocks(Bundle map, Level level, int[] terrain, boolean[] visible) {
        if (!(level instanceof VaultLevel) || !level.locked) return;
        for (Mob mob : level.mobs) {
            if (!(mob instanceof VaultBossElemental) || !mob.isAlive()) continue;
            VaultBossElemental.ElementalForm form = ((VaultBossElemental) mob).curForm();
            if (form == null) continue;
            int style = form == VaultBossElemental.ElementalForm.SHOCK ? 2
                    : form == VaultBossElemental.ElementalForm.FROST ? 1 : 0;
            int first = -1, second = -1;
            for (CustomTilemap tile : level.customTiles) {
                if (!(tile instanceof VaultFinalRoom.FinalRoomDoor)) continue;
                int cell = tile.tileX + tile.tileY * level.width();
                if (shown(cell, visible) && terrain[cell] == Terrain.LOCKED_DOOR && level.map[cell] == Terrain.LOCKED_DOOR) {
                    if (first < 0) first = cell;
                    else if (cell != first) {
                        second = cell;
                        break;
                    }
                }
            }
            // No boss record, room coordinates, or door outside this seat's FOV are added to the mirror.
            if (first >= 0) map.put("vaultLocks", second >= 0 ? new int[]{style, first, second} : new int[]{style, first});
            break;
        }
    }

    private static Heap visibleHeap(Heap heap) {
        if (heap.type == Heap.Type.HEAP || heap.type == Heap.Type.FOR_SALE) return heap;
        Heap facade = new Heap();
        facade.pos = heap.pos;
        facade.seen = heap.seen;
        facade.type = heap.type;
        // Vanilla draws the container, not its contents; crystal chests reveal only a category.
        Item first = heap.type == Heap.Type.CRYSTAL_CHEST ? heap.peek() : null;
        Item category = first instanceof Artifact ? new Artifact()
                : first instanceof Wand ? new Wand.PlaceHolder() : new Item();
        facade.items.add(category);
        return facade;
    }

    private static List<CustomTilemap> revealedTiles(List<CustomTilemap> tiles, Level level, int[] terrain) {
        List<CustomTilemap> result = new ArrayList<>();
        for (CustomTilemap tile : tiles) {
            if (rectangleKnown(tile.tileX, tile.tileY, tile.tileX + tile.tileW, tile.tileY + tile.tileH,
                    level, terrain)) result.add(tile);
        }
        return result;
    }

    private static boolean rectangleKnown(int left, int top, int right, int bottom, Level level, int[] terrain) {
        left = Math.max(0, left);
        top = Math.max(0, top);
        right = Math.min(level.width(), right);
        bottom = Math.min(level.height(), bottom);
        if (left >= right || top >= bottom) return false;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) if (!known(y * level.width() + x, terrain)) return false;
        }
        return true;
    }

    private static JSONObject payload(Bundle bundle) { return ((BundlePayload) bundle).spdBridge$payload(); }

    private static void writeBlobs(Bundle destination, Level level, boolean[] visible) {
        List<Blob> blobs = new ArrayList<>(level.blobs.values());
        blobs.sort(Comparator.<Blob, String>comparing(blob -> blob.getClass().getName()).thenComparingInt(Blob::id));
        JSONArray data = new JSONArray();
        for (Blob blob : blobs) {
            if (blob.cur == null || blob.cur.length != visible.length) continue;
            Bundle record = blobRecord(blob.getClass().getName(), blob.id(), blob.cur, visible);
            if (record != null) {
                if (blob instanceof RegisteredBlob) ((RegisteredBlob) blob).writeRoomArt(record);
                data.put(payload(record));
            }
        }
        put(payload(destination), "blobs", data);
    }

    private static Bundle blobRecord(String type, int id, int[] density, boolean[] visible) {
        int first = 0;
        while (first < visible.length && (!visible[first] || density[first] <= 0)) first++;
        if (first == visible.length) return null;
        int last = visible.length - 1;
        while (last > first && (!visible[last] || density[last] <= 0)) last--;
        int[] cropped = Arrays.copyOfRange(density, first, last + 1);
        for (int i = 0; i < cropped.length; i++) if (!visible[first + i]) cropped[i] = 0;
        Bundle safe = new Bundle();
        safe.put("__className", type);
        safe.put("id", id);
        safe.put("start", first);
        safe.put("length", visible.length);
        safe.put("cur", cropped);
        return safe;
    }
}
