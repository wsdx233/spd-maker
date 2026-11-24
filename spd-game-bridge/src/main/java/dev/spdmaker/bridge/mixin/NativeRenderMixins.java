package dev.spdmaker.bridge.mixin;

import com.badlogic.gdx.graphics.Pixmap;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTerrainTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTileSheet;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonWallsTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.FogOfWar;
import com.shatteredpixel.shatteredpixeldungeon.tiles.GridTileMap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.RaisedTerrainTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.TerrainFeaturesTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.WallBlockingTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.WallOcclusionTilemap;
import com.watabou.noosa.TextureFilm;
import com.watabou.noosa.Tilemap;
import com.watabou.utils.Rect;
import dev.spdmaker.bridge.MirrorTerrain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;

@Mixin(value = Level.class, remap = false)
abstract class NativeRenderLevelMixin implements MirrorTerrain.Access {
    @Unique private int[] spdBridge$roomRenderMap;

    @Override public int[] roomRenderMap() { return spdBridge$roomRenderMap; }
    @Override public void roomRenderMap(int[] map) { spdBridge$roomRenderMap = map; }
}

@Mixin(value = DungeonTilemap.class, remap = false)
abstract class NativeRenderMapMixin {
    @ModifyVariable(method = "map([II)V", at = @At("HEAD"), argsOnly = true)
    private int[] spdBridge$useRenderMap(int[] source) {
        Level level = Dungeon.level;
        int[] map = MirrorTerrain.get(level);
        return map != null && source == level.map ? map : source;
    }
}

@Mixin(value = {DungeonTerrainTilemap.class, DungeonWallsTilemap.class, GridTileMap.class, RaisedTerrainTilemap.class,
        TerrainFeaturesTilemap.class, WallOcclusionTilemap.class}, remap = false)
abstract class NativeRenderTileMixin {
    @Inject(method = "getTileVisual(IIZ)I", at = @At("HEAD"), cancellable = true)
    private void spdBridge$skipUnknownTile(int pos, int tile, boolean flat, CallbackInfoReturnable<Integer> cir) {
        if (MirrorTerrain.unknown(pos)) cir.setReturnValue(-1);
    }
}

@Mixin(value = FogOfWar.class, remap = false)
abstract class NativeRenderFogMixin {
    @Shadow private ArrayList<Rect> updating;
    @Shadow private int mapWidth;
    @Shadow private void fillCell(Pixmap fog, int x, int y, int color) { throw new AssertionError(); }

    @Inject(method = "wall(I)Z", at = @At("HEAD"), cancellable = true)
    private void spdBridge$doNotStitchFogToUnknown(int cell, CallbackInfoReturnable<Boolean> cir) {
        if (MirrorTerrain.unknown(cell)) cir.setReturnValue(false);
    }

    @Inject(method = "updateTexture", at = @At(value = "INVOKE",
            target = "Lcom/watabou/gltextures/SmartTexture;bitmap(Lcom/badlogic/gdx/graphics/Pixmap;)V"))
    private void spdBridge$blackoutUnknown(boolean[] visible, boolean[] visited, boolean[] mapped, CallbackInfo ci) {
        int[] terrain = MirrorTerrain.get(Dungeon.level);
        if (terrain == null) return;
        Pixmap bitmap = ((FogOfWar) (Object) this).texture.bitmap;
        // Vanilla skips invisible cells on partial refreshes; the room guarantees opaque black even on those updates.
        for (Rect rect : updating) {
            for (int y = rect.top; y < rect.bottom; y++) {
                for (int x = rect.left; x < rect.right; x++) {
                    if (terrain[x + y * mapWidth] == MirrorTerrain.UNKNOWN) fillCell(bitmap, x, y, 0xFF000000);
                }
            }
        }
    }
}

@Mixin(value = WallBlockingTilemap.class, remap = false)
abstract class NativeWallBlockingMixin extends Tilemap {
    @Shadow public abstract void updateMapCell(int cell);

    NativeWallBlockingMixin(String texture, TextureFilm tileset) { super(texture, tileset); }

    @Inject(method = "wall(I)Z", at = @At("HEAD"), cancellable = true)
    private void spdBridge$doNotBlockAgainstUnknown(int cell, CallbackInfoReturnable<Boolean> cir) {
        if (MirrorTerrain.unknown(cell)) cir.setReturnValue(false);
    }

    @Inject(method = "updateMapCell(I)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$noUnknownWallEdge(int cell, CallbackInfo ci) {
        if (!MirrorTerrain.unknown(cell)) return;
        // Do not mark an unknown cell permanently CLEARED: it may become a known wall later.
        if (data[cell] != -1) {
            data[cell] = -1;
            super.updateMapCell(cell);
        }
        ci.cancel();
    }

    @Inject(method = "updateArea(IIII)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$refreshRevealedEdges(int x, int y, int width, int height, CallbackInfo ci) {
        Level level = Dungeon.level;
        if (MirrorTerrain.get(level) == null) return;
        int right = Math.min(mapWidth - 1, x + width), bottom = Math.min(mapHeight - 2, y + height);
        for (int row = Math.max(1, y); row <= bottom; row++) {
            for (int col = Math.max(0, x); col <= right; col++) {
                int cell = col + row * mapWidth;
                if (cell > mapWidth && level.discoverable[cell]) updateMapCell(cell);
            }
        }
        ci.cancel();
    }
}
