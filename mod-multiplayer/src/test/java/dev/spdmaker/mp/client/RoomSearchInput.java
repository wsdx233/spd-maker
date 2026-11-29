package dev.spdmaker.mp.client;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.QuickSlot;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.shatteredpixel.shatteredpixeldungeon.ui.QuickSlotButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Toolbar;
import com.watabou.gltextures.TextureCache;
import com.watabou.noosa.BitmapText;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.Scene;
import dev.spdmaker.bridge.NativePlay;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

/** Drives the woven toolbar and cell listener without creating a rendering backend. */
final class RoomSearchInput {
    static void verify() throws Exception {
        List<String> sent = new ArrayList<>();
        NativePlay.Controller controller = (NativePlay.Controller) Proxy.newProxyInstance(
                NativePlay.class.getClassLoader(), new Class<?>[]{NativePlay.Controller.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "cancel": return false;
                        case "search": sent.add("search"); break;
                        case "cell": sent.add("cell:" + args[0]); break;
                        case "releaseAssets": break;
                        default: throw new AssertionError(method.getName());
                    }
                    return null;
                });
        Field sceneField = field(Game.class, "scene");
        Scene previousScene = Game.scene();
        Camera previousCamera = Camera.main, previousUi = PixelScene.uiCamera;
        BitmapText.Font previousFont = PixelScene.pixelFont;
        NativePlay.begin(controller);
        try {
            sceneField.set(Game.instance, new GameScene()); // No GameScene.create: no layers or GL.
            Camera.main = PixelScene.uiCamera = new Camera(0, 0, 320, 240, 1);
            PixelScene.pixelFont = BitmapText.Font.colorMarked(TextureCache.get(Assets.Fonts.PIXELFONT), 0, BitmapText.Font.LATIN_FULL);
            QuickSlotButton.reset();
            Dungeon.hero = new Hero();
            Dungeon.hero.ready = true;
            Dungeon.quickslot = new QuickSlot();
            DungeonTilemap map = new DungeonTilemap(Assets.Interfaces.TOOLBAR) {
                @Override protected int getTileVisual(int pos, int tile, boolean flat) { return tile; }
            };
            map.camera = Camera.main;
            CellSelector selector = new CellSelector(map);
            field(GameScene.class, "cellSelector").set(null, selector);
            Toolbar toolbar = new Toolbar();
            try {
                Object search = field(Toolbar.class, "btnSearch").get(toolbar);
                Method click = search.getClass().getDeclaredMethod("onClick");
                click.setAccessible(true);
                GameScene.ready();
                CellSelector.Listener defaultListener = selector.listener;
                click.invoke(search);
                assertTrue(toolbar.examining);
                assertNotSame(defaultListener, selector.listener);
                assertTrue(sent.isEmpty());
                click.invoke(search);
                assertFalse(toolbar.examining);
                assertSame(defaultListener, selector.listener);
                selector.listener.onSelect(42);
                assertEquals(List.of("search", "cell:42"), sent);
            } finally {
                toolbar.destroy();
                selector.destroy();
                map.destroy();
            }
        } finally {
            NativePlay.beforeSceneCreate(new Scene());
            sceneField.set(Game.instance, previousScene);
            Camera.main = previousCamera;
            PixelScene.uiCamera = previousUi;
            PixelScene.pixelFont = previousFont;
        }
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
