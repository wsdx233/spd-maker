package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.Scene;
import dev.spdmaker.api.Perf;
import dev.spdmaker.bridge.FrameTrace;
import dev.spdmaker.bridge.GameEvents;
import dev.spdmaker.bridge.LuaDevelopment;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RoomStepTweener;
import dev.spdmaker.bridge.ui.HudRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Game.class, remap = false)
abstract class GameMixin {
    @Redirect(method = "switchScene()V", at = @At(value = "INVOKE", target = "Lcom/watabou/noosa/Scene;create()V"))
    private void spdBridge$sceneCreated(Scene scene) {
        NativePlay.beforeSceneCreate(scene);
        GameEvents.gameInit();
        scene.create();
        HudRenderer.sceneCreated(scene);
        LuaDevelopment.sceneCreated(scene);
        GameEvents.sceneCreated(scene);
    }

    @Inject(method = "switchScene()V", at = @At("HEAD"))
    private void spdBridge$releaseHud(CallbackInfo ci) { HudRenderer.destroyLayer(); }

    @Inject(method = "destroy()V", at = @At("HEAD"))
    private void spdBridge$destroyHud(CallbackInfo ci) {
        HudRenderer.destroyLayer();
        Perf.pauseFrames();
        Perf.publishScene("", false);
    }

    @Inject(method = "render()V", at = @At("HEAD"))
    private void spdBridge$frameStart(CallbackInfo ci) { FrameTrace.beginFrame(); }

    @Inject(method = "render()V", at = @At(value = "INVOKE", target = "Lcom/badlogic/gdx/graphics/GL20;glClear(I)V"))
    private void spdBridge$clearStart(CallbackInfo ci) {
        Perf.recordFrame();
        FrameTrace.open(FrameTrace.Phase.GL_CLEAR);
    }

    @Inject(method = "render()V", at = @At(value = "INVOKE", target = "Lcom/watabou/noosa/Game;draw()V"))
    private void spdBridge$drawStart(CallbackInfo ci) {
        if (FrameTrace.sampling()) {
            FrameTrace.close(FrameTrace.Phase.GL_CLEAR);
            Camera camera = Camera.main;
            CharSprite sprite = Game.scene() instanceof GameScene && Dungeon.hero != null ? Dungeon.hero.sprite : null;
            if (sprite == null || !sprite.visible || camera == null) {
                FrameTrace.pose(null, 0, 0, false, null, 0, 0, 0);
            } else {
                FrameTrace.pose(sprite, sprite.x, sprite.y, sprite.isMoving,
                        camera, camera.scroll.x, camera.scroll.y, camera.zoom);
            }
            FrameTrace.open(FrameTrace.Phase.DRAW);
        }
        HudRenderer.beforeDraw();
    }

    @Inject(method = "render()V", at = @At(value = "INVOKE", target = "Lcom/watabou/noosa/Game;draw()V", shift = At.Shift.AFTER))
    private void spdBridge$drawEnd(CallbackInfo ci) { FrameTrace.close(FrameTrace.Phase.DRAW); }

    @Inject(method = "render()V", at = @At(value = "INVOKE", target = "Lcom/watabou/noosa/Game;step()V"))
    private void spdBridge$stepStart(CallbackInfo ci) { FrameTrace.open(FrameTrace.Phase.STEP); }

    @Inject(method = "render()V", at = @At("RETURN"))
    private void spdBridge$frameEnd(CallbackInfo ci) {
        FrameTrace.close(FrameTrace.Phase.STEP);
        FrameTrace.endFrame();
    }

    @Inject(method = "update()V", at = @At(value = "INVOKE", target = "Lcom/watabou/input/InputHandler;processAllEvents()V"))
    private void spdBridge$inputStart(CallbackInfo ci) {
        if (!FrameTrace.sampling()) return;
        FrameTrace.set(FrameTrace.Value.GAME_ELAPSED_US, Math.round(Game.elapsed * 1_000_000f));
        FrameTrace.open(FrameTrace.Phase.INPUT);
    }

    @Inject(method = "update()V", at = @At(value = "INVOKE", target = "Lcom/watabou/input/InputHandler;processAllEvents()V", shift = At.Shift.AFTER))
    private void spdBridge$inputEnd(CallbackInfo ci) { FrameTrace.close(FrameTrace.Phase.INPUT); }

    @Inject(method = "update()V", at = @At(value = "INVOKE", target = "Lcom/watabou/noosa/Scene;update()V"))
    private void spdBridge$sceneStart(CallbackInfo ci) {
        RoomStepTweener.beginFrame();
        FrameTrace.open(FrameTrace.Phase.SCENE_UPDATE);
    }

    @Inject(method = "update()V", at = @At(value = "INVOKE", target = "Lcom/watabou/noosa/Camera;updateAll()V"))
    private void spdBridge$cameraStart(CallbackInfo ci) {
        FrameTrace.close(FrameTrace.Phase.SCENE_UPDATE);
        FrameTrace.open(FrameTrace.Phase.CAMERA);
    }

    @Inject(method = "update()V", at = @At("TAIL"))
    private void spdBridge$cameraEnd(CallbackInfo ci) { FrameTrace.close(FrameTrace.Phase.CAMERA); }

    @Inject(method = "pause()V", at = @At("HEAD"))
    private void spdBridge$stopBackgroundTrace(CallbackInfo ci) {
        Perf.pauseFrames();
        FrameTrace.stop(FrameTrace.Reason.PAUSE);
    }
}
