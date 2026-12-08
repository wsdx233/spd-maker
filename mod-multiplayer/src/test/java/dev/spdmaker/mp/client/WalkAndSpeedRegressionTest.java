package dev.spdmaker.mp.client;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import com.badlogic.gdx.backends.headless.HeadlessPreferences;
import com.badlogic.gdx.files.FileHandle;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.watabou.noosa.Game;
import com.watabou.noosa.Visual;
import com.watabou.utils.FileUtils;
import com.watabou.utils.GameSettings;
import com.watabou.utils.PathFinder;
import com.watabou.utils.PointF;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.bridge.RoomStepTweener;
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
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.*;

public final class WalkAndSpeedRegressionTest {
    @Rule public final TemporaryFolder files = new TemporaryFolder();

    @Test public void singleHostFlowSpeedAndSimultaneousWalking() throws Throwable {
        Path root = files.newFolder().toPath();
        CompletableFuture<Void> result = new CompletableFuture<>();
        new HeadlessApplication(new ApplicationAdapter() {
            @Override public void create() {
                try {
                    runScenario(root);
                    result.complete(null);
                } catch (Throwable failure) {
                    result.completeExceptionally(failure);
                } finally {
                    Gdx.app.exit();
                }
            }
        }, new HeadlessApplicationConfiguration());
        try { result.get(25, TimeUnit.SECONDS); }
        catch (ExecutionException failure) { throw failure.getCause(); }
    }

    private void runScenario(Path root) throws Exception {
        Game.version = "4.0.3";
        Game.versionCode = 922;
        GameSettings.set(new HeadlessPreferences(new FileHandle(root.resolve("prefs").toFile())));
        FileUtils.setDefaultFileProperties(FileType.Absolute, Files.createDirectory(root.resolve("saves")) + "/");
        SPDSettings.supportNagged(true);
        Game game = new Game(null, null) {{ requestedReset = false; }};
        Authority.markRenderThread(game);
        Multiplayer.register();
        ModRuntime.freeze();

        try {
            verifyTweenerOverrunCarry();
            verifySoloHostWalkAndCombat();
            verifyTwoPlayerSimultaneousFlowWalk();
        } finally {
            Game.instance = null;
        }
    }

    private void verifyTweenerOverrunCarry() {
        Visual sprite = new Visual(0, 0, 16, 16);
        RoomStepTweener first = new RoomStepTweener(sprite, new PointF(16, 0), 0.10f);
        Game.elapsed = 0.03f;
        RoomStepTweener.beginFrame();
        first.update(); // 0.03
        assertEquals(0.07f, first.remaining(), 0.001f);
        RoomStepTweener.beginFrame();
        first.update(); // 0.06
        RoomStepTweener.beginFrame();
        first.update(); // 0.09
        RoomStepTweener.beginFrame();
        first.update(); // 0.09 + 0.03 -> completes with 0.02s overrun
        assertEquals(0.02f, first.overrun(), 0.001f);
        assertEquals(0f, first.remaining(), 0.001f);

        RoomStepTweener next = new RoomStepTweener(sprite, new PointF(32, 0), 0.10f);
        next.seedElapsed(first.overrun());
        assertEquals(0.08f, next.remaining(), 0.001f);
    }

    private void verifySoloHostWalkAndCombat() throws Exception {
        RoomClient host = null;
        try (RoomServer server = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false,
                Game.version, 0x1234L, Wire.Mode.GROUP, DungeonWorld.CombatMode.FLOW)) {
            URI uri = URI.create("tcp://127.0.0.1:" + server.address().getPort());
            host = new RoomClient(uri, Game.version, "Host", 0, server);
            RoomClient fHost = host;
            tickUntil(server, List.of(host), fHost::joined);
            host.start();
            tickUntil(server, List.of(host), () -> fHost.mirror() != null && fHost.deciding());

            int startPos = host.member().cell;
            int target = pickWalkTarget(host.snapshot(), startPos, 3, 6);
            assertTrue("Expected walkable target", target >= 0);

            host.nativeCell(target);
            int lastRev = host.mirror().revision;
            int steps = 0;
            for (int tick = 0; tick < 40 && host.member().cell != target; tick++) {
                host.tick();
                server.tick(host.mirror().revision);
                host.tick();
                if (host.mirror().revision != lastRev) {
                    MirrorState m = host.mirror();
                    for (MirrorState.EffectFrame ef : m.effectsAfter(lastRev)) {
                        for (RoomEffects.Event ev : ef.cues(host.snapshot().visible.length)) {
                            if (ev.kind == RoomEffects.Kind.MOVE) {
                                assertEquals("Solo hero move speed must be 1x", 1.0f, ev.first, 0.001f);
                            }
                        }
                    }
                    lastRev = m.revision;
                    steps++;
                }
                Thread.sleep(2);
            }
            assertEquals(target, host.member().cell);
            assertTrue("Expected multi-tile walk (>= 3 steps)", steps >= 3);
        } finally {
            if (host != null) host.close();
        }

        // Verify solo FLOW combat uses exact 1:1 vanilla turn speed and does not freeze sleeping mobs.
        try (DungeonWorld flowWorld = new DungeonWorld(
                List.of(new DungeonWorld.Seat(1, "Host", 0)),
                0x5555L, Wire.Mode.GROUP, DungeonWorld.CombatMode.FLOW)) {
            Field playersF = DungeonWorld.class.getDeclaredField("players");
            playersF.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<Integer, ?> pMap = (Map<Integer, ?>) playersF.get(flowWorld);
            Object p1 = pMap.get(1);
            Field heroF = p1.getClass().getDeclaredField("hero");
            heroF.setAccessible(true);
            Hero hero = (Hero) heroF.get(p1);
            Field floorF = p1.getClass().getDeclaredField("floor");
            floorF.setAccessible(true);
            Object floor = floorF.get(p1);
            Field levelF = floor.getClass().getDeclaredField("level");
            levelF.setAccessible(true);
            Level level = (Level) levelF.get(floor);
            Field depthF = floor.getClass().getDeclaredField("depth");
            depthF.setAccessible(true);
            Field branchF = floor.getClass().getDeclaredField("branch");
            branchF.setAccessible(true);
            int fDepth = depthF.getInt(floor), fBranch = branchF.getInt(floor);
            Field authF = DungeonWorld.class.getDeclaredField("authority");
            authF.setAccessible(true);
            Authority auth = (Authority) authF.get(flowWorld);
            Method mountM = DungeonWorld.class.getDeclaredMethod("mount", floor.getClass());
            mountM.setAccessible(true);
            Method resolveM = DungeonWorld.class.getDeclaredMethod("resolve", floor.getClass(), Map.class, boolean.class);
            resolveM.setAccessible(true);

            Rat hunter = new Rat();
            Rat sleeper = new Rat();
            hunter.HT = hunter.HP = 200;
            sleeper.HT = sleeper.HP = 200;
            hero.HT = hero.HP = 200;
            try (Authority.Scope s1 = auth.enter();
                 Authority.Scope s2 = (Authority.Scope) mountM.invoke(flowWorld, floor)) {
                int[] cells = new int[]{-1, -1};
                int found = 0;
                for (int off : PathFinder.NEIGHBOURS8) {
                    int c = hero.pos + off;
                    if (level.passable[c] && Actor.findChar(c) == null) {
                        cells[found++] = c;
                        if (found == 2) break;
                    }
                }
                assertEquals(2, found);
                hunter.pos = cells[0];
                hunter.state = hunter.HUNTING;
                level.mobs.add(hunter);
                Authority.bind(hunter);
                Actor.add(hunter);

                sleeper.pos = cells[1];
                sleeper.state = sleeper.SLEEPING;
                level.mobs.add(sleeper);
                Authority.bind(sleeper);
                Actor.add(sleeper);
            }

            for (int t = 1; t <= 4; t++) {
                resolveM.invoke(flowWorld, floor, Map.of(1,
                        new Wire.Action(t, fDepth, fBranch, Wire.Command.NATIVE_CELL, hunter.pos)), false);
                try (Authority.Scope s1 = auth.enter();
                     Authority.Scope s2 = (Authority.Scope) mountM.invoke(flowWorld, floor)) {
                    assertEquals((float) t, ((Authority.ActorAccess) hero).authorityTime(), 0.001f);
                    assertEquals((float) t, ((Authority.ActorAccess) hunter).authorityTime(), 0.001f);
                    assertEquals((float) t, ((Authority.ActorAccess) sleeper).authorityTime(), 0.001f);
                }
            }
        }
    }

    private void verifyTwoPlayerSimultaneousFlowWalk() throws Exception {
        // Verify 2 players walking simultaneously in FLOW mode share 1 world advance (1x mob speed, not 2x)
        // and both MOVE cues land in the same revision when coalesced by RoomServer.
        RoomClient host = null, guest = null;
        try (RoomServer server = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false,
                Game.version, 0x2468L, Wire.Mode.GROUP, DungeonWorld.CombatMode.FLOW)) {
            URI uri = URI.create("tcp://127.0.0.1:" + server.address().getPort());
            host = new RoomClient(uri, Game.version, "Host", 0, server);
            guest = new RoomClient(uri, Game.version, "Guest", 1);
            RoomClient fHost = host, fGuest = guest;
            tickUntil(server, List.of(host, guest), () -> fHost.joined() && fGuest.joined());
            host.start();
            tickUntil(server, List.of(host, guest),
                    () -> fHost.mirror() != null && fGuest.mirror() != null && fHost.deciding() && fGuest.deciding());

            int hostStart = host.member().cell;
            int guestStart = guest.member().cell;
            int hostTarget = pickWalkTarget(host.snapshot(), hostStart, 3, 5);
            int guestTarget = pickWalkTarget(guest.snapshot(), guestStart, 3, 5);
            if (guestTarget == hostTarget) {
                guestTarget = pickWalkTarget(guest.snapshot(), guestStart, 2, 4);
            }
            assertTrue(hostTarget >= 0 && guestTarget >= 0);

            host.nativeCell(hostTarget);
            guest.nativeCell(guestTarget);
            int lastRev = host.mirror().revision;
            int jointMoveRevisions = 0;
            for (int tick = 0; tick < 80; tick++) {
                host.tick();
                guest.tick();
                server.tick(host.mirror().revision);
                host.tick();
                guest.tick();
                if (host.mirror().revision != lastRev) {
                    MirrorState m = host.mirror();
                    int moveActors = 0;
                    for (MirrorState.EffectFrame ef : m.effectsAfter(lastRev)) {
                        for (RoomEffects.Event ev : ef.cues(host.snapshot().visible.length)) {
                            if (ev.kind == RoomEffects.Kind.MOVE) moveActors++;
                        }
                    }
                    if (moveActors >= 2) jointMoveRevisions++;
                    lastRev = m.revision;
                    if (host.member().cell == hostTarget && guest.member().cell == guestTarget) break;
                }
                Thread.sleep(15);
            }
            assertTrue("Expected simultaneous MOVE cues for both players in shared revisions", jointMoveRevisions >= 1);
        } finally {
            for (RoomClient c : new RoomClient[]{guest, host}) if (c != null) c.close();
        }
    }

    private static int pickWalkTarget(Wire.Snapshot snap, int from, int minDist, int maxDist) {
        byte[] vis = snap.visible;
        byte[] tiles = snap.tiles;
        int width = snap.width;
        int best = -1, bestDist = 0;
        for (int c = 0; c < vis.length; c++) {
            if (vis[c] == 0) continue;
            int t = Byte.toUnsignedInt(tiles[c]);
            if (t != 1 && t != 2 && t != 5 && t != 14 && t != 15 && t != 29) continue;
            int d = Math.max(Math.abs((c % width) - (from % width)), Math.abs((c / width) - (from / width)));
            if (d >= minDist && d <= maxDist && d > bestDist) {
                bestDist = d;
                best = c;
            }
        }
        return best;
    }

    private static void tickUntil(RoomServer server, List<RoomClient> clients, BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!condition.getAsBoolean()) {
            assertTrue("timed out waiting for room state", System.nanoTime() < deadline);
            for (RoomClient client : clients) client.tick();
            server.tick();
            for (RoomClient client : clients) client.tick();
            Thread.sleep(5);
        }
    }
}
