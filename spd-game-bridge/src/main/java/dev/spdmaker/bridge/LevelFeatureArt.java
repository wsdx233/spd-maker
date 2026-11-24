package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.Trap;
import com.shatteredpixel.shatteredpixeldungeon.plants.Plant;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.watabou.gltextures.SmartTexture;
import com.watabou.noosa.Image;
import dev.spdmaker.api.level.PlantSpec;
import dev.spdmaker.api.level.TrapSpec;

/** Whole-PNG rendering for registered map features, with native atlas fallback. */
public final class LevelFeatureArt {
    private LevelFeatureArt() { }

    public static SmartTexture texture(Trap trap) {
        if (!(trap instanceof RegisteredTrap) || !trap.active) return null;
        RegisteredTrap registered = (RegisteredTrap) trap;
        if (registered.remote()) return NativePlay.assetTexture(registered.roomTexture());
        TrapSpec spec = registered.spec();
        return spec != null && spec.texture != null ? WeaponTextures.get(spec.texture) : null;
    }

    public static SmartTexture texture(Plant plant) {
        if (!(plant instanceof RegisteredPlant)) return null;
        RegisteredPlant registered = (RegisteredPlant) plant;
        if (registered.remote()) return NativePlay.assetTexture(registered.roomTexture());
        PlantSpec spec = registered.spec();
        return spec != null && spec.plantTexture != null ? WeaponTextures.get(spec.plantTexture) : null;
    }

    public static SmartTexture textureAt(Level level, int cell) {
        if (MirrorTerrain.unknown(cell)) return null;
        Trap trap = level.traps == null ? null : level.traps.get(cell);
        if (trap != null) return trap.visible ? texture(trap) : null;
        return level.plants == null ? null : texture(level.plants.get(cell));
    }

    public static Image icon(SmartTexture texture) {
        if (texture == null) return null;
        Image image = new Image(texture);
        image.scale.set(DungeonTilemap.SIZE / image.width, DungeonTilemap.SIZE / image.height);
        return image;
    }

    public static void draw(DungeonTilemap tilemap, Image image) {
        Level level = Dungeon.level;
        if (level == null || level.traps == null || level.plants == null) return;
        for (Trap trap : level.traps.values()) {
            if (trap.visible && !MirrorTerrain.unknown(trap.pos)) draw(tilemap, image, texture(trap), trap.pos);
        }
        for (Plant plant : level.plants.values()) {
            if (level.traps.get(plant.pos) == null && !MirrorTerrain.unknown(plant.pos)) {
                draw(tilemap, image, texture(plant), plant.pos);
            }
        }
    }

    private static void draw(DungeonTilemap tilemap, Image image, SmartTexture texture, int cell) {
        if (texture == null) return;
        if (image.texture != texture) image.texture(texture);
        image.camera = tilemap.camera();
        image.point(DungeonTilemap.tileToWorld(cell));
        image.scale.set(DungeonTilemap.SIZE / image.width, DungeonTilemap.SIZE / image.height);
        image.draw();
    }
}
