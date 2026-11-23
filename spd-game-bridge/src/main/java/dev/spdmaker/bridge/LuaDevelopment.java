package dev.spdmaker.bridge;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Pixmap;
import com.shatteredpixel.shatteredpixeldungeon.scenes.TitleScene;
import com.watabou.noosa.Game;
import com.watabou.noosa.Scene;
import dev.spdmaker.bridge.ui.ModsScene;
import dev.spdmaker.lua.LuaMods;

/** Render-lane validation and publication of local Lua revisions. */
public final class LuaDevelopment {
    private static final LuaMods.RenderThread RENDERER = new LuaMods.RenderThread() {
        @Override public void post(Runnable task) { Gdx.app.postRunnable(task); }
        @Override public void validatePng(byte[] bytes) { new Pixmap(bytes, 0, bytes.length).dispose(); }
        @Override public boolean idleMenu() { return Game.scene() instanceof TitleScene || Game.scene() instanceof ModsScene; }
        @Override public void assetsChanged(boolean texturesChanged, boolean audioChanged) {
            if (texturesChanged) AssetTextures.refreshLive();
            if (audioChanged) AssetAudio.refresh();
        }
    };

    private LuaDevelopment() { }

    public static void sceneCreated(Scene scene) { LuaMods.connect(RENDERER); }
}
