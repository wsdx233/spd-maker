package dev.spdmaker.bridge.mixin;

import com.badlogic.gdx.graphics.Pixmap;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTerrainTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTileSheet;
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
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.BitSet;

@Mixin(value = Level.class, remap = false)
abstract class NativeRenderLevelMixin implements MirrorTerrain.Access {
    @Unique private int[] spdBridge$roomRenderMap;

    @Override public int[] roomRenderMap() { return spdBridge$roomRenderMap; }
    @Override public void roomRenderMap(int[] map) { spdBridge$roomRenderMap = map; }
}

@Mixin(value = DungeonTilemap.class, remap = false)
abstract class NativeRenderMapMixin extends Tilemap implements NativePlay.TileCells {
    @Shadow protected int[] map;
    @Shadow protected abstract int getTileVisual(int pos, int tile, boolean flat);

    NativeRenderMapMixin(String texture, TextureFilm tileset) { super(texture, tileset); }

    @Override public synchronized void roomUpdateTileCells(BitSet cells) {
        for (int cell = cells.nextSetBit(0); cell >= 0; cell = cells.nextSetBit(cell + 1)) {
            int value = getTileVisual(cell, map[cell], false);
            if (data[cell] != value) {
                data[cell] = value;
                super.updateMapCell(cell);
            }
        }
    }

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
abstract class NativeRenderFogMixin implements NativePlay.FogCells {
    @Shadow private volatile ArrayList<Rect> toUpdate;
    @Shadow private ArrayList<Rect> updating;
    @Shadow private int mapWidth;
    @Shadow private int mapHeight;
    @Unique private final BitSet spdBridge$fogCells = new BitSet();
    @Shadow private void fillCell(Pixmap fog, int x, int y, int color) { throw new AssertionError(); }

    @Override public synchronized void roomUpdateFogCells(BitSet cells) {
        if (toUpdate.size() == 1) {
            Rect pending = toUpdate.get(0);
            if (pending.left == 0 && pending.top == 0 && pending.right == mapWidth && pending.bottom == mapHeight) return;
        }
        BitSet affected = spdBridge$fogCells;
        affected.clear();
        affected.or(cells);
        int[] terrain = MirrorTerrain.get(Dungeon.level);
        // A wall's fog color also samples its sides and the row immediately below it.
        for (int cell = cells.nextSetBit(0); cell >= 0; cell = cells.nextSetBit(cell + 1)) {
            int x = cell % mapWidth, y = cell / mapWidth;
            for (int row = Math.max(0, y - 1); row <= y; row++) {
                for (int col = Math.max(0, x - 1); col <= Math.min(mapWidth - 1, x + 1); col++) {
                    int candidate = row * mapWidth + col;
                    if (DungeonTileSheet.wallStitcheable(terrain[candidate])) affected.set(candidate);
                }
            }
        }
        // Queue disjoint spans at once instead of repeatedly copying and merging the native
        // pending rectangle list. FogOfWar still performs one upload when next drawn.
        int cell = affected.nextSetBit(0);
        while (cell >= 0) {
            int end = affected.nextClearBit(cell);
            while (cell < end) {
                int y = cell / mapWidth, x = cell % mapWidth;
                if (x == 0 && end - cell >= mapWidth) {
                    int bottom = end / mapWidth;
                    toUpdate.add(new Rect(0, y, mapWidth, bottom));
                    cell = bottom * mapWidth;
                } else {
                    int right = Math.min(mapWidth, end - y * mapWidth);
                    toUpdate.add(new Rect(x, y, right, y + 1));
                    cell = y * mapWidth + right;
                }
            }
            cell = affected.nextSetBit(end);
        }
    }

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
        // Native partial refresh skips dark cells assuming knowledge never regresses.
        // A mirror can lose visibility/memory or make formerly discoverable rock opaque again.
        for (Rect rect : updating) {
            for (int y = rect.top; y < rect.bottom; y++) {
                for (int x = rect.left; x < rect.right; x++) {
                    int cell = x + y * mapWidth;
                    if (terrain[cell] == MirrorTerrain.UNKNOWN || !Dungeon.level.discoverable[cell]
                            || !(visible[cell] || visited[cell] || mapped[cell])) fillCell(bitmap, x, y, 0xFF000000);
                }
            }
        }
    }
}

@Mixin(value = WallBlockingTilemap.class, remap = false)
abstract class NativeWallBlockingMixin extends Tilemap implements NativePlay.WallCells {
    @Unique private final BitSet spdBridge$wallCells = new BitSet();
    @Shadow public abstract void updateMapCell(int cell);

    NativeWallBlockingMixin(String texture, TextureFilm tileset) { super(texture, tileset); }

    @Override public synchronized void roomUpdateWallCells(BitSet cells) {
        Level level = Dungeon.level;
        BitSet affected = spdBridge$wallCells;
        affected.clear();
        for (int cell = cells.nextSetBit(0); cell >= 0; cell = cells.nextSetBit(cell + 1)) {
            int x = cell % mapWidth, y = cell / mapWidth;
            // The wall mask reads neighbors, and fogHidden() may inspect one additional
            // row below a wall. Keep those dependencies separate from the fog texture batch.
            for (int row = Math.max(1, y - 2); row <= Math.min(mapHeight - 2, y + 1); row++) {
                affected.set(row * mapWidth + Math.max(0, x - 1), row * mapWidth + Math.min(mapWidth, x + 2));
            }
        }
        for (int cell = affected.nextSetBit(mapWidth + 1); cell >= 0; cell = affected.nextSetBit(cell + 1)) {
            if (level.discoverable[cell]) updateMapCell(cell); // Do not skip a previously CLEARED wall.
            else if (data[cell] != -1) {
                data[cell] = -1;
                super.updateMapCell(cell);
            }
        }
    }

    @Inject(method = "wall(I)Z", at = @At("HEAD"), cancellable = true)
    private void spdBridge$doNotBlockAgainstUnknown(int cell, CallbackInfoReturnable<Boolean> cir) {
        if (MirrorTerrain.get(Dungeon.level) != null && (cell < 0 || cell >= size || MirrorTerrain.unknown(cell))) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "fogHidden(I)Z", at = @At("HEAD"), cancellable = true)
    private void spdBridge$outsideRoomFog(int cell, CallbackInfoReturnable<Boolean> cir) {
        if ((cell < 0 || cell >= size) && MirrorTerrain.get(Dungeon.level) != null) cir.setReturnValue(true);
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
