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
import com.watabou.utils.Bundle;
import dev.spdmaker.bridge.BundlePayload;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.bridge.MirrorBundles;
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
import java.util.List;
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

    static WorldMirror capture(DungeonWorld.Player player, Iterable<DungeonWorld.Player> members, byte[] remembered) {
        return MirrorBundles.capture(() -> captureVisible(player, members, remembered));
    }

    private static WorldMirror captureVisible(DungeonWorld.Player player, Iterable<DungeonWorld.Player> members,
                                              byte[] remembered) {
        Level level = Dungeon.level;
        boolean[] visible = player.fov();
        boolean[] visited = player.visited();
        boolean[] mapped = player.mapped();
        int[] terrain = new int[level.length()];
        for (int cell = 0; cell < terrain.length; cell++) {
            int tile = Byte.toUnsignedInt(remembered[cell]);
            terrain[cell] = tile == 255 ? Terrain.WALL : tile;
        }

        Bundle map = new Bundle();
        map.put("levelClass", level.getClass().getName());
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
            if (known(cell, visible, visited, mapped) && !level.secret[cell]) transitions.add(transition);
        }
        map.put("transitions", transitions);
        map.put("customTiles", revealedTiles(level.customTiles, level, visible, visited, mapped));
        map.put("customTerrain", revealedTiles(level.customTerrain, level, visible, visited, mapped));
        map.put("customWalls", revealedTiles(level.customWalls, level, visible, visited, mapped));
        writeVaultLocks(map, level, terrain, visible);

        Bundle entities = new Bundle();
        List<Mob> mobs = new ArrayList<>();
        for (Mob mob : level.mobs) {
            if (shown(mob.pos, visible) && mob.isAlive() && mob.invisible <= 0
                    && !RoomVisuals.hiddenMimic(mob)) mobs.add(mob);
        }
        mobs.sort(Comparator.comparingInt(Mob::id));
        entities.put("mobs", mobs);
        Mob boss = Authority.assignedBoss();
        int bossId = boss != null && mobs.contains(boss) ? boss.id() : 0;
        entities.put("bossId", bossId);
        entities.put("bossBleeding", bossId != 0 && Authority.bossBleeding());
        JSONArray mobData = payload(entities).optJSONArray("mobs");
        for (int i = 0; mobData != null && i < mobData.length(); i++) {
            JSONObject mob = mobData.optJSONObject(i);
            if (mob == null) continue;
            mob.remove("wander_positions");
            mob.remove("wander_pos_idx");
            mob.remove("enemy_id");
            mob.remove("target");
        }
        List<Heap> heaps = new ArrayList<>();
        for (Heap heap : level.heaps.valueList()) {
            if (shown(heap.pos, visible) && !heap.hidden && !heap.isEmpty()) heaps.add(visibleHeap(heap));
        }
        entities.put("heaps", heaps);
        List<Plant> plants = new ArrayList<>();
        for (Plant plant : level.plants.valueList()) {
            if (shown(plant.pos, visible)) plants.add(plant);
        }
        entities.put("plants", plants);
        List<Trap> traps = new ArrayList<>();
        for (Trap trap : level.traps.valueList()) {
            if (trap.visible && shown(trap.pos, visible)) traps.add(trap);
        }
        entities.put("traps", traps);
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
            ally.put("armorTier", other.hero.tier());
            ally.put("hp", other.hero.HP);
            ally.put("ht", other.hero.HT);
            ally.put("spriteStates", RoomVisuals.buffStates(other.hero));
            ally.put("name", other.seat.name);
            entities.put("ally" + other.seat.id, ally);
        }

        Bundle self = new Bundle();
        self.put("hero", player.hero);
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
        return new WorldMirror(new String[]{map.toString(), entities.toString(), self.toString()},
                room == null ? null : room.drain(player));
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

    private static boolean known(int cell, boolean[] visible, boolean[] visited, boolean[] mapped) {
        return cell >= 0 && cell < visible.length && (visible[cell] || visited[cell] || mapped[cell]);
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

    private static List<CustomTilemap> revealedTiles(List<CustomTilemap> tiles, Level level,
                                                    boolean[] visible, boolean[] visited, boolean[] mapped) {
        List<CustomTilemap> result = new ArrayList<>();
        for (CustomTilemap tile : tiles) {
            boolean known = false;
            boolean whollyKnown = true;
            for (int y = Math.max(0, tile.tileY); y < Math.min(level.height(), tile.tileY + tile.tileH); y++) {
                for (int x = Math.max(0, tile.tileX); x < Math.min(level.width(), tile.tileX + tile.tileW); x++) {
                    boolean cellKnown = known(y * level.width() + x, visible, visited, mapped);
                    known |= cellKnown;
                    whollyKnown &= cellKnown;
                }
            }
            if (known && whollyKnown) result.add(tile);
        }
        return result;
    }

    private static JSONObject payload(Bundle bundle) { return ((BundlePayload) bundle).spdBridge$payload(); }

    private static void writeBlobs(Bundle destination, Level level, boolean[] visible) {
        List<Blob> blobs = new ArrayList<>(level.blobs.values());
        blobs.sort(Comparator.comparing(blob -> blob.getClass().getName()));
        JSONArray data = new JSONArray();
        for (Blob blob : blobs) {
            if (blob.cur == null || blob.cur.length != visible.length) continue;
            int first = 0;
            while (first < visible.length && (!visible[first] || blob.cur[first] <= 0)) first++;
            if (first == visible.length) continue;
            int last = visible.length - 1;
            while (last > first && (!visible[last] || blob.cur[last] <= 0)) last--;
            int[] cropped = Arrays.copyOfRange(blob.cur, first, last + 1);
            for (int i = 0; i < cropped.length; i++) if (!visible[first + i]) cropped[i] = 0;
            Bundle safe = new Bundle();
            safe.put("__className", blob.getClass().getName());
            safe.put("id", blob.id());
            safe.put("start", first);
            safe.put("length", visible.length);
            safe.put("cur", cropped);
            data.put(payload(safe));
        }
        try { payload(destination).put("blobs", data); }
        catch (JSONException e) { throw new IllegalStateException("Could not store visible blobs", e); }
    }
}
