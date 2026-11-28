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
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Cripple;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Paralysis;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.watabou.noosa.Game;
import com.watabou.noosa.MovieClip;
import com.watabou.utils.RectF;
import com.watabou.utils.FileUtils;
import com.watabou.utils.GameSettings;
import com.watabou.utils.PathFinder;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.bridge.Authority;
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

public final class PartyDisplayAndRulesRoomTest {
    @Rule public final TemporaryFolder files = new TemporaryFolder();

    @Test public void partyDisplayCancelSameCellAndLivingFlowTurnRules() throws Throwable {
        Path root = files.newFolder().toPath();
        CompletableFuture<Void> result = new CompletableFuture<>();
        new HeadlessApplication(new ApplicationAdapter() {
            @Override public void create() {
                try {
                    runAll(root);
                    result.complete(null);
                } catch (Throwable failure) {
                    result.completeExceptionally(failure);
                } finally {
                    Gdx.app.exit();
                }
            }
        }, new HeadlessApplicationConfiguration());
        try { result.get(30, TimeUnit.SECONDS); }
        catch (ExecutionException failure) { throw failure.getCause(); }
    }

    private void runAll(Path root) throws Exception {
        Game.version = "4.0.2";
        Game.versionCode = 922;
        GameSettings.set(new HeadlessPreferences(new FileHandle(root.resolve("prefs").toFile())));
        FileUtils.setDefaultFileProperties(FileType.Absolute, Files.createDirectory(root.resolve("saves")) + "/");
        SPDSettings.supportNagged(true);
        Game game = new Game(null, null) {{ requestedReset = false; }};
        Authority.markRenderThread(game);
        Multiplayer.register();
        ModRuntime.freeze();

        try {
            verifyActivityProfileAndCancel();
            verifySameCellCollisionCancelsSecondPlayer();
            verifyLivingOnlyFlowTurnDivision();
            verifyArrowGeometryAndRevivalRules();
        } finally {
            Game.instance = null;
        }
    }

    private void verifyActivityProfileAndCancel() throws Exception {
        RoomClient host = null, guest = null;
        try (RoomServer server = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false,
                Game.version, 0x3333L, Wire.Mode.GROUP, DungeonWorld.CombatMode.FLOW)) {
            URI uri = URI.create("tcp://127.0.0.1:" + server.address().getPort());
            host = new RoomClient(uri, Game.version, "Host", 0, server);
            guest = new RoomClient(uri, Game.version, "Guest", 1);
            RoomClient fHost = host, fGuest = guest;
            tickUntil(server, List.of(host, guest), () -> fHost.joined() && fGuest.joined());
            host.start();
            tickUntil(server, List.of(host, guest),
                    () -> fHost.mirror() != null && fGuest.mirror() != null && fHost.deciding() && fGuest.deciding());

            // 1) Activity sync: guest opens bag -> host sees Wire.Activity.BAG
            guest.setActivity(Wire.Activity.BAG);
            tickUntil(server, List.of(host, guest), () -> {
                Wire.Member m = findMember(fHost.snapshot(), fGuest.playerId());
                return m != null && m.activity == Wire.Activity.BAG;
            });
            guest.setActivity(Wire.Activity.NONE);
            tickUntil(server, List.of(host, guest), () -> {
                Wire.Member m = findMember(fHost.snapshot(), fGuest.playerId());
                return m != null && m.activity == Wire.Activity.NONE;
            });

            // 2) Member profile inspection returns equipment + backpack + stats
            long beforeSeq = host.inspectedProfileSequence();
            host.inspectMember(guest.playerId());
            tickUntil(server, List.of(host, guest), () -> fHost.inspectedProfileSequence() > beforeSeq);
            Wire.MemberProfile profile = host.inspectedProfile();
            assertNotNull(profile);
            assertEquals(guest.playerId(), profile.seatId);
            assertTrue("Expected equipped starting gear", !profile.equipment.isEmpty());
            assertTrue("Expected valid maxExp", profile.maxExp > 0);
            assertTrue("Expected valid STR", profile.str >= 10);

            // 3) Cancel long walk stops automatic movement
            int startCell = host.member().cell;
            int farTarget = pickWalkTarget(host.snapshot(), startCell, 5, 10);
            assertTrue("Expected far walk target", farTarget >= 0);
            host.nativeCell(farTarget);
            tickUntil(server, List.of(host, guest), () -> fHost.member().cell != startCell && fHost.member().autoActing);
            host.cancel();
            tickUntil(server, List.of(host, guest), () -> !fHost.member().autoActing);
            int stoppedAt = host.member().cell;
            assertNotEquals("Long walk should stop before reaching far target", farTarget, stoppedAt);
            // Wait a couple ticks to confirm no further steps occur
            for (int i = 0; i < 6; i++) {
                Thread.sleep(20);
                host.tick();
                guest.tick();
                server.tick(host.mirror().revision);
                host.tick();
                guest.tick();
            }
            assertEquals(stoppedAt, host.member().cell);

            // 4) Explicit GOTO_CELL moves toward target cell; explicit FOLLOW enters FOLLOWING activity
            int gotoTarget = pickWalkTarget(host.snapshot(), host.member().cell, 2, 4);
            assertTrue("Expected goto target", gotoTarget >= 0);
            host.gotoCell(gotoTarget);
            tickUntil(server, List.of(host, guest), () -> fHost.member().cell == gotoTarget);

            int guestId = guest.playerId();
            host.follow(guestId);
            tickUntil(server, List.of(host, guest), () -> fHost.member().activity == Wire.Activity.FOLLOWING);
            host.cancel();
            tickUntil(server, List.of(host, guest), () -> !fHost.member().autoActing);
        } finally {
            for (RoomClient c : new RoomClient[]{guest, host}) if (c != null) c.close();
        }
    }

    private void verifySameCellCollisionCancelsSecondPlayer() throws Exception {
        try (DungeonWorld world = new DungeonWorld(
                List.of(new DungeonWorld.Seat(1, "Alice", 0), new DungeonWorld.Seat(2, "Bob", 1)),
                0x4444L, Wire.Mode.GROUP, DungeonWorld.CombatMode.FLOW)) {
            Field playersF = DungeonWorld.class.getDeclaredField("players");
            playersF.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<Integer, ?> pMap = (Map<Integer, ?>) playersF.get(world);
            Object p1 = pMap.get(1), p2 = pMap.get(2);
            Field heroF = p1.getClass().getDeclaredField("hero");
            heroF.setAccessible(true);
            Hero h1 = (Hero) heroF.get(p1), h2 = (Hero) heroF.get(p2);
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
            int depth = depthF.getInt(floor), branch = branchF.getInt(floor);
            Field authF = DungeonWorld.class.getDeclaredField("authority");
            authF.setAccessible(true);
            Authority auth = (Authority) authF.get(world);
            Method mountM = DungeonWorld.class.getDeclaredMethod("mount", floor.getClass());
            mountM.setAccessible(true);
            Method refreshM = DungeonWorld.class.getDeclaredMethod("refreshVision", floor.getClass());
            refreshM.setAccessible(true);
            Method resolveM = DungeonWorld.class.getDeclaredMethod("resolve", floor.getClass(), Map.class, boolean.class);
            resolveM.setAccessible(true);

            int sharedTarget = -1, p1Start = -1, p2Start = -1;
            try (Authority.Scope s1 = auth.enter();
                 Authority.Scope s2 = (Authority.Scope) mountM.invoke(world, floor)) {
                int w = level.width();
                for (int c = w + 1; c < level.length() - w - 1; c++) {
                    if (level.passable[c] && !level.pit[c] && Actor.findChar(c) == null
                            && level.passable[c - 1] && !level.pit[c - 1] && Actor.findChar(c - 1) == null
                            && level.passable[c + 1] && !level.pit[c + 1] && Actor.findChar(c + 1) == null) {
                        sharedTarget = c;
                        p1Start = c - 1;
                        p2Start = c + 1;
                        break;
                    }
                }
                assertTrue("Expected 3 adjacent passable tiles", sharedTarget >= 0);
                h1.pos = p1Start;
                h2.pos = p2Start;
                refreshM.invoke(world, floor);
            }

            // Both Alice and Bob click the exact same empty tile in the same resolution.
            resolveM.invoke(world, floor, Map.of(
                    1, new Wire.Action(1, depth, branch, Wire.Command.NATIVE_CELL, sharedTarget),
                    2, new Wire.Action(1, depth, branch, Wire.Command.NATIVE_CELL, sharedTarget)), false);

            assertEquals("Alice should move onto the target tile", sharedTarget, h1.pos);
            assertEquals("Bob's colliding action must cancel instead of swapping with Alice", p2Start, h2.pos);
        }
    }

    private void verifyLivingOnlyFlowTurnDivision() throws Exception {
        // 3-player party in FLOW combat; 1 player is dead (HP=0). Only the 2 living engaged players should count in n!
        try (DungeonWorld world = new DungeonWorld(
                List.of(new DungeonWorld.Seat(1, "A", 0), new DungeonWorld.Seat(2, "B", 1), new DungeonWorld.Seat(3, "C", 2)),
                0x6666L, Wire.Mode.GROUP, DungeonWorld.CombatMode.FLOW)) {
            Field playersF = DungeonWorld.class.getDeclaredField("players");
            playersF.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<Integer, ?> pMap = (Map<Integer, ?>) playersF.get(world);
            Object p1 = pMap.get(1), p2 = pMap.get(2), p3 = pMap.get(3);
            Field heroF = p1.getClass().getDeclaredField("hero");
            heroF.setAccessible(true);
            Hero h1 = (Hero) heroF.get(p1), h2 = (Hero) heroF.get(p2), h3 = (Hero) heroF.get(p3);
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
            int depth = depthF.getInt(floor), branch = branchF.getInt(floor);
            Field authF = DungeonWorld.class.getDeclaredField("authority");
            authF.setAccessible(true);
            Authority auth = (Authority) authF.get(world);
            Method mountM = DungeonWorld.class.getDeclaredMethod("mount", floor.getClass());
            mountM.setAccessible(true);
            Method refreshM = DungeonWorld.class.getDeclaredMethod("refreshVision", floor.getClass());
            refreshM.setAccessible(true);
            Method resolveM = DungeonWorld.class.getDeclaredMethod("resolve", floor.getClass(), Map.class, boolean.class);
            resolveM.setAccessible(true);

            Rat mob = new Rat();
            mob.HT = mob.HP = 500;
            try (Authority.Scope s1 = auth.enter();
                 Authority.Scope s2 = (Authority.Scope) mountM.invoke(world, floor)) {
                h1.HT = h1.HP = 200;
                h2.HT = h2.HP = 200;
                // Kill player 3
                h3.HP = 0;
                Actor.remove(h3);

                int mobCell = -1;
                for (int off : PathFinder.NEIGHBOURS8) {
                    int c = h1.pos + off;
                    if (level.passable[c] && Actor.findChar(c) == null) {
                        mobCell = c;
                        break;
                    }
                }
                assertTrue(mobCell >= 0);
                mob.pos = mobCell;
                mob.state = mob.HUNTING;
                level.mobs.add(mob);
                Authority.bind(mob);
                Actor.add(mob);
                refreshM.invoke(world, floor);
            }

            float timeBefore;
            try (Authority.Scope s1 = auth.enter();
                 Authority.Scope s2 = (Authority.Scope) mountM.invoke(world, floor)) {
                timeBefore = Actor.now();
            }

            // Player 1 acts alone once while Player 2 is alive & engaged and Player 3 is dead.
            // With 2 living engaged players, worldDelta should be 1/2 = 0.5f (NOT 1/3 = 0.333f!).
            resolveM.invoke(world, floor, Map.of(
                    1, new Wire.Action(1, depth, branch, Wire.Command.WAIT, 0)), false);

            try (Authority.Scope s1 = auth.enter();
                 Authority.Scope s2 = (Authority.Scope) mountM.invoke(world, floor)) {
                float delta = Actor.now() - timeBefore;
                assertEquals("Turn division n must only count living players (1/2 = 0.5, not 1/3)", 0.5f, delta, 0.01f);
            }
        }
    }

    private void verifyArrowGeometryAndRevivalRules() throws Exception {
        // 1) Arrow geometry: solid triangle head + equal-length rectangle shaft, seamless join, crisp external outline
        assertTrue("Shaft center must be solid fill", NativePartyMarkers.arrowSdf(-2.3f, 0f) <= -1.5f);
        assertTrue("Shaft/head join must have no internal seam", NativePartyMarkers.arrowSdf(0f, 0f) <= -0.4f);
        assertTrue("Head center must be solid fill", NativePartyMarkers.arrowSdf(1.5f, 0f) <= -1.5f);
        assertTrue("Shaft tail edge at -4.6 must lie on boundary", Math.abs(NativePartyMarkers.arrowSdf(-4.6f, 0f)) < 0.01f);
        assertTrue("Head tip at +4.6 must lie on boundary", Math.abs(NativePartyMarkers.arrowSdf(4.6f, 0f)) < 0.01f);
        assertTrue("Outside canvas corner must be clear", NativePartyMarkers.arrowSdf(5.8f, 5.8f) > 1.0f);

        // 2) Revival gives critical HP + 10t Cripple + 5t Paralysis, and reviveSprite clears stuck die animation
        try (DungeonWorld world = new DungeonWorld(
                List.of(new DungeonWorld.Seat(1, "Rescuer", 0), new DungeonWorld.Seat(2, "Fallen", 1)),
                0x7777L, Wire.Mode.GROUP, DungeonWorld.CombatMode.FLOW)) {
            Field playersF = DungeonWorld.class.getDeclaredField("players");
            playersF.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<Integer, ?> pMap = (Map<Integer, ?>) playersF.get(world);
            Object p1 = pMap.get(1), p2 = pMap.get(2);
            Field heroF = p1.getClass().getDeclaredField("hero");
            heroF.setAccessible(true);
            Hero h2 = (Hero) heroF.get(p2);
            Field floorF = p1.getClass().getDeclaredField("floor");
            floorF.setAccessible(true);
            Object floor = floorF.get(p1);
            Field graveF = p2.getClass().getDeclaredField("grave");
            graveF.setAccessible(true);
            Field authF = DungeonWorld.class.getDeclaredField("authority");
            authF.setAccessible(true);
            Authority auth = (Authority) authF.get(world);
            Method mountM = DungeonWorld.class.getDeclaredMethod("mount", floor.getClass());
            mountM.setAccessible(true);

            Class<?> graveCls = graveF.getType();
            Method reviveM = DungeonWorld.class.getDeclaredMethod("revive", p1.getClass(), graveCls);
            reviveM.setAccessible(true);

            try (Authority.Scope s1 = auth.enter();
                 Authority.Scope s2 = (Authority.Scope) mountM.invoke(world, floor)) {
                h2.HT = 40;
                h2.HP = 0;
                Actor.remove(h2);
                var graveCtor = graveCls.getDeclaredConstructor(p2.getClass(), int.class);
                graveCtor.setAccessible(true);
                Object grave = graveCtor.newInstance(p2, h2.pos);
                graveF.set(p2, grave);

                reviveM.invoke(world, p1, grave);

                assertTrue("Revived hero must be alive", h2.isAlive());
                assertEquals("Revived hero must be at 25% critical HP", Math.max(1, Math.round(h2.HT * 0.25f)), h2.HP);
                assertTrue("Revived HP must be strictly below max HP", h2.HP < h2.HT);
                Cripple cripple = h2.buff(Cripple.class);
                Paralysis paralysis = h2.buff(Paralysis.class);
                assertNotNull("Revived hero must have Cripple debuff", cripple);
                assertEquals("Cripple duration must be 10 turns", 10f, cripple.cooldown(), 0.05f);
                assertNotNull("Revived hero must have Paralysis debuff", paralysis);
                assertEquals("Paralysis duration must be 5 turns", 5f, paralysis.cooldown(), 0.05f);
                assertTrue("Revived hero must be paralysed", h2.paralysed > 0);
            }

            // Client-side (outside Authority.Scope): verify CharSprite stuck on `die` animation recovers to `idle`.
            CharSprite sprite = new CharSprite() {
                {
                    idle = new MovieClip.Animation(1, true);
                    idle.frames = new RectF[]{new RectF(0, 0, 1, 1)};
                    die = new MovieClip.Animation(1, false);
                    die.frames = new RectF[]{new RectF(0, 0, 1, 1)};
                }
                @Override public void place(int cell) { }
                @Override public void frame(RectF frame) { }
            };
            sprite.die();
            assertTrue("Sprite should enter die animation", NativeMirror.isDeadAnim(sprite));
            sprite.idle();
            assertTrue("Vanilla CharSprite.idle() is blocked while curAnim == die", NativeMirror.isDeadAnim(sprite));
            NativeMirror.reviveSprite(sprite, h2.pos, false);
            assertFalse("reviveSprite must clear die animation so hero does not stay a skull", NativeMirror.isDeadAnim(sprite));
        }
    }

    private static Wire.Member findMember(Wire.Snapshot snap, int id) {
        if (snap == null) return null;
        for (Wire.Member m : snap.members) if (m.id == id) return m;
        return null;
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
