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
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HornOfPlenty;
import com.shatteredpixel.shatteredpixeldungeon.items.bombs.Bomb;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfStrength;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Shortsword;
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
            verifyPerEnemyContactBubbleIsolation();
            verifyFullItemGiftAndSplitQuantity();
            verifyArrowGeometryAndRevivalRules();
            RoomSearchInput.verify();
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
            RoomIntentBadges.verify(host);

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
                    if (level.passable[c] && Actor.findChar(c) == null && level.adjacent(c, h2.pos)) {
                        mobCell = c;
                        break;
                    }
                }
                if (mobCell < 0) {
                    for (int off : PathFinder.NEIGHBOURS8) {
                        int c = h1.pos + off;
                        if (level.passable[c] && Actor.findChar(c) == null) {
                            mobCell = c;
                            break;
                        }
                    }
                    // Ensure h2 is also adjacent to mobCell so both living heroes contact mob.
                    for (int off : PathFinder.NEIGHBOURS8) {
                        int c = mobCell + off;
                        if (c != h1.pos && level.passable[c] && Actor.findChar(c) == null) {
                            h2.pos = c;
                            break;
                        }
                    }
                }
                assertTrue(mobCell >= 0 && level.adjacent(h1.pos, mobCell) && level.adjacent(h2.pos, mobCell));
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

            // Player 1 acts alone once while Player 2 is alive & contacting mob and Player 3 is dead.
            // With 2 living contacting players, worldDelta should be 1/2 = 0.5f (NOT 1/3 = 0.333f!).
            resolveM.invoke(world, floor, Map.of(
                    1, new Wire.Action(1, depth, branch, Wire.Command.WAIT, 0)), false);

            try (Authority.Scope s1 = auth.enter();
                 Authority.Scope s2 = (Authority.Scope) mountM.invoke(world, floor)) {
                float delta = Actor.now() - timeBefore;
                assertEquals("Turn division n must only count living players (1/2 = 0.5, not 1/3)", 0.5f, delta, 0.01f);
            }
        }
    }

    private void verifyPerEnemyContactBubbleIsolation() throws Exception {
        try (DungeonWorld world = new DungeonWorld(
                List.of(new DungeonWorld.Seat(1, "Fighter", 0), new DungeonWorld.Seat(2, "Stroller", 1)),
                0x6789L, Wire.Mode.GROUP, DungeonWorld.CombatMode.FLOW)) {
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

            // Find an open horizontal line of 5 passable cells: [m1, h1, gap, h2, m2]
            int m1Cell = -1, h1Cell = -1, h2Cell = -1, m2Cell = -1;
            Rat m1 = new Rat(), m2 = new Rat();
            Field actorsF = floor.getClass().getDeclaredField("actors");
            actorsF.setAccessible(true);
            Authority.ActorState clock = (Authority.ActorState) actorsF.get(floor);
            int w = level.width();
            try (Authority.Scope s1 = auth.enter();
                 Authority.Scope s2 = (Authority.Scope) mountM.invoke(world, floor)) {
                // Only the two staged enemies should contribute to the measured budgets.
                for (var nativeMob : List.copyOf(level.mobs)) {
                    Actor.remove(nativeMob);
                    level.mobs.remove(nativeMob);
                }
                for (int c = w + 2; c < level.length() - w - 5; c++) {
                    int row = c / w;
                    if ((c + 4) / w != row) continue;
                    boolean ok = true;
                    for (int k = 0; k < 5; k++) {
                        if (!level.passable[c + k] || level.pit[c + k] || level.solid[c + k] || level.losBlocking[c + k]
                                || Actor.findChar(c + k) != null) {
                            ok = false;
                            break;
                        }
                    }
                    if (ok) {
                        m1Cell = c;
                        h1Cell = c + 1;
                        h2Cell = c + 3;
                        m2Cell = c + 4;
                        break;
                    }
                }
                assertTrue("Expected 5-cell open corridor", m1Cell >= 0);
                h1.HT = h1.HP = 200;
                h2.HT = h2.HP = 200;
                h1.pos = h1Cell;
                h2.pos = h2Cell;

                m1.HT = m1.HP = 500;
                m1.pos = m1Cell;
                m1.aggro(h1);
                level.mobs.add(m1);
                Authority.bind(m1);
                Actor.add(m1);
                refreshM.invoke(world, floor);
            }

            // 1) Stroller (h2, dist 3 from m1, sees m1, NOT contacting m1) takes 5 actions.
            //    Fighter (h1, adjacent/contacting m1) must NOT be attacked by m1 while h2 strolls!
            float m1TimeBefore = ((Authority.ActorAccess) m1).authorityTime();
            float nowBefore = clock.now;
            float m1RemBefore = m1TimeBefore - nowBefore;
            assertEquals(200, h1.HP);

            for (int step = 1; step <= 5; step++) {
                resolveM.invoke(world, floor, Map.of(
                        2, new Wire.Action(step, depth, branch, Wire.Command.WAIT, 0)), false);
            }
            float m1RemAfter = ((Authority.ActorAccess) m1).authorityTime() - clock.now;
            assertEquals("m1 must stay frozen while non-contacting teammate strolls", m1RemBefore, m1RemAfter, 0.01f);
            assertEquals("Fighter must take 0 damage from strolling teammate's actions", 200, h1.HP);

            // 2) Fighter (h1, the ONLY player contacting m1) acts once -> m1 advances 1.0 turn (not 1/2)!
            float tBefore = clock.now;
            resolveM.invoke(world, floor, Map.of(
                    1, new Wire.Action(6, depth, branch, Wire.Command.WAIT, 0)), false);
            assertEquals("Solo contacting player must advance enemy by 1.0 turn", 1.0f, clock.now - tBefore, 0.01f);

            // 3) Add a second rat m2 adjacent to h2 (within 4 tiles of h1).
            //    When h2 acts against m2, m1 (contacting h1) stays frozen and m2 advances 1.0 turn!
            try (Authority.Scope s1 = auth.enter();
                 Authority.Scope s2 = (Authority.Scope) mountM.invoke(world, floor)) {
                m2.HT = m2.HP = 500;
                m2.pos = m2Cell;
                m2.aggro(h2);
                level.mobs.add(m2);
                Authority.bind(m2);
                Actor.add(m2);
                refreshM.invoke(world, floor);
            }

            float m1Rem2Before = ((Authority.ActorAccess) m1).authorityTime() - clock.now;
            float tBefore2 = clock.now;
            resolveM.invoke(world, floor, Map.of(
                    2, new Wire.Action(7, depth, branch, Wire.Command.WAIT, 0)), false);
            assertEquals("h2 fighting m2 must advance world by 1.0 for m2", 1.0f, clock.now - tBefore2, 0.01f);
            float m1Rem2After = ((Authority.ActorAccess) m1).authorityTime() - clock.now;
            assertEquals("m1 contacting h1 must stay frozen while h2 fights m2 nearby", m1Rem2Before, m1Rem2After, 0.01f);

            // 4) Move both heroes away from m1 (remove m2) so NOBODY contacts m1, but both see m1:
            //    4a) While m1 is HUNTING (chasing h1), h1 acting must advance m1 1:1 (1.0 turn, no free kiting!),
            //        and non-chased h2 strolling must NOT advance m1!
            try (Authority.Scope s1 = auth.enter();
                 Authority.Scope s2 = (Authority.Scope) mountM.invoke(world, floor)) {
                Actor.remove(m2);
                level.mobs.remove(m2);
                h1.pos = h1Cell + 1; // dist 2 from m1 (closer -> chase target)
                h2.pos = h2Cell;     // dist 3 from m1 (teammate AFK in bubble)
                refreshM.invoke(world, floor);
            }

            float m1ChaseRemBefore = ((Authority.ActorAccess) m1).authorityTime() - clock.now;
            resolveM.invoke(world, floor, Map.of(
                    2, new Wire.Action(8, depth, branch, Wire.Command.WAIT, 0)), false);
            assertEquals("Non-chased strolling teammate must not advance hunting mob",
                    m1ChaseRemBefore, ((Authority.ActorAccess) m1).authorityTime() - clock.now, 0.01f);

            int m1PosBeforeChase = m1.pos;
            float tChaseBefore = clock.now;
            resolveM.invoke(world, floor, Map.of(
                    1, new Wire.Action(9, depth, branch, Wire.Command.WAIT, 0)), false);
            assertEquals("Chased player acting must advance chasing mob 1:1 (no free 1/n speed boost)",
                    1.0f, clock.now - tChaseBefore, 0.01f);
            assertNotEquals("Chasing mob must move 1 tile when chased player spends 1 turn", m1PosBeforeChase, m1.pos);

            //    4b) When m1 is WANDERING (not chasing a player) and nobody contacts m1, both see m1 -> 1/2!
            try (Authority.Scope s1 = auth.enter();
                 Authority.Scope s2 = (Authority.Scope) mountM.invoke(world, floor)) {
                m1.pos = m1Cell;
                m1.clearEnemy();
                m1.state = m1.WANDERING;
                refreshM.invoke(world, floor);
            }

            float tApproachBefore = clock.now;
            resolveM.invoke(world, floor, Map.of(
                    1, new Wire.Action(10, depth, branch, Wire.Command.WAIT, 0)), false);
            assertEquals("When nobody contacts a non-chasing mob, it uses 1/2 turn division",
                    0.5f, clock.now - tApproachBefore, 0.01f);
        }
    }

    private void verifyFullItemGiftAndSplitQuantity() throws Exception {
        try (DungeonWorld world = new DungeonWorld(
                List.of(new DungeonWorld.Seat(1, "Giver", 0), new DungeonWorld.Seat(2, "Receiver", 1)),
                0x8888L, Wire.Mode.GROUP, DungeonWorld.CombatMode.FLOW)) {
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
            Method promptM = DungeonWorld.class.getDeclaredMethod("prompt", int.class);
            promptM.setAccessible(true);
            Method execInstantM = DungeonWorld.class.getDeclaredMethod("executeInstantAction", int.class, Wire.Action.class, long.class);
            execInstantM.setAccessible(true);
            Method isInstantM = DungeonWorld.class.getDeclaredMethod("isInstantAction", int.class, Wire.Action.class);
            isInstantM.setAccessible(true);

            PotionOfStrength pots = new PotionOfStrength();
            pots.quantity(3);
            HornOfPlenty horn = new HornOfPlenty();
            Bomb bomb = new Bomb();
            bomb.quantity(3);
            Shortsword equippedSword = new Shortsword();

            try (Authority.Scope s1 = auth.enter();
                 Authority.Scope s2 = (Authority.Scope) mountM.invoke(world, floor)) {
                // Ensure heroes are adjacent.
                if (!level.adjacent(h1.pos, h2.pos)) {
                    for (int off : PathFinder.NEIGHBOURS8) {
                        int c = h1.pos + off;
                        if (level.passable[c] && Actor.findChar(c) == null) {
                            h2.pos = c;
                            break;
                        }
                    }
                }
                assertTrue(level.adjacent(h1.pos, h2.pos));
                try (Authority.Scope r1 = auth.route((Authority.Member) p1)) {
                    assertTrue(pots.collect());
                    assertTrue(horn.collect());
                    assertTrue(bomb.collect());
                    h1.belongings.weapon = equippedSword;
                    equippedSword.cursed = false;
                }
                refreshM.invoke(world, floor);
            }

            // 1) Offer gift -> pick 3x PotionOfStrength (unique!) -> GIFT_QUANTITY prompt -> split 2 -> direct delivery.
            Wire.Action offer = new Wire.Action(1, depth, branch, Wire.Command.OFFER_GIFT, 2);
            assertTrue((boolean) isInstantM.invoke(world, 1, offer));
            assertNull(execInstantM.invoke(world, 1, offer, System.nanoTime()));
            Wire.Prompt itemPrompt = (Wire.Prompt) promptM.invoke(world, 1);
            assertEquals(Wire.PromptKind.ITEM, itemPrompt.kind);

            Field idsF = p1.getClass().getDeclaredField("ids");
            idsF.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<Object, Integer> p1Ids = (Map<Object, Integer>) idsF.get(p1);
            int potsId = p1Ids.get(pots);
            int hornId = p1Ids.get(horn);
            int bombId = p1Ids.get(bomb);
            int swordId = p1Ids.get(equippedSword);
            assertTrue("Unique PotionOfStrength must be giftable", itemPrompt.itemIds.contains(potsId));
            assertTrue("Artifact must be giftable", itemPrompt.itemIds.contains(hornId));
            assertTrue("Bomb must be giftable", itemPrompt.itemIds.contains(bombId));
            assertTrue("Equipped uncursed weapon must be giftable", itemPrompt.itemIds.contains(swordId));

            // Select the 3x PotionOfStrength -> must open GIFT_QUANTITY prompt
            Wire.Action pickPots = new Wire.Action(1, depth, branch, Wire.Command.PROMPT_RESPONSE, potsId, Integer.toString(itemPrompt.id));
            assertTrue((boolean) isInstantM.invoke(world, 1, pickPots));
            assertNull(execInstantM.invoke(world, 1, pickPots, System.nanoTime()));
            Wire.Prompt qtyPrompt = (Wire.Prompt) promptM.invoke(world, 1);
            assertEquals("Stack > 1 must open GIFT_QUANTITY prompt", Wire.PromptKind.GIFT_QUANTITY, qtyPrompt.kind);
            assertEquals(potsId, qtyPrompt.sourceId);

            // Transfer a non-default quantity without any recipient action.
            Wire.Action pickTwo = new Wire.Action(1, depth, branch, Wire.Command.PROMPT_RESPONSE, 2, Integer.toString(qtyPrompt.id));
            assertTrue((boolean) isInstantM.invoke(world, 1, pickTwo));
            assertNull(execInstantM.invoke(world, 1, pickTwo, System.nanoTime()));
            assertEquals(Wire.PromptKind.NONE, ((Wire.Prompt) promptM.invoke(world, 2)).kind);

            assertEquals("Giver must keep 1 PotionOfStrength", 1, pots.quantity());
            PotionOfStrength receivedPots = h2.belongings.getItem(PotionOfStrength.class);
            assertNotNull("Receiver must receive PotionOfStrength", receivedPots);
            assertEquals("Receiver must have exactly 2 PotionOfStrength", 2, receivedPots.quantity());
            assertEquals("That prompt has expired", execInstantM.invoke(world, 1, pickTwo, System.nanoTime()));
            assertEquals(1, pots.quantity());
            assertEquals(2, receivedPots.quantity());

            // 2) Gift equipped uncursed weapon directly (quantity == 1, skips GIFT_QUANTITY)
            assertNull(execInstantM.invoke(world, 1, offer, System.nanoTime()));
            itemPrompt = (Wire.Prompt) promptM.invoke(world, 1);
            swordId = p1Ids.get(equippedSword);
            Wire.Action pickSword = new Wire.Action(1, depth, branch, Wire.Command.PROMPT_RESPONSE, swordId, Integer.toString(itemPrompt.id));
            assertNull(execInstantM.invoke(world, 1, pickSword, System.nanoTime()));
            assertEquals(Wire.PromptKind.NONE, ((Wire.Prompt) promptM.invoke(world, 2)).kind);
            assertNull("Giver weapon slot must be cleared", h1.belongings.weapon);
            assertTrue("Receiver backpack must contain transferred sword", h2.belongings.contains(equippedSword));

            try (Authority.Scope root = auth.enter(); Authority.Scope mounted = (Authority.Scope) mountM.invoke(world, floor);
                 Authority.Scope receiver = auth.route((Authority.Member) p2)) {
                var pack = h2.belongings.backpack;
                while (pack.items.size() < pack.capacity()) pack.items.add(new Shortsword());
            }
            assertNull(execInstantM.invoke(world, 1, offer, System.nanoTime()));
            itemPrompt = (Wire.Prompt) promptM.invoke(world, 1);
            Wire.Action pickHorn = new Wire.Action(1, depth, branch, Wire.Command.PROMPT_RESPONSE, hornId, Integer.toString(itemPrompt.id));
            assertEquals("That teammate's backpack has no room for this gift", execInstantM.invoke(world, 1, pickHorn, System.nanoTime()));
            assertTrue(h1.belongings.contains(horn));
            assertFalse(h2.belongings.contains(horn));
            assertNull(execInstantM.invoke(world, 1, offer, System.nanoTime()));
            itemPrompt = (Wire.Prompt) promptM.invoke(world, 1);
            assertNull(execInstantM.invoke(world, 1, new Wire.Action(1, depth, branch, Wire.Command.PROMPT_RESPONSE,
                    bombId, Integer.toString(itemPrompt.id)), System.nanoTime()));
            qtyPrompt = (Wire.Prompt) promptM.invoke(world, 1);
            assertEquals(Wire.PromptKind.GIFT_QUANTITY, qtyPrompt.kind);
            assertEquals("That teammate's backpack has no room for this gift", execInstantM.invoke(world, 1,
                    new Wire.Action(1, depth, branch, Wire.Command.PROMPT_RESPONSE, 2, Integer.toString(qtyPrompt.id)), System.nanoTime()));
            assertTrue(h1.belongings.contains(bomb));
            assertEquals(3, bomb.quantity());
            assertNull(h2.belongings.getItem(Bomb.class));
            assertEquals(Wire.PromptKind.NONE, ((Wire.Prompt) promptM.invoke(world, 2)).kind);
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

        // 1b) Dead teammate indicator arrow persists on same floor so allies can locate their tomb
        Wire.Member deadSameFloor = new Wire.Member(2, "Fallen", 1, 0, 25, 0, 40, 0, 3, 0, 20, 10, 1, 0, 1,
                List.of(), Wire.Decision.DOWN, 0, 0, 1, null, Wire.Activity.NONE, false);
        Wire.Member deadOtherFloor = new Wire.Member(2, "Fallen", 2, 0, -1, 0, 40, 0, 3, 0, 20, 10, 1, 0, 1,
                List.of(), Wire.Decision.DOWN, 0, 0, 1, null, Wire.Activity.NONE, false);
        assertTrue("Downed teammate on same floor must remain tracked by indicator arrow",
                NativePartyMarkers.shouldTrackMember(deadSameFloor, 1, 1, 0, 100));
        assertFalse("Downed teammate on different floor must not be tracked",
                NativePartyMarkers.shouldTrackMember(deadOtherFloor, 1, 1, 0, 100));
        assertTrue("Downed teammate arrow label must show downed state",
                NativePartyMarkers.markerLabel(deadSameFloor).contains(HudText.text("down")));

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
