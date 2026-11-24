package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.Trap;
import com.shatteredpixel.shatteredpixeldungeon.plants.Plant;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.TerrainFeaturesTilemap;
import com.watabou.noosa.Image;
import com.watabou.noosa.Tilemap;
import dev.spdmaker.bridge.LevelFeatureArt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = TerrainFeaturesTilemap.class, remap = false)
abstract class LevelFeatureVisualMixin {
    @Inject(method = "getTrapVisual", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$trapVisual(Trap trap, CallbackInfoReturnable<Image> cir) {
        Image image = LevelFeatureArt.icon(LevelFeatureArt.texture(trap));
        if (image != null) cir.setReturnValue(image);
    }

    @Inject(method = "getPlantVisual", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$plantVisual(Plant plant, CallbackInfoReturnable<Image> cir) {
        Image image = LevelFeatureArt.icon(LevelFeatureArt.texture(plant));
        if (image != null) cir.setReturnValue(image);
    }

    @Inject(method = "tile", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$inspectionVisual(int cell, int tile, CallbackInfoReturnable<Image> cir) {
        Level level = Dungeon.level;
        if (level == null || cell < 0 || cell >= level.length()) return;
        Image image = LevelFeatureArt.icon(LevelFeatureArt.textureAt(level, cell));
        if (image != null) cir.setReturnValue(image);
    }

    @Inject(method = "getTileVisual", at = @At("HEAD"), cancellable = true)
    private void spdBridge$skipCustomAtlasTile(int cell, int tile, boolean flat, CallbackInfoReturnable<Integer> cir) {
        Level level = Dungeon.level;
        if (level != null && cell >= 0 && cell < level.length()
                && LevelFeatureArt.textureAt(level, cell) != null) cir.setReturnValue(-1);
    }
}

@Mixin(value = Tilemap.class, remap = false)
abstract class LevelFeatureOverlayMixin {
    @Unique private Image spdBridge$featureImage;

    @Inject(method = "draw", at = @At("RETURN"))
    private void spdBridge$drawFeatureArt(CallbackInfo ci) {
        Tilemap tilemap = (Tilemap) (Object) this;
        if (!(tilemap instanceof TerrainFeaturesTilemap)) return;
        if (spdBridge$featureImage == null) spdBridge$featureImage = new Image();
        LevelFeatureArt.draw((DungeonTilemap) tilemap, spdBridge$featureImage);
    }

    @Inject(method = "destroy", at = @At("HEAD"))
    private void spdBridge$disposeFeatureArt(CallbackInfo ci) {
        if (spdBridge$featureImage != null) {
            spdBridge$featureImage.destroy();
            spdBridge$featureImage = null;
        }
    }
}
