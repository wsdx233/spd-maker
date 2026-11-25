package dev.spdmaker.mp.client;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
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
import com.watabou.noosa.tweeners.PosTweener;
import com.watabou.noosa.tweeners.Tweener;
import com.watabou.utils.PointF;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.server.LateFloorProbe;
import dev.spdmaker.mp.server.RoomServer;
import dev.spdmaker.mp.transport.NettyTransport;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.IntBuffer;
import java.util.ArrayList;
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
                walk(host, server);
                automaticWalk(host, server);
                slicedTurn(host, server);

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
        partyReconnect();
        System.out.println("PASS local host: fresh and buffered native clicks start motion with zero idle frames; admission, resume and TCP listener intact");
        System.out.println("PASS solo route: moving shaft and head reuse their mesh; rejected-cell flash draws and expires");
    }

    private static void slicedTurn(RoomClient host, RoomServer server) throws Exception {
        Method tick = RoomServer.class.getDeclaredMethod("tick", int.class, long.class);
        tick.setAccessible(true);
        var hero = Dungeon.hero;
        var level = Dungeon.level;
        Wire.Snapshot before = host.snapshot();
        MirrorState baseline = host.mirror();
        int cell = host.member().cell;
        host.action(Wire.Command.WAIT, 0);
        int slices = 0;
        do {
            // An expired slice still completes one indivisible unit of work.
            tick.invoke(server, baseline.revision, System.nanoTime() - 1);
            host.tick();
            check(Dungeon.hero == hero && Dungeon.level == level && !Authority.active(),
                    "a suspended tick left room statics mounted");
            if (server.localTurnPending()) {
                check(host.snapshot() == before && host.mirror() == baseline, "a partial turn escaped to the host");
            }
            check(++slices < 128, "the sliced turn failed to make progress");
        } while (server.localTurnPending());
        check(slices > 1 && host.snapshot().revision == before.revision + 1 && host.snapshot().round > before.round
                && host.member().cell == cell, "the sliced wait was lost or published twice");
        System.out.printf("PASS host slices: settled one WAIT across %d slices without a partial publication%n", slices);
    }

    private static void partyReconnect() throws Exception {
        try (RoomServer server = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false, Game.version, 1L, Wire.Mode.GROUP)) {
            URI address = URI.create("tcp://127.0.0.1:" + server.address().getPort());
            try (RoomClient host = new RoomClient(address, Game.version, "Host", 0, server)) {
                Runnable hostTick = () -> RoomScene.Session.tick(host, server);
                until(hostTick, host::joined, host);
                try (RoomClient guest = new RoomClient(address, Game.version, "Guest", 1)) {
                    Runnable tick = () -> { guest.tick(); hostTick.run(); };
                    until(tick, guest::joined, guest);
                    host.start();
                    until(tick, () -> guest.mirror() != null, guest);
                    resumeWithVisibleTeammate(guest, host, tick);
                }
            }
        }
        System.out.println("PASS two-seat TCP reconnect: same run and floor, visible teammate sprite restored");
    }

    private static void resumeWithVisibleTeammate(RoomClient guest, RoomClient host, Runnable tick) throws Exception {
        NativeRoom room = new NativeRoom(guest, revision -> tick.run());
        Game previous = Game.instance;
        Camera camera = Camera.main;
        boolean noFade = PixelScene.noFade;
        Group oldArt = new Group(), newArt = new Group();
        NativePlay.begin(room);
        try {
            Game game = new Game(null, null);
            Authority.markRenderThread(game);
            field(Game.class, "requestedReset").setBoolean(game, false);
            oldArt.camera = newArt.camera = Camera.main = new Camera(0, 0, 320, 240, 1f);
            int seat = guest.playerId(), run = guest.run();
            room.installFloor(guest.mirror(), run, false);
            int depth = Dungeon.depth, branch = Dungeon.branch;
            oldArt.add(new HeroSprite());
            NativeMirror mirror = (NativeMirror) field(NativeRoom.class, "objects").get(room);
            NativePlay.SceneAccess access = visualAccess(oldArt);
            mirror.update(guest.mirror(), access);
            HeroSprite original = mirror.partySprite(host.playerId());
            check(original != null && original.isVisible(), "the teammate was not in sight before reconnect");

            ((NettyTransport.Peer) field(RoomClient.class, "peer").get(guest)).close();
            Runnable update = () -> room.update(null, access);
            until(update, () -> guest.mirror() == null, guest);
            field(RoomClient.class, "retryAt").setLong(guest, System.nanoTime());
            until(update, () -> guest.joined() && guest.mirror() != null, guest);
            check(Game.switchingScene() && !room.leaving(), "the resumed baseline did not replace the interrupted projection");

            // Exercise the actual scene-switch callback; only the GL layers are substituted.
            oldArt.destroy();
            Game.SceneChangeCallback install = (Game.SceneChangeCallback) field(Game.class, "onChange").get(game);
            install.beforeCreate();
            newArt.add(new HeroSprite());
            mirror.update(guest.mirror(), visualAccess(newArt));
            HeroSprite restored = mirror.partySprite(host.playerId());
            check(guest.playerId() == seat && guest.run() == run && Dungeon.depth == depth && Dungeon.branch == branch,
                    "the reconnect changed seats, run or floor");
            check(restored != null && restored != original && restored.parent == newArt && restored.isVisible()
                            && restored.ch.sprite == restored && at(restored, host.member().cell),
                    "the native teammate sprite was missing after reconnect without a floor change");
        } finally {
            oldArt.destroy();
            newArt.destroy();
            NativePlay.beforeSceneCreate(new Scene());
            Game.instance = previous;
            Camera.main = camera;
            PixelScene.noFade = noFade;
        }
    }

    private static void walk(RoomClient host, RoomServer server) throws Exception {
        int[] ticks = {0};
        NativeRoom room = new NativeRoom(host, revision -> {
            ticks[0]++;
            RoomScene.Session.tick(host, server, revision);
        });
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
            room.finishUpdate(access);
            check(!at(hero, start) && !at(hero, path[0]), "fresh step did not interpolate");
            soloOverlay(host, room, hero, (PosTweener) first, path[1]);

            Dungeon.hero.handle(path[1]); // Queue during the first step.
            check(ticks[0] == 1, "buffered click advanced the room from the UI callback");
            for (int i = 0; i < 20 && motion.get(hero) == first; i++) {
                room.update(null, access);
                check(host.member().cell == path[0], "buffered command was consumed before its barrier");
                Game.timeTotal += Game.elapsed;
                art.update();
                room.finishUpdate(access);
            }
            check(motion.get(hero) == null && at(hero, path[0]), "first step did not land");
            int landedAt = ticks[0];
            room.update(null, access); // Exactly the first HEAD after vanilla completed the preceding tween.
            check(motion.get(hero) != null && at(hero, path[0]) && host.member().cell == path[1]
                            && ticks[0] == landedAt + 1, "buffered step missed its first junction tick or ticked twice");
            Game.timeTotal += Game.elapsed;
            art.update();
            room.finishUpdate(access);
            check(!at(hero, path[0]) && !at(hero, path[1]), "buffered step skipped interpolation");
        } finally {
            NativePlay.beforeSceneCreate(new Scene());
            Game.instance = previous;
            Camera.main = camera;
            Game.elapsed = elapsed;
            Game.timeTotal = clock;
        }
    }

    private static void automaticWalk(RoomClient host, RoomServer server) throws Exception {
        int[] ends = LateFloorProbe.prepareFastStride(server, host.playerId());
        host.action(Wire.Command.WAIT, 0); // Publish the authoritative fixture before linking the sprite.
        RoomScene.Session.tick(host, server);
        check(host.member().cell == ends[0] && !host.snapshot().combat, "pace fixture did not start in a clear corridor");

        Game previous = Game.instance;
        Camera camera = Camera.main;
        float elapsed = Game.elapsed, clock = Game.timeTotal;
        Group art = new Group();
        NativeRoom room = new NativeRoom(host, revision -> RoomScene.Session.tick(host, server, revision));
        NativePlay.begin(room);
        try {
            Game game = new Game(null, null);
            Authority.markRenderThread(game);
            field(Game.class, "requestedReset").setBoolean(game, false);
            art.camera = Camera.main = new Camera(0, 0, 320, 240, 1f);
            room.installFloor(host.mirror(), host.run(), false);
            HeroSprite hero = new HeroSprite();
            art.add(hero);
            NativePlay.SceneAccess access = visualAccess(art);
            Field motion = field(CharSprite.class, "motion");
            followRoute(host, room, access, art, hero, motion, ends[1], 90);
            followRoute(host, room, access, art, hero, motion, ends[0], 120);
        } finally {
            art.destroy();
            NativePlay.beforeSceneCreate(new Scene());
            Game.instance = previous;
            Camera.main = camera;
            Game.elapsed = elapsed;
            Game.timeTotal = clock;
        }
    }

    private static void followRoute(RoomClient host, NativeRoom room, NativePlay.SceneAccess access,
                                    Group art, HeroSprite hero, Field motion, int target, int hz) throws Exception {
        long[] jitter = {-1_700_000L, 500_000L, 1_400_000L, -600_000L, 1_600_000L, -1_500_000L};
        int start = host.member().cell, steps = 0, frames = 0;
        Dungeon.hero.handle(target); // One click; the server must continue the entire route.
        long next = System.nanoTime();
        while ((host.member().cell != target || motion.get(hero) != null) && frames < 150) {
            long frameNanos = 1_000_000_000L / hz + jitter[frames % jitter.length];
            // Inject one wall-time hitch during playback, in addition to ordinary variable vsync intervals.
            next += frameNanos + (frames == 1 ? TimeUnit.MILLISECONDS.toNanos(90) : 0);
            for (long wait; (wait = next - System.nanoTime()) > 0;) TimeUnit.NANOSECONDS.sleep(wait);
            Game.elapsed = frameNanos / 1_000_000_000f;
            Game.timeTotal += Game.elapsed;
            int priorCell = host.member().cell;
            Tweener prior = (Tweener) motion.get(hero);
            float oldX = hero.x;
            room.update(null, access);
            Tweener active = (Tweener) motion.get(hero);
            check(active != null, hz + " Hz: idle update between automatic strides at " + priorCell);
            if (prior == null) {
                check(host.member().cell == priorCell + Integer.signum(target - start), "automatic route skipped a cell");
                check(Math.abs(active.interval - .1f / 1.5f) < .00001f && host.visualBacklog() == 1,
                        hz + " Hz: playback rate or backlog changed at a stride junction");
                steps++;
            } else {
                check(active == prior && host.member().cell == priorCell, hz + " Hz: wall clock advanced a live stride");
            }
            art.update();
            room.finishUpdate(access);
            boolean stillMoving = motion.get(hero) != null;
            check(room.partyPlaybackPending() == stillMoving && host.member().cell == priorCell
                            + (prior == null ? Integer.signum(target - start) : 0),
                    hz + " Hz: landing failed to commit at frame end or advanced the next turn before HEAD");
            check((hero.x - oldX) * Integer.signum(target - start) > 0, hz + " Hz: duplicate position on a walking frame");
            frames++;
        }
        check(steps == Math.abs(target - start) && host.member().cell == target && at(hero, target), "automatic route did not finish");
        System.out.printf("PASS local auto-walk: %d Hz, %d strides / %d frames, 1.5x speed, landing commits separate from turns, no idle updates or rate changes%n",
                hz, steps, frames);
    }

    private static void soloOverlay(RoomClient host, NativeRoom room, HeroSprite hero, PosTweener motion, int next) throws Exception {
        Wire.Snapshot view = host.snapshot();
        check(view.members.size() == 1, "solo overlay fixture admitted a teammate");
        int unseen = 0;
        while (unseen < view.tiles.length && (view.tiles[unseen] != (byte) 255 || view.visible[unseen] != 0)) unseen++;
        check(unseen < view.tiles.length, "solo overlay fixture has no rejected cell");

        // Extend the real one-step preview with a disclosed next cell without changing host cadence.
        Wire.Member member = view.members.get(0);
        Wire.Member continuing = new Wire.Member(member.id, member.name, member.depth, member.branch, member.cell,
                member.hp, member.maxHp, member.level, member.heroClass, member.armorTier, member.effects,
                member.decision, member.waitRounds, member.color, new Wire.Intent(Wire.IntentKind.MOVE, next, "", 1, List.of(next)));
        Wire.Snapshot extended = new Wire.Snapshot(view.revision, view.round, view.depth, view.branch, view.mode,
                view.stair, view.width, view.height, view.combat, view.remainingMillis, view.tiles, view.entities,
                view.inventory, view.theme, view.visible, List.of(continuing));
        Field snapshot = field(RoomClient.class, "snapshot");
        PointF oldPosition = hero.point();

        // Execute the real MapMarks draw path. Record its GL submissions without a device or shaders.
        GL20 oldGl = Gdx.gl, oldGl20 = Gdx.gl20;
        Field quadIndices = field(Quad.class, "bufferIndex");
        int oldIndices = quadIndices.getInt(null);
        float oldTime = Game.timeTotal;
        List<Integer> draws = new ArrayList<>();
        int[] writes = new int[2]; // Whole/partial GL_ARRAY_BUFFER uploads (not shared quad indices).
        int modelUniform = Integer.MAX_VALUE;
        int[] modelWrites = {0};
        float[] modelValues = new float[3]; // Shaft start x/y, then the head's along-axis scale.
        int[] handles = {0};
        NativePartyOverlay.MapMarks marks = new NativePartyOverlay.MapMarks(host, room, null);
        field(NativeRoom.class, "mapMarks").set(room, marks);
        Gdx.gl = Gdx.gl20 = (GL20) Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[]{GL20.class},
                (api, method, args) -> {
                    switch (method.getName()) {
                        case "glGetShaderiv": case "glGetProgramiv": ((IntBuffer) args[2]).put(0, 1); break;
                        case "glGetUniformLocation": return "uModel".equals(args[1]) ? modelUniform : ++handles[0];
                        case "glUniformMatrix4fv":
                            if ((Integer) args[0] == modelUniform) {
                                float[] model = (float[]) args[3];
                                if (modelWrites[0]++ == 0) {
                                    modelValues[0] = model[0];
                                    modelValues[1] = model[1];
                                } else if (modelWrites[0] == 2) {
                                    modelValues[2] = (float) Math.hypot(model[0], model[1]);
                                }
                            }
                            break;
                        case "glDrawElements": draws.add((Integer) args[1]); break;
                        case "glBufferData":
                            if ((Integer) args[0] == GL20.GL_ARRAY_BUFFER) writes[0]++;
                            break;
                        case "glBufferSubData":
                            if ((Integer) args[0] == GL20.GL_ARRAY_BUFFER) writes[1]++;
                            break;
                        default: if (method.getReturnType() == int.class) return ++handles[0];
                    }
                    return null;
                });
        try {
            snapshot.set(host, extended);
            List<Integer> twoSegments = List.of(5 * Quad.SIZE, 2 * Quad.SIZE, Quad.SIZE);
            checkRouteFrame(marks, draws, writes, twoSegments, 2, "initial two-segment shaft and head");
            for (float progress : new float[]{.25f, .58f, .81f, .94f}) {
                hero.point(PointF.inter(motion.start, motion.end, progress));
                checkRouteFrame(marks, draws, writes, twoSegments, 0, "two-segment route at " + progress);
            }

            snapshot.set(host, view);
            hero.point(oldPosition);
            List<Integer> lastLeg = List.of(3 * Quad.SIZE, Quad.SIZE, Quad.SIZE);
            checkRouteFrame(marks, draws, writes, lastLeg, 1, "change to the final segment");
            float firstX = 0, firstY = 0, firstHeadScale = 0;
            for (float progress : new float[]{.25f, .58f, .81f, .94f}) {
                hero.point(PointF.inter(motion.start, motion.end, progress));
                modelWrites[0] = 0;
                checkRouteFrame(marks, draws, writes, lastLeg, 0, "shortening final segment at " + progress);
                check(modelWrites[0] == 2, "missing shaft/head transforms at " + progress);
                if (progress == .25f) {
                    firstX = modelValues[0];
                    firstY = modelValues[1];
                    firstHeadScale = modelValues[2];
                }
            }
            check(firstX != modelValues[0] || firstY != modelValues[1], "final shaft start did not follow the sprite");
            check(modelValues[2] < firstHeadScale, "final head did not shrink near the goal");

            hero.point(oldPosition);
            room.cell(unseen);
            checkRouteFrame(marks, draws, writes, List.of(3 * Quad.SIZE, Quad.SIZE, Quad.SIZE, Quad.SIZE), 1,
                    "rejected cell added one quad");
            Game.timeTotal += .6f;
            checkRouteFrame(marks, draws, writes, lastLeg, 0, "rejected cell expired");
        } finally {
            snapshot.set(host, view);
            hero.point(oldPosition);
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

    private static void checkRouteFrame(NativePartyOverlay.MapMarks marks, List<Integer> draws, int[] writes,
                                        List<Integer> expected, int uploads, String label) {
        draws.clear();
        writes[0] = writes[1] = 0;
        marks.draw();
        check(draws.equals(expected), label + ": unexpected draw sizes " + draws);
        check(writes[0] + writes[1] == uploads,
                label + ": expected " + uploads + " vertex uploads, got glBufferData=" + writes[0]
                        + ", glBufferSubData=" + writes[1]);
    }

    private static int[] route(int start) {
        Level level = Dungeon.level;
        int[] straight = null;
        for (int a = 0; a < level.length(); a++) {
            if (!level.adjacent(start, a) || !plain(level, a)) continue;
            for (int b = 0; b < level.length(); b++) {
                if (b == start || b == a || !level.adjacent(a, b) || !plain(level, b)) continue;
                if (b - a != a - start) return new int[]{a, b};
                if (straight == null) straight = new int[]{a, b};
            }
        }
        if (straight != null) return straight;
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
                    } else if (method.getName().equals("addAlly")) {
                        art.add((HeroSprite) args[0]);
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
