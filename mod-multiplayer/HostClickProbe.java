package dev.spdmaker.mp.client;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.watabou.glscripts.Script;
import com.watabou.glwrap.Quad;
import com.watabou.glwrap.Texture;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.Group;
import com.watabou.noosa.Scene;
import com.watabou.noosa.tweeners.Tweener;
import com.watabou.utils.PointF;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.server.RoomServer;
import dev.spdmaker.mp.transport.NettyTransport;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.IntBuffer;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Actual host, wire/pack admission and native click/tweener. No socket scheduling in the measured frames. */
public final class HostClickProbe {
    public static void run() throws Exception {
        try (RoomServer server = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false, Game.version, 1L, Wire.Mode.SPLIT)) {
            URI address = URI.create("tcp://127.0.0.1:" + server.address().getPort());
            try (RoomClient rejected = new RoomClient(address, "incompatible", "Walker", 0, server)) {
                RoomScene.Session.tick(rejected, server);
                check(rejected.stopped() && rejected.status().contains("Incompatible"), "local handshake skipped version check");
            }
            try (RoomClient host = new RoomClient(address, Game.version, "Walker", 0, server)) {
                Runnable tick = () -> RoomScene.Session.tick(host, server);
                until(tick, host::joined, host);
                check(host.local() && host.leader(), "host did not join as a local player");
                List<Wire.Message> oldLog = host.messages();
                long sequence = host.messageSequence();
                host.chat("Local wire chat");
                tick.run();
                List<Wire.Message> log = host.messages();
                check(log == host.messages() && log != oldLog && host.messageSequence() == sequence + 1
                        && "Local wire chat".equals(log.get(log.size() - 1).text), "chat snapshot cache was stale or unstable");
                host.start();
                tick.run();
                check(host.playing() && host.mirror() != null, "start did not return the initial native state in one tick");
                walk(host, tick);

                int seat = host.playerId(), run = host.run(), cell = host.member().cell;
                ((NettyTransport.Peer) field(RoomClient.class, "peer").get(host)).close();
                tick.run();
                check(!host.joined() && !host.stopped() && host.mirror() == null, "lost peer retained its native baseline");
                field(RoomClient.class, "retryAt").setLong(host, System.nanoTime()); // Skip only the wall-clock retry delay.
                until(tick, () -> host.joined() && host.mirror() != null, host);
                check(host.playerId() == seat && host.run() == run && host.member().cell == cell,
                        "reconnect failed to resume the same expedition");

                try (RoomClient remote = new RoomClient(address, Game.version, "Late guest", 0)) {
                    until(() -> { remote.tick(); tick.run(); }, remote::stopped, remote);
                    check(remote.status().contains("already started"), "public TCP listener did not process the late guest");
                }
                server.close();
                host.tick();
                check(host.stopped() && !host.joined() && "Room closed".equals(host.status()), "closed host tried to reconnect");
            }
        }
        System.out.println("PASS local host: fresh and buffered native clicks start motion with zero idle frames; admission, resume and TCP listener intact");
        System.out.println("PASS solo route: native arrow during movement; rejected-cell flash draws and expires");
    }

    private static void walk(RoomClient host, Runnable sessionTick) throws Exception {
        int[] ticks = {0};
        NativeRoom room = new NativeRoom(host, () -> { ticks[0]++; sessionTick.run(); });
        Game previous = Game.instance;
        Camera camera = Camera.main;
        float elapsed = Game.elapsed, clock = Game.timeTotal;
        NativePlay.begin(room);
        try {
            Game game = new Game(null, null);
            Authority.markRenderThread(game);
            field(Game.class, "requestedReset").setBoolean(game, false);
            Camera.main = new Camera(0, 0, host.snapshot().width * 16, host.snapshot().height * 16, 1f);
            Camera.main.fullScreen = true;
            Group art = new Group();
            art.camera = Camera.main;
            room.installFloor(host.mirror(), host.run(), false);
            HeroSprite hero = new HeroSprite();
            art.add(hero);
            NativePlay.SceneAccess access = visualAccess(art);
            int start = Dungeon.hero.pos;
            int[] path = route(start);
            int round = host.snapshot().round;
            Field motion = field(CharSprite.class, "motion");
            Game.elapsed = 1f / 60;
            Dungeon.hero.handle(path[0]); // NativeHeroMixin -> controller, not a direct RoomClient.action.
            check(ticks[0] == 0 && host.snapshot().round == round, "fresh click recursively advanced the room");
            room.update(null, access);
            Tweener first = (Tweener) motion.get(hero);
            check(first != null && at(hero, start) && host.member().cell == path[0] && ticks[0] == 1,
                    "fresh click did not return a playable motion in its first update");
            Game.timeTotal += Game.elapsed;
            art.update();
            check(!at(hero, start) && !at(hero, path[0]), "fresh step did not interpolate");
            soloOverlay(host, room);

            Dungeon.hero.handle(path[1]); // Queue during the first step.
            check(ticks[0] == 1, "buffered click advanced the room from the UI callback");
            for (int i = 0; i < 20 && motion.get(hero) == first; i++) {
                room.update(null, access);
                check(host.member().cell == path[0], "buffered command was consumed before its barrier");
                Game.timeTotal += Game.elapsed;
                art.update();
            }
            check(motion.get(hero) == null && at(hero, path[0]), "first step did not land");
            int landedAt = ticks[0];
            room.update(null, access); // Exactly the first HEAD after vanilla completed the preceding tween.
            check(motion.get(hero) != null && at(hero, path[0]) && host.member().cell == path[1]
                            && ticks[0] == landedAt + 2, "buffered step had an idle update at the junction");
            Game.timeTotal += Game.elapsed;
            art.update();
            check(!at(hero, path[0]) && !at(hero, path[1]), "buffered step skipped interpolation");
        } finally {
            NativePlay.beforeSceneCreate(new Scene());
            Game.instance = previous;
            Camera.main = camera;
            Game.elapsed = elapsed;
            Game.timeTotal = clock;
        }
    }

    private static void soloOverlay(RoomClient host, NativeRoom room) throws Exception {
        Wire.Snapshot view = host.snapshot();
        check(view.members.size() == 1, "solo overlay fixture admitted a teammate");
        int unseen = 0;
        while (unseen < view.tiles.length && (view.tiles[unseen] != (byte) 255 || view.visible[unseen] != 0)) unseen++;
        check(unseen < view.tiles.length, "solo overlay fixture has no rejected cell");

        // Execute the real MapMarks draw path. Record its GL submissions without a device or shaders.
        GL20 oldGl = Gdx.gl, oldGl20 = Gdx.gl20;
        Field quadIndices = field(Quad.class, "bufferIndex");
        int oldIndices = quadIndices.getInt(null);
        float oldTime = Game.timeTotal;
        int[] draws = {0}, handles = {0};
        NativePartyOverlay.MapMarks marks = new NativePartyOverlay.MapMarks(host, room, null);
        field(NativeRoom.class, "mapMarks").set(room, marks);
        Gdx.gl = Gdx.gl20 = (GL20) Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[]{GL20.class},
                (api, method, args) -> {
                    switch (method.getName()) {
                        case "glGetShaderiv": case "glGetProgramiv": ((IntBuffer) args[2]).put(0, 1); break;
                        case "glDrawElements": draws[0]++; break;
                        default: if (method.getReturnType() == int.class) return ++handles[0];
                    }
                    return null;
                });
        try {
            marks.draw();
            int route = draws[0];
            check(route == 3, "solo draw did not submit the route shaft, outline and head: " + route);
            room.cell(unseen);
            draws[0] = 0;
            marks.draw();
            check(draws[0] == route + 1, "solo draw omitted rejected-cell feedback");
            draws[0] = 0;
            Game.timeTotal += .6f;
            marks.draw();
            check(draws[0] == route, "solo rejected-cell feedback did not expire");
        } finally {
            field(NativeRoom.class, "mapMarks").set(room, null);
            marks.destroy();
            Script.reset();
            quadIndices.setInt(null, oldIndices);
            Texture.clear();
            Gdx.gl = oldGl;
            Gdx.gl20 = oldGl20;
            Game.timeTotal = oldTime;
        }
    }

    private static int[] route(int start) {
        Level level = Dungeon.level;
        for (int a = 0; a < level.length(); a++) {
            if (!level.adjacent(start, a) || !plain(level, a)) continue;
            for (int b = 0; b < level.length(); b++) {
                if (b != start && b != a && level.adjacent(a, b) && plain(level, b)) return new int[]{a, b};
            }
        }
        throw new AssertionError("No two clear adjacent steps near the fixed-seed entrance");
    }

    private static boolean plain(Level level, int cell) {
        int tile = level.map[cell];
        return (tile == Terrain.EMPTY || tile == Terrain.EMPTY_DECO || tile == Terrain.GRASS || tile == Terrain.EMPTY_SP)
                && level.heroFOV[cell] && level.heaps.get(cell) == null && level.findMob(cell) == null;
    }

    private static NativePlay.SceneAccess visualAccess(Group art) {
        // Only stand in for the GameScene layers (no tile/fog uploads). Link the real moving sprites.
        return (NativePlay.SceneAccess) Proxy.newProxyInstance(NativePlay.SceneAccess.class.getClassLoader(),
                new Class<?>[]{NativePlay.SceneAccess.class}, (proxy, method, args) -> {
                    if (method.getName().equals("addHeap")) {
                        Heap heap = (Heap) args[0];
                        art.add(heap.sprite = new ItemSprite());
                        heap.sprite.link(heap);
                    } else if (method.getName().equals("addMob")) {
                        Mob mob = (Mob) args[0];
                        art.add(mob.sprite = mob.sprite());
                        mob.sprite.link(mob);
                    } else if (!List.of("addBlob", "rebuildCustomTiles", "updateTerrainCells", "updateFogCells",
                            "updateFeatureCells").contains(method.getName())) {
                        throw new AssertionError("Unexpected headless scene operation " + method.getName());
                    }
                    return null;
                });
    }

    private static boolean at(CharSprite hero, int cell) {
        PointF pos = hero.worldToCamera(cell);
        return Math.abs(hero.x - pos.x) < .01f && Math.abs(hero.y - pos.y) < .01f;
    }

    private static void until(Runnable tick, BooleanSupplier ready, RoomClient client) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        do {
            tick.run();
            if (ready.getAsBoolean()) return;
            if (client.stopped()) break;
            Thread.sleep(2); // Only asynchronous pack validation and the independent TCP guest.
        } while (System.nanoTime() < end);
        throw new AssertionError("Host probe failed to reach expected room state: " + client.status());
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void check(boolean result, String message) {
        if (!result) throw new AssertionError(message);
    }
}
