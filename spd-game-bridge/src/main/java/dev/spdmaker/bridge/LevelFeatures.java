package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Challenges;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.Trap;
import com.shatteredpixel.shatteredpixeldungeon.plants.Plant;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.utils.Random;
import com.watabou.utils.Reflection;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.level.PlantSpec;
import dev.spdmaker.api.level.TrapSpec;

import java.util.AbstractCollection;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/** Factories and placement for qualified level feature IDs. */
public final class LevelFeatures {
    private LevelFeatures() { }

    public static Trap newTrap(String id) {
        if (id == null) return null;
        if (ModRuntime.trap(id) != null) return new RegisteredTrap(id);
        Class<? extends Trap> type = VanillaIds.type(id, Trap.class);
        return type == null ? null : Reflection.newInstance(type);
    }

    public static Plant.Seed newSeed(String id) {
        if (id == null) return null;
        if (ModRuntime.plant(id) != null) return new RegisteredSeed(id);
        Class<? extends Plant.Seed> type = VanillaIds.type(id, Plant.Seed.class);
        if (type == null && id.startsWith("vanilla:") && VanillaIds.type(id, Plant.class) != null) {
            type = VanillaIds.type(id + "_seed", Plant.Seed.class);
        }
        return type == null || type == Plant.Seed.class || type == Plant.Seed.PlaceHolder.class
                ? null : Reflection.newInstance(type);
    }

    public static Trap placeTrap(Level level, String id, int cell, boolean visible) {
        if (!inside(level, cell) || (Terrain.flags[level.map[cell]] & Terrain.PASSABLE) == 0) return null;
        Trap trap = newTrap(id);
        if (trap == null) return null;
        trap.visible = visible || !trap.canBeHidden;
        trap.set(cell);
        level.traps.put(cell, trap);
        setTerrain(level, cell, trap.visible ? Terrain.TRAP : Terrain.SECRET_TRAP);
        return trap;
    }

    public static Plant placePlant(Level level, String id, int cell) {
        if (!placeable(level, cell) || level.map[cell] == Terrain.ALCHEMY || level.traps.get(cell) != null
                || Dungeon.isChallenged(Challenges.NO_HERBALISM)) return null;
        Plant.Seed seed = newSeed(id);
        if (seed == null) return null;
        if (level == Dungeon.level && Dungeon.hero != null) return level.plant(seed, cell);
        switch (level.map[cell]) {
            case Terrain.HIGH_GRASS: case Terrain.FURROWED_GRASS: case Terrain.EMPTY:
            case Terrain.EMBERS: case Terrain.EMPTY_DECO:
                setTerrain(level, cell, Terrain.GRASS);
                break;
            default: break;
        }
        Plant plant = seed.couch(cell, null);
        level.plants.put(cell, plant);
        return plant;
    }

    public static Blob seedBlob(Level level, String id, int cell, int amount) {
        if (!inside(level, cell) || (Terrain.flags[level.map[cell]] & Terrain.SOLID) != 0 || amount <= 0 || id == null) return null;
        if (ModRuntime.blob(id) == null) {
            Class<? extends Blob> type = VanillaIds.type(id, Blob.class);
            if (type == null) return null;
            boolean fresh = !level.blobs.containsKey(type);
            Blob blob = Blob.seed(cell, amount, type, level);
            if (fresh && blob != null && level == Dungeon.level && Dungeon.hero != null) GameScene.add(blob);
            return blob;
        }
        BlobMap map = blobMap(level);
        RegisteredBlob blob = map.registered.get(id);
        boolean fresh = blob == null;
        if (fresh) {
            blob = new RegisteredBlob(id);
            map.registered.put(id, blob);
        }
        if (amount > Integer.MAX_VALUE - blob.volume) throw new IllegalArgumentException("Blob volume overflow");
        blob.seed(level, cell, amount);
        if (fresh && level == Dungeon.level && Dungeon.hero != null) {
            blob.deferNewActor();
            GameScene.add(blob);
        }
        return blob;
    }

    public static void restoreBlob(Level level, Blob blob) {
        if (blob instanceof RegisteredBlob) {
            RegisteredBlob registered = (RegisteredBlob) blob;
            blobMap(level).registered.put(registered.contentId(), registered);
        } else level.blobs.put(blob.getClass(), blob);
    }

    private static BlobMap blobMap(Level level) {
        if (!(level.blobs instanceof BlobMap)) level.blobs = new BlobMap(level.blobs);
        return (BlobMap) level.blobs;
    }

    private static boolean placeable(Level level, int cell) {
        return inside(level, cell) && (Terrain.flags[level.map[cell]] & (Terrain.SOLID | Terrain.PIT)) == 0;
    }

    private static boolean inside(Level level, int cell) {
        return level != null && level.map != null && cell >= 0 && cell < level.length() && level.insideMap(cell);
    }

    private static void setTerrain(Level level, int cell, int terrain) {
        if (level == Dungeon.level && Dungeon.hero != null) {
            Level.set(cell, terrain, level);
            GameScene.updateMap(cell);
        } else level.map[cell] = terrain;
    }

    public static RegisteredTrap chooseTrap(float[] vanillaWeights) {
        Map<String, TrapSpec> specs = ModRuntime.traps();
        if (specs.isEmpty()) return null;
        double custom = 0;
        for (TrapSpec spec : specs.values()) if (eligible(spec)) custom += spec.weight;
        if (custom <= 0) return null;
        double total = custom;
        for (float weight : vanillaWeights) total += Math.max(0, weight);
        double roll = Random.Float() * total;
        for (Map.Entry<String, TrapSpec> entry : specs.entrySet()) {
            TrapSpec spec = entry.getValue();
            if (eligible(spec) && (roll -= spec.weight) < 0) return new RegisteredTrap(entry.getKey());
        }
        return null;
    }

    private static boolean eligible(TrapSpec spec) {
        return spec.weight > 0 && Dungeon.depth >= spec.minDepth && Dungeon.depth <= spec.maxDepth;
    }

    public static RegisteredSeed chooseSeed(float[] vanillaWeights) {
        Map<String, PlantSpec> specs = ModRuntime.plants();
        double custom = 0;
        for (PlantSpec spec : specs.values()) custom += spec.dropWeight;
        if (custom <= 0) return null;
        double total = custom;
        for (float weight : vanillaWeights) total += Math.max(0, weight);
        double roll = Random.Float() * total;
        for (Map.Entry<String, PlantSpec> entry : specs.entrySet()) {
            if ((roll -= entry.getValue().dropWeight) < 0) return new RegisteredSeed(entry.getKey());
        }
        return null;
    }

    /** Native consumers iterate values (save, actors, emitters and flags); class lookups stay vanilla-only. */
    private static final class BlobMap extends HashMap<Class<? extends Blob>, Blob> {
        final Map<String, RegisteredBlob> registered = new LinkedHashMap<>();
        private final Collection<Blob> all = new AbstractCollection<Blob>() {
            @Override public int size() { return vanillaValues().size() + registered.size(); }
            @Override public Iterator<Blob> iterator() {
                Iterator<Blob> vanilla = vanillaValues().iterator();
                Iterator<RegisteredBlob> custom = registered.values().iterator();
                return new Iterator<Blob>() {
                    @Override public boolean hasNext() { return vanilla.hasNext() || custom.hasNext(); }
                    @Override public Blob next() { return vanilla.hasNext() ? vanilla.next() : custom.next(); }
                };
            }
        };
        BlobMap(Map<Class<? extends Blob>, Blob> old) { super(old); }
        private Collection<Blob> vanillaValues() { return super.values(); }
        @Override public Collection<Blob> values() { return all; }
        @Override public void clear() { super.clear(); registered.clear(); }
    }
}
