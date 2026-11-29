package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.effects.TargetedCell;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.journal.Bestiary;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.tiles.CustomTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTerrainTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonWallsTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.FogOfWar;
import com.shatteredpixel.shatteredpixeldungeon.tiles.GridTileMap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.RaisedTerrainTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.TerrainFeaturesTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.WallBlockingTilemap;
import com.shatteredpixel.shatteredpixeldungeon.tiles.WallOcclusionTilemap;
import com.shatteredpixel.shatteredpixeldungeon.ui.StatusPane;
import com.shatteredpixel.shatteredpixeldungeon.ui.MenuPane;
import com.shatteredpixel.shatteredpixeldungeon.ui.InventoryPane;
import com.shatteredpixel.shatteredpixeldungeon.ui.Toolbar;
import com.shatteredpixel.shatteredpixeldungeon.ui.BossHealthBar;
import com.shatteredpixel.shatteredpixeldungeon.ui.GameLog;
import com.shatteredpixel.shatteredpixeldungeon.ui.AttackIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.LootIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.ActionIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.ResumeIndicator;
import com.watabou.noosa.ui.Component;
import com.watabou.utils.RectF;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Group;
import com.watabou.noosa.Tilemap;
import com.watabou.noosa.Visual;
import dev.spdmaker.bridge.FrameTrace;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.ui.HudRenderer;
import dev.spdmaker.bridge.ui.MenuAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;


@Mixin(value = GameScene.class, remap = false)
abstract class NativeGameSceneMixin implements NativePlay.SceneAccess, HudRenderer.PlayerHud {
    @Shadow private Group mobs, targetedCells, overFogEffects;
    @Shadow private StatusPane status;
    @Shadow private MenuPane menu;
    @Shadow private InventoryPane inventory;
    @Shadow private Toolbar toolbar;
    @Shadow private BossHealthBar boss;
    @Shadow private GameLog log;
    @Shadow private AttackIndicator attack;
    @Shadow private LootIndicator loot;
    @Shadow private ActionIndicator action;
    @Shadow private ResumeIndicator resume;
    @Shadow private ArrayList<Tilemap> customTilemaps;
    @Shadow private DungeonTerrainTilemap tiles;
    @Shadow private GridTileMap visualGrid;
    @Shadow private WallOcclusionTilemap occlusion;
    @Shadow private TerrainFeaturesTilemap terrainFeatures;
    @Shadow private RaisedTerrainTilemap raisedTerrain;
    @Shadow private DungeonWallsTilemap walls;
    @Shadow private FogOfWar fog;
    @Shadow private WallBlockingTilemap wallBlocking;
    @Unique private final BitSet spdBridge$tileCells = new BitSet();
    @Shadow protected abstract void addMobSprite(Mob mob);
    @Shadow protected abstract void addHeapSprite(Heap heap);
    @Shadow protected abstract void addBlobSprite(Blob blob);
    @Shadow public abstract void addCustomTile(CustomTilemap tile);
    @Shadow public abstract void addCustomTerrain(CustomTilemap tile);
    @Shadow public abstract void addCustomWall(CustomTilemap tile);

    @Inject(method = "create()V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$abortFailedInstall(CallbackInfo ci) {
        NativePlay.Controller controller = NativePlay.controller();
        if (controller != null && controller.leaving()) ci.cancel();
    }

    @Inject(method = "create()V", at = @At("TAIL"))
    private void spdBridge$created(CallbackInfo ci) {
        NativePlay.Controller controller = NativePlay.controller();
        if (controller != null) controller.created((GameScene) (Object) this);
    }

    @Redirect(method = "create()V", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;isAlive()Z"))
    private boolean spdBridge$skipSoloDeathWindow(Hero hero) {
        if (!NativePlay.active() || hero.isAlive()) return hero.isAlive();
        hero.sprite.die();
        return true; // A room death is represented by the mirror, not by WndResurrect or Game Over.
    }

    @Redirect(method = "create()V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/levels/Level;playLevelMusic()V"))
    private void spdBridge$useRoomSoundtrack(Level level) {
        if (!NativePlay.active()) level.playLevelMusic();
    }

    @Redirect(method = "create()V", at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/Dungeon;seedCurDepth()J"))
    private long spdBridge$tileVariance() { return NativePlay.varianceSeed(); }

    @Inject(method = "update()V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$applyUpdates(CallbackInfo ci) {
        NativePlay.Controller controller = NativePlay.controller();
        if (controller == null) return;
        long start = FrameTrace.begin();
        try {
            controller.update((GameScene) (Object) this, this);
        } finally {
            FrameTrace.end(FrameTrace.Phase.ROOM_UPDATE, start);
        }
        if (controller.leaving()) ci.cancel();
    }

    @Inject(method = "update()V", at = @At("TAIL"))
    private void spdBridge$finishUpdate(CallbackInfo ci) {
        NativePlay.Controller controller = NativePlay.controller();
        if (controller != null) controller.finishUpdate(this);
    }

    @Redirect(method = "update()V", at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/Actor;processing()Z"))
    private boolean spdBridge$actorOwner() {
        // Rendering and UI still update normally; only the block that drives Actor.process is skipped.
        return NativePlay.active() || Actor.processing();
    }

    @Inject(method = "onPause()V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$neverSaveRoomAsSolo(CallbackInfo ci) {
        if (NativePlay.active()) ci.cancel();
    }

    @Inject(method = "cancel()Z", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$cancelRoomAction(CallbackInfoReturnable<Boolean> cir) {
        NativePlay.Controller controller = NativePlay.controller();
        if (controller != null && controller.cancel()) {
            cir.setReturnValue(true);
        }
    }

    @Override public boolean inventoryVisible() { return inventory != null && inventory.visible; }

    @Override public com.shatteredpixel.shatteredpixeldungeon.ui.Window topWindow() {
        List<Gizmo> children = ((MenuAccess.Children) this).spdBridge$members();
        for (int i = children.size() - 1; i >= 0; i--) {
            Gizmo child = children.get(i);
            if (child instanceof com.shatteredpixel.shatteredpixeldungeon.ui.Window && child.alive && child.visible) {
                return (com.shatteredpixel.shatteredpixeldungeon.ui.Window) child;
            }
        }
        return null;
    }

    @Inject(method = "getObjectsAtCell(I)Ljava/util/ArrayList;", at = @At("RETURN"))
    private static void spdBridge$appendTeammates(int cell, CallbackInfoReturnable<ArrayList<Object>> cir) {
        NativePlay.Controller room = NativePlay.controller();
        if (room != null) room.appendAllyExaminations(cell, cir.getReturnValue());
    }

    @Inject(method = "getObjectNames(Ljava/util/ArrayList;)Ljava/util/ArrayList;", at = @At("RETURN"))
    private static void spdBridge$nameTeammates(ArrayList<Object> objects, CallbackInfoReturnable<ArrayList<String>> cir) {
        // The native name loop skips unfamiliar objects. Teammate entries were appended last.
        ArrayList<String> names = cir.getReturnValue();
        for (int i = names.size(); i < objects.size(); i++) {
            if (objects.get(i) instanceof NativePlay.AllyExamination) {
                names.add(((NativePlay.AllyExamination) objects.get(i)).name());
            }
        }
    }

    @Inject(method = "examineObject(Ljava/lang/Object;)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$examineTeammate(Object object, CallbackInfo ci) {
        if (object instanceof NativePlay.AllyExamination) {
            ((NativePlay.AllyExamination) object).open();
            ci.cancel();
        }
    }

    @Redirect(method = "examineObject(Ljava/lang/Object;)V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/journal/Bestiary;setSeen(Ljava/lang/Class;)V"))
    private static void spdBridge$soloExamineDiscovery(Class<?> type) {
        if (!NativePlay.active()) Bestiary.setSeen(type);
    }

    @Unique @Override public StatusPane spdBridge$statusPane() { return status; }

    @Override public void addMob(Mob mob) { addMobSprite(mob); }
    @Override public void addHeap(Heap heap) { addHeapSprite(heap); }
    @Override public void addBlob(Blob blob) { addBlobSprite(blob); }
    @Override public void addAlly(HeroSprite sprite) { mobs.add(sprite); }

    @Override public void addPartyMapOverlay(Group overlay) { overFogEffects.add(overlay); }

    @Override public int partyHudBounds(List<RectF> occupied) {
        int used = spdBridge$bounds(occupied, 0, status);
        if (menu.visible) used = spdBridge$childBounds(occupied, used, menu);
        used = spdBridge$bounds(occupied, used, toolbar);
        used = spdBridge$bounds(occupied, used, inventory);
        if (attack.active) used = spdBridge$bounds(occupied, used, attack);
        used = spdBridge$bounds(occupied, used, loot);
        used = spdBridge$bounds(occupied, used, action);
        used = spdBridge$bounds(occupied, used, resume);
        used = spdBridge$bounds(occupied, used, boss);
        if (boss.visible) used = spdBridge$childBounds(occupied, used, boss);
        if (log.visible) used = spdBridge$childBounds(occupied, used, log);
        return used;
    }

    @org.spongepowered.asm.mixin.Unique
    private static int spdBridge$childBounds(List<RectF> occupied, int used, Group group) {
        List<Gizmo> children = ((MenuAccess.Children) group).spdBridge$members();
        for (int i = 0; i < children.size(); i++) {
            Gizmo child = children.get(i);
            if (child instanceof Component) used = spdBridge$bounds(occupied, used, (Component) child);
            else if (child instanceof Visual && child.visible) {
                Visual visual = (Visual) child;
                if (visual.width() > 0 && visual.height() > 0) {
                    used = spdBridge$rect(occupied, used, visual.x, visual.y,
                            visual.x + visual.width(), visual.y + visual.height());
                }
            }
        }
        return used;
    }

    @org.spongepowered.asm.mixin.Unique
    private static int spdBridge$bounds(List<RectF> occupied, int used, Component component) {
        if (component != null && component.visible && component.width() > 0 && component.height() > 0) {
            return spdBridge$rect(occupied, used, component.left(), component.top(), component.right(), component.bottom());
        }
        return used;
    }

    @org.spongepowered.asm.mixin.Unique
    private static int spdBridge$rect(List<RectF> occupied, int used, float l, float t, float r, float b) {
        if (used == occupied.size()) occupied.add(new RectF());
        occupied.get(used).set(l, t, r, b);
        return used + 1;
    }

    @Override public void addTarget(TargetedCell cell) {
        cell.reset(cell.pos, cell.time);
        targetedCells.add(cell);
    }

    @Override public void rebuildCustomTiles() {
        for (Tilemap visual : customTilemaps) {
            visual.killAndErase();
            visual.destroy();
        }
        customTilemaps.clear();
        for (CustomTilemap tile : Dungeon.level.customTiles) addCustomTile(tile);
        for (CustomTilemap tile : Dungeon.level.customTerrain) addCustomTerrain(tile);
        for (CustomTilemap tile : Dungeon.level.customWalls) addCustomWall(tile);
    }

    @Override public void updateTerrainCells(BitSet cells) {
        BitSet visual = spdBridge$tileCells;
        visual.clear();
        Level level = Dungeon.level;
        int width = level.width();
        for (int cell = cells.nextSetBit(0); cell >= 0; cell = cells.nextSetBit(cell + 1)) {
            if (level.insideMap(cell)) {
                visual.set(cell - width - 1, cell - width + 2);
                visual.set(cell - 1, cell + 2);
                visual.set(cell + width - 1, cell + width + 2);
            } else visual.set(cell);
        }
        ((NativePlay.TileCells) tiles).roomUpdateTileCells(visual);
        ((NativePlay.TileCells) occlusion).roomUpdateTileCells(visual);
        ((NativePlay.TileCells) visualGrid).roomUpdateTileCells(visual);
        ((NativePlay.TileCells) terrainFeatures).roomUpdateTileCells(visual);
        ((NativePlay.TileCells) raisedTerrain).roomUpdateTileCells(visual);
        ((NativePlay.TileCells) walls).roomUpdateTileCells(visual);
        for (Tilemap custom : customTilemaps) {
            for (int cell = cells.nextSetBit(0); cell >= 0; cell = cells.nextSetBit(cell + 1)) custom.updateMapCell(cell);
        }
    }

    @Override public void updateFeatureCells(BitSet cells) {
        ((NativePlay.TileCells) terrainFeatures).roomUpdateTileCells(cells);
    }

    @Override public void updateFogCells(BitSet cells) {
        ((NativePlay.FogCells) fog).roomUpdateFogCells(cells);
        ((NativePlay.WallCells) wallBlocking).roomUpdateWallCells(cells);
    }
}

// v4.0.2 GameScene.defaultCellListener (the toolbar calls GameScene.examineCell directly).
@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene$11", remap = false)
abstract class NativeGameSceneRightClickMixin {
    @Inject(method = "onRightClick(Ljava/lang/Integer;)V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/scenes/GameScene;getObjectNames(Ljava/util/ArrayList;)Ljava/util/ArrayList;"),
            cancellable = true, locals = LocalCapture.CAPTURE_FAILHARD)
    private void spdBridge$examineAllyOnlyCell(Integer cell, CallbackInfo ci, ArrayList<Object> objects) {
        if (NativePlay.showAllyContextMenu(objects)) ci.cancel();
    }
}
