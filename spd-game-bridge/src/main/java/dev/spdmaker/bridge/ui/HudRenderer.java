package dev.spdmaker.bridge.ui;

import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.StatusPane;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.Scene;
import dev.spdmaker.api.Events;
import dev.spdmaker.api.HudFrame;
import dev.spdmaker.api.HudOverlay;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.Perf;
import dev.spdmaker.api.runtime.ModDiagnostics;
import dev.spdmaker.bridge.NativePlay;

import java.util.List;

/** Render-lane integration shared by solo and native multiplayer. */
public final class HudRenderer {
    private static ModHudLayer layer;

    private HudRenderer() { }

    /** Implemented by the woven GameScene, including the one used by NativeRoom. */
    public interface PlayerHud {
        StatusPane spdBridge$statusPane();
    }

    public static void sceneCreated(Scene scene) {
        Perf.publishScene(scene.getClass().getSimpleName(), NativePlay.active());
    }

    public static void destroyLayer() {
        if (layer == null) return;
        if (layer.parent != null) layer.parent.remove(layer);
        layer.destroy();
        layer = null;
    }

    public static void beforeDraw() {
        HudOverlay.Hooks hooks = ModRuntime.hudHooks();
        if (hooks == null) {
            if (layer != null) destroyLayer();
            return;
        }
        Scene scene = Game.scene();
        if (scene == null) return;
        boolean gameplay = scene instanceof GameScene;
        List<HudOverlay.Entry> overlays = gameplay ? hooks.all : hooks.global;
        if (overlays.isEmpty() && hooks.frameEvents == null) {
            destroyLayer();
            return;
        }

        Camera camera = scene instanceof PixelScene ? PixelScene.uiCamera : Camera.main;
        StatusPane status = gameplay ? ((PlayerHud) scene).spdBridge$statusPane() : null;
        boolean anchored = status != null && status.exists && status.isVisible() && status.camera() == camera;
        HudFrame frame = new HudFrame(Perf.frameNanos(), Perf.scene(), Perf.isMultiplayer(),
                camera == null ? Game.width : camera.width, camera == null ? Game.height : camera.height,
                Perf.memoryUsed(), Perf.memoryMax(), anchored ? status.left() : 0, anchored ? status.top() : 0,
                anchored ? status.right() : 0, anchored ? status.bottom() : 0);
        if (hooks.frameEvents != null) {
            try {
                hooks.frameEvents.post(new Events.FrameTick(frame));
            } catch (RuntimeException error) {
                ModDiagnostics.error("frame_tick", error);
            }
        }

        if (layer != null) layer.prepare(camera);
        boolean drawing = false;
        for (int i = 0; i < overlays.size(); i++) {
            HudOverlay.Entry entry = overlays.get(i);
            HudOverlay overlay = entry.overlay;
            if (overlay.onFrame != null) {
                try {
                    overlay.onFrame.accept(frame);
                } catch (RuntimeException error) {
                    ModDiagnostics.error(entry.id + " HUD on_frame", error);
                }
            }
            if (overlay.onDraw == null || camera == null) continue;
            if (layer == null) {
                layer = new ModHudLayer();
                layer.prepare(camera);
            }
            drawing = true;
            layer.begin();
            try {
                overlay.onDraw.draw(frame, layer);
            } catch (RuntimeException error) {
                ModDiagnostics.error(entry.id + " HUD on_draw", error);
            } finally {
                layer.end();
            }
        }
        if (drawing) layer.place(scene);
        else if (layer != null) destroyLayer();
    }
}
