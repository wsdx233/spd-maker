package dev.spdmaker.mp.client;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import com.badlogic.gdx.backends.headless.HeadlessPreferences;
import com.badlogic.gdx.files.FileHandle;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.watabou.noosa.Game;
import com.watabou.utils.FileUtils;
import com.watabou.utils.GameSettings;
import com.watabou.utils.PathFinder;
import dev.spdmaker.api.Events;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.lua.LuaMods;
import dev.spdmaker.lua.LuaProxyRuntime;
import dev.spdmaker.mp.Multiplayer;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.server.RoomServer;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.*;

public final class ShadowKnifeRoomTest {
    private static final String ACTION = "SHADOW_SHOT";
    private static final String ID = "shadow_knife:knife";
    private Rat target;
    private Item authorityKnife;

    @Rule public final TemporaryFolder files = new TemporaryFolder();

    @Test public void nativeInventoryForwardsKnifeAndAuthorityPublishesTheSpentCharge() throws Throwable {
        Path root = files.newFolder().toPath();
        Path example = Path.of(System.getProperty("spd.testShadowKnife"));
        Path mod = Files.createDirectories(root.resolve("mods/shadow-knife"));
        Files.copy(example.resolve("spd.mod.json"), mod.resolve("spd.mod.json"));
        Files.copy(example.resolve("main.lua"), mod.resolve("main.lua"));
        CompletableFuture<Void> result = new CompletableFuture<>();
        new HeadlessApplication(new ApplicationAdapter() {
            @Override public void create() {
                try {
                    runRoom(root);
                    result.complete(null);
                } catch (Throwable failure) {
                    result.completeExceptionally(failure);
                } finally {
                    Gdx.app.exit();
                }
            }
        }, new HeadlessApplicationConfiguration());
        try { result.get(20, TimeUnit.SECONDS); }
        catch (ExecutionException failure) { throw failure.getCause(); }
    }

    private void runRoom(Path root) throws Exception {
        Game.version = "4.0.2";
        Game.versionCode = 922;
        GameSettings.set(new HeadlessPreferences(new FileHandle(root.resolve("prefs").toFile())));
        FileUtils.setDefaultFileProperties(FileType.Absolute, Files.createDirectory(root.resolve("saves")) + "/");
        SPDSettings.supportNagged(true);
        // Own the native input lane, without constructing any scene or loading GL.
        Game game = new Game(null, null) {{ requestedReset = false; }};
        Authority.markRenderThread(game);
        LuaMods.setReflection(true);
        Multiplayer.register();
        ModRuntime.load("room_knife_fixture", context -> context.on(Events.ItemUsed.class, 0, event -> {
            if (!ACTION.equals(event.action)) return;
            assertTrue("only the authority may use the item", Authority.active());
            assertNull("exactly one execute for one native input", target);
            authorityKnife = Dungeon.quickslot.getItem(0);
            int cell = adjacentTargetCell();
            target = new Rat();
            target.pos = cell;
            target.HP = target.HT = 80;
            target.defenseSkill = 0;
            target.state = target.PASSIVE;
            Dungeon.level.mobs.add(target);
            Actor.add(target);
            Authority.bind(target);
        }), path -> null);
        LuaMods.load(root.resolve("mods").toFile(), true, false, id -> false, Map.of("spd_lua", "1.0.0"), List.of(), Map.of());
        ModRuntime.freeze();
        assertEquals("both_required", LuaMods.multiplayerStatus("shadow_knife"));

        try (RoomServer server = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false, Game.version, 0x51dL, Wire.Mode.SPLIT);
             RoomClient client = new RoomClient(URI.create("tcp://127.0.0.1:" + server.address().getPort()), Game.version, "Tester", 0, server)) {
            tickUntil(server, client, client::joined);
            assertEquals(0, client.sharedLuaCount());
            client.start();
            tickUntil(server, client, () -> client.mirror() != null && client.deciding());
            NativeRoom room = new NativeRoom(client, revision -> {});
            NativePlay.begin(room);
            try {
                room.installFloor(client.mirror(), client.run(), false);
                Item knife = Dungeon.quickslot.getItem(0);
                assertEquals(ID, LuaProxyRuntime.classId(knife));
                assertTrue(LuaProxyRuntime.isMirror((LuaProxyRuntime.Instance) knife));
                assertEquals("2 charges", knife.status());
                assertEquals(ACTION, knife.defaultAction());
                assertTrue(knife.actions(Dungeon.hero).contains(ACTION));

                knife.execute(Dungeon.hero, ACTION);
                assertNull("no local execution", target);
                tickUntil(server, client, () -> client.prompt() != null && client.deciding());
                assertNotSame(knife, authorityKnife);
                assertEquals(Wire.PromptKind.CELL, client.prompt().kind);
                assertEquals("Choose a target for Shadow Knife", client.prompt().title);
                assertEquals("2 charges", knife.status());
                int before = client.mirror().revision;
                client.respond(client.prompt(), target.pos + 1);
                tickUntil(server, client, () -> client.prompt() == null && client.mirror().revision > before);
                room.installFloor(client.mirror(), client.run(), false);
                assertEquals("1 charges", Dungeon.quickslot.getItem(0).status());
                assertTrue("virtual missile damaged a live authority mob", target.HP < 80 && target.HP > 0);
            } finally {
                NativePlay.beforeSceneCreate(null);
            }
        } finally {
            Game.instance = null;
        }
    }

    private static int adjacentTargetCell() {
        for (int offset : PathFinder.NEIGHBOURS4) {
            int cell = Dungeon.hero.pos + offset;
            if (Dungeon.level.insideMap(cell) && Dungeon.level.passable[cell] && Actor.findChar(cell) == null) return cell;
        }
        throw new AssertionError("Seed requires an empty tile adjacent to the starting hero");
    }

    private static void tickUntil(RoomServer server, RoomClient client, BooleanSupplier condition) {
        for (int i = 0; i < 60; i++) {
            client.tick();
            server.tick();
            client.tick();
            assertNull(server.failure(), server.failure());
            if (condition.getAsBoolean()) return;
            assertFalse(client.status(), client.stopped());
        }
        fail("Room did not reach expected state: " + client.status());
    }
}
