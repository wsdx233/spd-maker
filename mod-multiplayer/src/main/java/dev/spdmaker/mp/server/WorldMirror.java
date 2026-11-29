package dev.spdmaker.mp.server;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Belongings;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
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
import dev.spdmaker.lua.LuaProxyRuntime;
import dev.spdmaker.mp.protocol.MirrorGrid;
import dev.spdmaker.mp.protocol.MirrorSections;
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
import java.util.zip.Deflater;
import java.util.zip.GZIPOutputStream;

/** Creates per-viewer native save sections while the source floor and seat are mounted. */
final class WorldMirror {
    private static final int[] JSON_SEGMENTS = {MirrorSections.MAP, MirrorSections.ENTITIES, MirrorSections.HERO,
            MirrorSections.INVENTORY, MirrorSections.JOURNAL, MirrorSections.HEAPS, MirrorSections.FEATURES};

    private final String[] sections;
    private final LocalMirror.Text[] measured = new LocalMirror.Text[JSON_SEGMENTS.length];
    private final byte[] grid;
    private byte[] effects;
    final int depth, branch;

    private WorldMirror(String[] sections, byte[] grid, byte[] effects) {
        depth = Dungeon.depth;
        branch = Dungeon.branch;
        this.sections = sections;
        this.grid = grid;
        this.effects = effects;
    }

    /** Detached records: unseen authority objects must never mutate a seat's memory. */
    static final class Statics {
        private final Map<Integer, JSONObject> heaps = new TreeMap<>();
        private final Map<Integer, JSONObject> plants = new TreeMap<>();
        private final Map<Integer, JSONObject> traps = new TreeMap<>();
        private final MirrorRecords.Match match = new MirrorRecords.Match();
        private final MirrorRecords.Section heapSection = new MirrorRecords.Section();
        private final MirrorRecords.Section featureSection = new MirrorRecords.Section();
        private boolean heapsDirty = true, featuresDirty = true;
        private boolean[] publishedSight, revealScratch;
        private final Map<Integer, Integer> positions = new HashMap<>();
        private Reveal reveal;

        // Called before replacing the shared FOV, not at publication: a later actor can
        // change/remove a heap in the dark before the next packet is even requested.
        void leaving(Level level, boolean[] oldSight, boolean[] nextSight) {
            for (int i = 0; i < oldSight.length; i++) {
                if (oldSight[i] && (nextSight == null || !nextSight[i])) {
                    MirrorBundles.capture(() -> {
                        remember(level, oldSight, nextSight, null);
                        return null;
                    });
                    break;
                }
            }
            if (nextSight == null) {
                positions.clear();
                publishedSight = null;
                reveal = null;
            }
        }

        // Update only the selected visible cells, including deletions; keep detached
        // records from all other cells intact. All three stores are sparse on real floors.
        private void remember(Level level, boolean[] sight, boolean[] exclude, boolean[] visited) {
            java.util.function.IntPredicate selected = cell -> shown(cell, sight) && (exclude == null || !exclude[cell]);
            // At publication, retain a static record in the fog only while its cell is
            // still visited, not when native play has forgotten it or only mapped it.
            heapsDirty |= heaps.keySet().removeIf(cell -> {
                if (!selected.test(cell)) return visited != null && !visited[cell];
                Heap heap = level.heaps.get(cell);
                return heap == null || heap.pos != cell;
            });
            featuresDirty |= plants.keySet().removeIf(cell -> {
                if (!selected.test(cell)) return visited != null && !visited[cell];
                Plant plant = level.plants.get(cell);
                return plant == null || plant.pos != cell;
            });
            featuresDirty |= traps.keySet().removeIf(cell -> {
                if (!selected.test(cell)) return visited != null && !visited[cell];
                Trap trap = level.traps.get(cell);
                return trap == null || trap.pos != cell;
            });
            for (Heap heap : level.heaps.values()) {
                if (!selected.test(heap.pos)) continue;
                if (heap.hidden || heap.isEmpty()) {
                    heapsDirty |= heaps.remove(heap.pos) != null;
                } else {
                    JSONObject old = heaps.get(heap.pos);
                    JSONObject next;
                    if (heap.type == Heap.Type.HEAP || heap.type == Heap.Type.FOR_SALE) {
                        next = MirrorRecords.update(match, old, heap, true);
                    } else {
                        // Compare the projection before constructing a facade; private contents never enter it.
                        if (sameContainer(old, heap)) continue;
                        next = MirrorRecords.update(match, old, visibleHeap(heap), true);
                    }
                    if (next != old) {
                        heaps.put(heap.pos, next);
                        heapsDirty = true;
                    }
                }
            }
            for (Plant plant : level.plants.values()) {
                if (selected.test(plant.pos)) featuresDirty |= rememberFeature(plants, plant.pos, plant);
            }
            for (Trap trap : level.traps.values()) {
                if (!selected.test(trap.pos)) continue;
                if (!trap.visible) featuresDirty |= traps.remove(trap.pos) != null;
                else featuresDirty |= rememberFeature(traps, trap.pos, trap);
            }
        }

        private boolean rememberFeature(Map<Integer, JSONObject> entries, int pos, Bundlable feature) {
            JSONObject old = entries.get(pos);
            JSONObject next = MirrorRecords.update(match, old, feature, false);
            if (next == old) return false;
            entries.put(pos, next);
            return true;
        }

        private static boolean sameContainer(JSONObject old, Heap heap) {
            if (old == null || heap.type == null || !heap.type.name().equals(old.opt("type"))) return false;
            JSONArray items = old.optJSONArray("items");
            JSONObject facade = items != null && items.length() == 1 ? items.optJSONObject(0) : null;
            return facade != null && facadeCategory(heap).getName().equals(facade.opt("__className"));
        }

        String heaps() {
            if (heapsDirty) {
                heapSection.update(record("heaps", records(heaps, null)));
                heapsDirty = false;
            }
            return heapSection.text();
        }

        String features() {
            if (featuresDirty) {
                JSONObject data = record("plants", records(plants, null));
                put(data, "traps", records(traps, null));
                featureSection.update(data);
                featuresDirty = false;
            }
            return featureSection.text();
        }

        private static JSONObject record(String key, JSONArray records) {
            JSONObject data = new JSONObject();
            put(data, key, records);
            return data;
        }

        void observe(DungeonWorld.Player player, Level level) {
            MirrorBundles.capture(() -> {
                observe(player, level, false);
                return null;
            });
        }

        private void observe(DungeonWorld.Player player, Level level, boolean rememberedVisible) {
            boolean[] visible = player.fov();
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
                if (revealScratch == null) revealScratch = new boolean[visible.length];
                boolean[] newSight = revealScratch;
                boolean expanded = false;
                for (int i = 0; i < visible.length; i++) expanded |= newSight[i] = visible[i] && !publishedSight[i];
                if (expanded) {
                    if (!rememberedVisible) remember(level, newSight, null, null);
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

        private void publish(DungeonWorld.Player player, Bundle entities, RoomEffects.Batch effects) {
            if (effects != null && reveal != null && effects.hasMotion(reveal.actor, reveal.from, reveal.to)) {
                reveal.write(payload(entities), player.fov());
            }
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
            // Statics will not reuse this scratch while a reveal is pending.
            this.sight = sight;
            this.records = records;
            this.actor = actor;
            this.from = from;
            this.to = to;
        }

        void write(JSONObject entities, boolean[] finalSight) {
            JSONArray cells = new JSONArray();
            for (int i = 0; i < sight.length; i++) {
                if (sight[i] && finalSight[i]) cells.put(i);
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
                    int pos = entry.optInt("pos");
                    if (sight[pos] && finalSight[pos]) entries.put(entry);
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
                    if (sight[start + j] && finalSight[start + j]) density[start + j] = old.optInt(j);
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
                    if (blob.has(LuaProxyRuntime.CLASS_KEY)) {
                        put(clipped, LuaProxyRuntime.CLASS_KEY, blob.opt(LuaProxyRuntime.CLASS_KEY));
                        put(clipped, LuaProxyRuntime.STATE_KEY, blob.opt(LuaProxyRuntime.STATE_KEY));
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

    private static void put(JSONObject target, String key, Object value) {
        try { target.put(key, value); }
        catch (JSONException e) { throw new IllegalStateException("Could not store mirror " + key, e); }
    }

    /** Per-seat, per-floor cache. Compare the redacted projection, not live object identities:
     * a transition may resize, carpet overrides may mutate, and fog may clip either one. */
    static final class Metadata {
        private final MirrorRecords.Section section = new MirrorRecords.Section();

        String capture(Level level, long seed, byte[] grid, boolean[] visible) {
            return section.capture(map -> writeMap(map, level, seed, grid, visible));
        }
    }

    /** Own-seat state survives changing floors; each reset still carries both sections. */
    static final class PlayerSections {
        private final MirrorRecords.Section inventory = new MirrorRecords.Section();
        private final MirrorRecords.Section journal = new MirrorRecords.Section();

        String inventory(Belongings belongings, int[] ids) {
            return inventory.capture(bundle -> {
                bundle.put("itemIds", ids);
                bundle.put("inventory", belongings.backpack.items);
                bundle.put("weapon", belongings.weapon);
                bundle.put("armor", belongings.armor);
                bundle.put("artifact", belongings.artifact);
                bundle.put("misc", belongings.misc);
                bundle.put("ring", belongings.ring);
                bundle.put("second_wep", belongings.secondWep);
                Dungeon.quickslot.storePlaceholders(bundle);
            });
        }

        String journal() {
            return journal.capture(PlayerSections::writeJournal);
        }

        private static void writeJournal(Bundle bundle) {
            bundle.put("ghostQuestCompleted", Ghost.Quest.completed());
            Notes.storeInBundle(bundle);
            Potion.save(bundle);
            Ring.save(bundle);
            Scroll.save(bundle);
        }
    }

    private static void writeMap(Bundle map, Level level, long seed, byte[] grid, boolean[] visible) {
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
        map.put("locked", level.locked);
        map.put("feeling", level.feeling);
        map.put("viewDistance", level.viewDistance);
        map.put("varianceSeed", seed);
        map.put("music", RoomMusic.capture(level));
        List<LevelTransition> transitions = new ArrayList<>();
        for (LevelTransition transition : level.transitions) {
            int cell = transition.cell();
            if (!known(cell, grid)) continue;
            int tile = MirrorGrid.terrain(grid, cell);
            if (tile == Terrain.WALL || tile == Terrain.WALL_DECO) continue;
            boolean boundsKnown = rectangleKnown(transition.left, transition.top, transition.right + 1,
                    transition.bottom + 1, level, grid);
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
        map.put("customTiles", revealedTiles(level.customTiles, level, grid));
        map.put("customTerrain", revealedTiles(level.customTerrain, level, grid));
        map.put("customWalls", revealedTiles(level.customWalls, level, grid));
        int[] locks = vaultLocks(level, grid, visible);
        if (locks != null) map.put("vaultLocks", locks);
    }

    static WorldMirror capture(DungeonWorld.Player player, Iterable<DungeonWorld.Player> members, byte[] remembered,
                               Statics statics, Metadata metadata, int[] itemIds) {
        return MirrorBundles.capture(() -> captureVisible(player, members, remembered, statics, metadata, itemIds));
    }

    private static WorldMirror captureVisible(DungeonWorld.Player player, Iterable<DungeonWorld.Player> members,
                                              byte[] remembered, Statics statics, Metadata metadata, int[] itemIds) {
        Level level = Dungeon.level;
        boolean[] visible = player.fov();
        boolean[] visited = player.visited();
        boolean[] mapped = player.mapped();
        statics.remember(level, visible, null, visited);
        statics.observe(player, level, true);
        byte[] grid = MirrorGrid.create(level.width(), level.height());
        for (int cell = 0; cell < level.length(); cell++) {
            int terrain = visible[cell] ? revealedTerrain(level.map[cell])
                    : visited[cell] || mapped[cell] ? Byte.toUnsignedInt(remembered[cell]) : MirrorTerrain.UNKNOWN;
            MirrorGrid.put(grid, cell, terrain, visited[cell], mapped[cell], visible[cell]);
        }

        String map = metadata.capture(level, player.floor.cosmeticSeed, grid, visible);

        Bundle entities = new Bundle();
        List<Mob> mobs = visibleMobs(level, visible);
        writeMobs(entities, mobs);
        Mob boss = Authority.assignedBoss();
        int bossId = boss != null && mobs.contains(boss) ? boss.id() : 0;
        entities.put("bossId", bossId);
        entities.put("bossBleeding", bossId != 0 && Authority.bossBleeding());
        List<TargetedCell> targets = new ArrayList<>();
        for (TargetedCell target : TargetedCell.cells.valueList()) {
            if (target.time < Actor.now()) TargetedCell.cells.remove(target.pos);
            else if (shown(target.pos, visible)) targets.add(target);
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
        String inventory = player.sections.inventory(player.hero.belongings, itemIds);
        String journal = player.sections.journal();
        RoomEffects room = Authority.effects();
        RoomEffects.Batch effects = room == null ? null : room.drainBatch(player);
        statics.publish(player, entities, effects);
        return new WorldMirror(new String[]{map, entities.toString(), self.toString(), inventory, journal,
                statics.heaps(), statics.features()}, grid, effects == null ? null : effects.encode());
    }

    /** Compare on the owner against the last admitted baseline, never against queued world state. */
    Delta delta(WorldMirror previous, int sequence, int baseRevision) throws IOException {
        boolean reset = previous == null || previous.depth != depth || previous.branch != branch;
        byte[] batch = effects;
        effects = null; // One-shot, even when the recipient later disconnects.
        Object[] replacements = null;
        long plain = 0, retained = grid.length;
        for (int i = 0; i < sections.length; i++) {
            boolean changed = reset || !sections[i].equals(previous.sections[i]);
            LocalMirror.Text text = changed ? new LocalMirror.Text(sections[i]) : previous.measured[i];
            if (text.utf8Bytes == 0) throw new IOException("Empty native room section");
            measured[i] = text;
            retained += text.utf8Bytes;
            if (retained > Wire.MAX_MIRROR_UNCOMPRESSED_BYTES) throw new IOException("Native room state too large");
            if (changed) {
                if (replacements == null) replacements = new Object[MirrorSections.FEATURES];
                replacements[JSON_SEGMENTS[i] - 1] = text;
                plain += text.utf8Bytes;
            } else {
                sections[i] = previous.sections[i];
            }
        }
        if (reset || !Arrays.equals(grid, previous.grid)) {
            if (replacements == null) replacements = new Object[MirrorSections.FEATURES];
            replacements[MirrorGrid.SEGMENT - 1] = grid;
            plain += grid.length;
        }
        if (!reset && batch != null && plain + batch.length <= Wire.MAX_MIRROR_UNCOMPRESSED_BYTES) {
            if (batch.length == 0 || batch.length > RoomEffects.MAX_BYTES) throw new IOException("Invalid room effect section");
            if (replacements == null) replacements = new Object[MirrorSections.FEATURES];
            replacements[RoomEffects.SEGMENT - 1] = batch;
            plain += batch.length;
        }
        return replacements == null ? null : new Delta(sequence, reset ? 0 : baseRevision, depth, branch, replacements, (int) plain);
    }

    /** Pure transport data: no WorldMirror reference, world handles, or mutable game buffers. */
    static final class Delta {
        private final int revision, baseRevision, depth, branch;
        private final Object[] sections;
        final int plainBytes;

        Delta(int revision, int baseRevision, int depth, int branch, Object[] sections, int plainBytes) {
            this.revision = revision;
            this.baseRevision = baseRevision;
            this.depth = depth;
            this.branch = branch;
            this.sections = sections;
            this.plainBytes = plainBytes;
        }

        /** One-shot local-only transfer; the owner retains its original grid for future comparisons. */
        LocalMirror localFrame() {
            int gridIndex = MirrorGrid.SEGMENT - 1;
            if (sections[gridIndex] != null) sections[gridIndex] = ((byte[]) sections[gridIndex]).clone();
            return new LocalMirror(revision, baseRevision, depth, branch, sections);
        }

        Wire.Mirror packet() throws IOException {
            byte[][] bytes = new byte[sections.length][];
            for (int i = 0; i < sections.length; i++) {
                Object section = sections[i];
                bytes[i] = section instanceof LocalMirror.Text
                        ? ((LocalMirror.Text) section).value.getBytes(StandardCharsets.UTF_8) : (byte[]) section;
            }
            Wire.Mirror packet = compress(bytes, Deflater.BEST_SPEED);
            // Dense floors and effect batches that fit before the fast path must still fit.
            return packet == null ? compress(bytes, Deflater.DEFAULT_COMPRESSION) : packet;
        }

        private Wire.Mirror compress(byte[][] bytes, int level) throws IOException {
            List<Wire.MirrorSegment> replacements = new ArrayList<>(bytes.length);
            int compressed = 0, effectIndex = 0;
            for (int i = 0; i < bytes.length; i++) {
                byte[] plain = bytes[i];
                if (plain == null || i + 1 == RoomEffects.SEGMENT) continue;
                Wire.MirrorSegment section = segment(i + 1, plain, level);
                compressed += section.data.length;
                if (compressed > Wire.MAX_MIRROR_COMPRESSED_BYTES) {
                    if (level == Deflater.BEST_SPEED) return null;
                    throw new IOException("Compressed native state too large");
                }
                replacements.add(section);
                if (section.id < RoomEffects.SEGMENT) effectIndex++;
            }
            byte[] batch = bytes[RoomEffects.SEGMENT - 1];
            if (batch != null) {
                Wire.MirrorSegment event = segment(RoomEffects.SEGMENT, batch, level);
                if (compressed + event.data.length <= Wire.MAX_MIRROR_COMPRESSED_BYTES) replacements.add(effectIndex, event);
                else if (level == Deflater.BEST_SPEED) return null;
            }
            // An effect-only delta is bounded by RoomEffects.MAX_BYTES and cannot exhaust the gzip budget.
            if (replacements.isEmpty()) throw new IOException("Empty compressed mirror");
            return new Wire.Mirror(revision, baseRevision, depth, branch, replacements);
        }

        private static Wire.MirrorSegment segment(int id, byte[] plain, int level) throws IOException {
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            try (GZIPOutputStream zipped = new MirrorGzip(data, level)) { zipped.write(plain); }
            return new Wire.MirrorSegment(id, plain.length, data.toByteArray());
        }
    }

    private static final class MirrorGzip extends GZIPOutputStream {
        MirrorGzip(ByteArrayOutputStream data, int compression) throws IOException {
            super(data);
            def.setLevel(compression);
        }
    }

    private static boolean shown(int cell, boolean[] visible) {
        return cell >= 0 && cell < visible.length && visible[cell];
    }

    private static boolean known(int cell, byte[] grid) {
        return cell >= 0 && cell < (grid.length - 4) / 2 && MirrorGrid.terrain(grid, cell) != MirrorTerrain.UNKNOWN;
    }

    static int revealedTerrain(int terrain) {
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

    private static int[] vaultLocks(Level level, byte[] grid, boolean[] visible) {
        if (!(level instanceof VaultLevel) || !level.locked) return null;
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
                if (shown(cell, visible) && MirrorGrid.terrain(grid, cell) == Terrain.LOCKED_DOOR && level.map[cell] == Terrain.LOCKED_DOOR) {
                    if (first < 0) first = cell;
                    else if (cell != first) {
                        second = cell;
                        break;
                    }
                }
            }
            // No boss record, room coordinates, or door outside this seat's FOV are added to the mirror.
            if (first >= 0) return second >= 0 ? new int[]{style, first, second} : new int[]{style, first};
            break;
        }
        return null;
    }

    private static Heap visibleHeap(Heap heap) {
        if (heap.type == Heap.Type.HEAP || heap.type == Heap.Type.FOR_SALE) return heap;
        Heap facade = new Heap();
        facade.pos = heap.pos;
        facade.seen = heap.seen;
        facade.type = heap.type;
        // Vanilla draws the container, not its contents; crystal chests reveal only a category.
        Class<? extends Item> type = facadeCategory(heap);
        Item category = type == Artifact.class ? new Artifact() : type == Wand.PlaceHolder.class ? new Wand.PlaceHolder() : new Item();
        facade.items.add(category);
        return facade;
    }

    private static Class<? extends Item> facadeCategory(Heap heap) {
        Item first = heap.type == Heap.Type.CRYSTAL_CHEST ? heap.peek() : null;
        return first instanceof Artifact ? Artifact.class : first instanceof Wand ? Wand.PlaceHolder.class : Item.class;
    }

    private static List<CustomTilemap> revealedTiles(List<CustomTilemap> tiles, Level level, byte[] grid) {
        if (tiles.isEmpty()) return List.of();
        List<CustomTilemap> result = new ArrayList<>();
        for (CustomTilemap tile : tiles) {
            if (rectangleKnown(tile.tileX, tile.tileY, tile.tileX + tile.tileW, tile.tileY + tile.tileH,
                    level, grid)) result.add(tile);
        }
        return result;
    }

    private static boolean rectangleKnown(int left, int top, int right, int bottom, Level level, byte[] grid) {
        left = Math.max(0, left);
        top = Math.max(0, top);
        right = Math.min(level.width(), right);
        bottom = Math.min(level.height(), bottom);
        if (left >= right || top >= bottom) return false;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) if (!known(y * level.width() + x, grid)) return false;
        }
        return true;
    }

    private static JSONObject payload(Bundle bundle) { return MirrorRecords.payload(bundle); }

    private static void writeBlobs(Bundle destination, Level level, boolean[] visible) {
        List<Blob> blobs = new ArrayList<>(level.blobs.values());
        blobs.sort(Comparator.<Blob, String>comparing(blob -> blob.getClass().getName()).thenComparingInt(Blob::id));
        JSONArray data = new JSONArray();
        for (Blob blob : blobs) {
            if (blob.cur == null || blob.cur.length != visible.length) continue;
            Bundle record = blobRecord(blob.getClass().getName(), blob.id(), blob.cur, visible);
            if (record != null) {
                if (blob instanceof RegisteredBlob) ((RegisteredBlob) blob).writeRoomArt(record);
                if (blob instanceof LuaProxyRuntime.Instance) LuaProxyRuntime.writeBundle((LuaProxyRuntime.Instance) blob, record);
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
