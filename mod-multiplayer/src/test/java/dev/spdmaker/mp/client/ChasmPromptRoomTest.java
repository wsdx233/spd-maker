package dev.spdmaker.mp.client;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import com.badlogic.gdx.backends.headless.HeadlessPreferences;
import com.badlogic.gdx.files.FileHandle;
import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.desktop.DesktopPlatformSupport;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.shatteredpixel.shatteredpixeldungeon.ui.RedButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndOptions;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.Scene;
import com.watabou.utils.FileUtils;
import com.watabou.utils.GameSettings;
import com.watabou.utils.PathFinder;
import dev.spdmaker.api.Events;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.ui.MenuAccess;
import dev.spdmaker.mp.Multiplayer;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.server.DungeonWorld;
import dev.spdmaker.mp.server.RoomServer;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.*;

public final class ChasmPromptRoomTest {
    @Rule public final TemporaryFolder files = new TemporaryFolder();

    private int pit = -1, allyStep = -1;

    @Test public void guestCanDeclineOrConfirmAChasmWhileAllyPlaybackIsBacklogged() throws Throwable {
        Path root = files.newFolder().toPath();
        CompletableFuture<Void> done = new CompletableFuture<>();
        new HeadlessApplication(new ApplicationAdapter() {
            @Override public void create() {
                try { checkChasm(root); done.complete(null); }
                catch (Throwable failure) { done.completeExceptionally(failure); }
                finally { Game.instance = null; Gdx.app.exit(); }
            }
        }, new HeadlessApplicationConfiguration());
        try { done.get(20, TimeUnit.SECONDS); }
        catch (ExecutionException failure) { throw failure.getCause(); }
    }

    private void checkChasm(Path root) throws Exception {
        Game.version = "4.0.3";
        Game.versionCode = 922;
        GameSettings.set(new HeadlessPreferences(new FileHandle(root.resolve("prefs").toFile())));
        FileUtils.setDefaultFileProperties(FileType.Absolute, Files.createDirectory(root.resolve("saves")) + "/");
        SPDSettings.supportNagged(true);
        GameScene scene = new GameScene();
        Authority.markRenderThread(new Game(null, new DesktopPlatformSupport()) {{ requestedReset = false; }});
        Multiplayer.register();
        ModRuntime.load("chasm_fixture", ctx -> ctx.on(Events.ActorTurn.class, 0, event -> {
            if (!Authority.active() || event.kind != Events.ActorTurn.Kind.HERO || pit != -1) return;
            Level level = Dungeon.level;
            Hero host = Dungeon.hero;
            Hero guest = Actor.chars().stream().filter(ch -> ch instanceof Hero && ch != host)
                    .map(Hero.class::cast).findFirst().orElseThrow();
            for (int offset : PathFinder.NEIGHBOURS8) {
                int cell = guest.pos + offset;
                if (!level.insideMap(cell) || !level.adjacent(host.pos, cell) || Actor.findChar(cell) != null
                        || level.getTransition(cell) != null || !level.passable[cell] || level.solid[cell]) continue;
                if (pit == -1) {
                    pit = cell;
                    Level.set(pit, Terrain.CHASM);
                } else {
                    allyStep = cell;
                    break;
                }
            }
            assertTrue("fixture needs a pit and a walkable cell adjacent to both heroes", pit >= 0 && allyStep >= 0);
        }), path -> null);
        ModRuntime.freeze();

        try (RoomServer server = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false,
                Game.version, 1, Wire.Mode.GROUP, DungeonWorld.CombatMode.FLOW);
             RoomClient host = new RoomClient(null, Game.version, "Host", 0, server);
             RoomClient guest = new RoomClient(URI.create("tcp://127.0.0.1:" + server.address().getPort()),
                     Game.version, "Guest", 1)) {
            until(server, host, guest, () -> host.joined() && guest.joined());
            host.start();
            until(server, host, guest, () -> host.deciding() && guest.deciding() && guest.mirror() != null);
            int origin = host.member().cell;
            host.action(Wire.Command.WAIT, 0);
            until(server, host, guest, () -> pit >= 0 && Byte.toUnsignedInt(guest.snapshot().tiles[pit]) == Terrain.CHASM
                    && guest.mirror().revision == guest.snapshot().revision && !guest.presentationPending());

            NativeRoom room = new NativeRoom(guest, revision -> {});
            NativePlay.begin(room);
            room.installFloor(guest.mirror(), guest.run(), false);
            field(Game.class, "scene").set(Game.instance, scene);
            field(GameScene.class, "scene").set(null, scene);
            Game.width = Game.height = 320;
            PixelScene.defaultZoom = 1;
            Camera.main = PixelScene.uiCamera = new Camera(0, 0, 320, 320, 1);
            DungeonTilemap map = new DungeonTilemap(Assets.Interfaces.TOOLBAR) {
                @Override protected int getTileVisual(int pos, int tile, boolean flat) { return tile; }
            };
            map.camera = Camera.main;
            CellSelector selector = new CellSelector(map);
            field(GameScene.class, "cellSelector").set(null, selector);
            NativePlay.SceneAccess access = (NativePlay.SceneAccess) scene;
            Method syncHud = method(NativeRoom.class, "syncHudContents", NativePlay.SceneAccess.class);
            try {
                Dungeon.hero.handle(pit);
                until(server, host, guest, () -> guest.prompt() != null && guest.deciding());
                assertEquals(Wire.PromptKind.OPTIONS, guest.prompt().kind);
                assertEquals(Wire.Activity.PROMPT, guest.member().activity);
                assertNull(host.prompt());

                // Leave the ally's newly delivered motion in the guest's visual queue.
                int before = guest.mirror().revision;
                host.nativeCell(allyStep);
                until(server, host, guest, () -> host.member().cell == allyStep && guest.mirror().revision > before);
                assertTrue(room.partyPlaybackPending());
                syncHud.invoke(room, access);
                clickChoice(access.topWindow(), 1);
                until(server, host, guest, () -> guest.prompt() == null && guest.deciding() && !guest.presentationPending());
                assertEquals(1, guest.snapshot().depth);
                syncHud.invoke(room, access);
                assertNull(access.topWindow());

                room.installFloor(guest.mirror(), guest.run(), false);
                Dungeon.hero.handle(pit);
                until(server, host, guest, () -> guest.prompt() != null && guest.deciding());
                syncHud.invoke(room, access);
                Window shown = access.topWindow();
                int second = guest.mirror().revision;
                host.nativeCell(origin);
                until(server, host, guest, () -> host.member().cell == origin && guest.mirror().revision > second);
                assertTrue(room.partyPlaybackPending());
                syncHud.invoke(room, access);
                assertSame(shown, access.topWindow());
                clickChoice(shown, 0);
                until(server, host, guest, () -> guest.member().decision == Wire.Decision.READY);
                host.action(Wire.Command.WAIT, 0);
                until(server, host, guest, () -> guest.prompt() == null && guest.mirror().depth == 2 && host.mirror().depth == 2);
                assertNull(access.topWindow());
            } finally {
                field(GameScene.class, "scene").set(null, null);
                field(GameScene.class, "cellSelector").set(null, null);
                selector.destroy();
                map.destroy();
                NativePlay.beforeSceneCreate(new Scene());
            }
        }
    }

    private static void clickChoice(Window window, int option) throws Exception {
        assertTrue("the guest must see a confirmation window", window instanceof WndOptions);
        RedButton button = ((MenuAccess.Children) window).spdBridge$members().stream().filter(RedButton.class::isInstance)
                .map(RedButton.class::cast).skip(option).findFirst().orElseThrow();
        method(button.getClass(), "onClick").invoke(button);
    }

    private static Field field(Class<?> owner, String name) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static Method method(Class<?> owner, String name, Class<?>... types) throws Exception {
        Method method = owner.getDeclaredMethod(name, types);
        method.setAccessible(true);
        return method;
    }

    private static void until(RoomServer server, RoomClient host, RoomClient guest, BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
        do {
            server.tick(); host.tick(); guest.tick();
            assertNull(server.failure(), server.failure());
            if (guest.stopped()) throw new AssertionError(guest.status(), guest.protocolFailure());
            if (condition.getAsBoolean()) return;
            Thread.sleep(2);
        } while (System.nanoTime() < deadline);
        fail("Room did not settle: " + host.status() + " / " + guest.status());
    }
}
