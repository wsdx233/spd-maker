package dev.spdmaker.bridge;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Pixmap;
import com.watabou.noosa.Game;
import com.watabou.noosa.Scene;
import dev.spdmaker.lua.LuaMods;

/** Render-lane validation and publication of local Lua revisions. */
public final class LuaDevelopment {
    private static final LuaMods.RenderThread RENDERER = new LuaMods.RenderThread() {
        @Override public void post(Runnable task) { Gdx.app.postRunnable(task); }
        @Override public void validatePng(byte[] bytes) { new Pixmap(bytes, 0, bytes.length).dispose(); }
        @Override public boolean idleMenu() { return DebugRuntime.idle(); }
        @Override public void assetsChanged(boolean texturesChanged, boolean audioChanged) {
            if (texturesChanged) AssetTextures.refreshLive();
            if (audioChanged) AssetAudio.refresh();
        }
        @Override public void registryChanged() {
            AssetAudio.refresh();
            Game.switchScene(Game.scene().getClass(), new Game.SceneChangeCallback() {
                @Override public void beforeCreate() { AssetTextures.invalidateModTextures(); }
                @Override public void afterCreate() { }
            });
        }
    };

    private LuaDevelopment() { }

    public static void sceneCreated(Scene scene) {
        LuaMods.connect(RENDERER);
        if (RENDERER.idleMenu()) LuaMods.atIdleMenu();
    }
}
