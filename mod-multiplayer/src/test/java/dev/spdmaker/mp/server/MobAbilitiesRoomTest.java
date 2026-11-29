package dev.spdmaker.mp.server;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import com.badlogic.gdx.backends.headless.HeadlessPreferences;
import com.badlogic.gdx.files.FileHandle;
import com.shatteredpixel.shatteredpixeldungeon.Challenges;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.QuickSlot;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Adrenaline;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Cripple;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Brute;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.DM300;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.DwarfKing;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Elemental;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Ghoul;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Guard;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Necromancer;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Pylon;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.RipperDemon;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.SpectralNecromancer;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Wraith;
import com.shatteredpixel.shatteredpixeldungeon.effects.TargetedCell;
import com.shatteredpixel.shatteredpixeldungeon.levels.CityBossLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.PrisonLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.watabou.noosa.Game;
import com.watabou.utils.Bundle;
import com.watabou.utils.FileUtils;
import com.watabou.utils.GameSettings;
import com.watabou.utils.Random;
import com.watabou.utils.SparseArray;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomEffects;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

public final class MobAbilitiesRoomTest {
    @Rule public final TemporaryFolder files = new TemporaryFolder();

    @Test public void nativeMobAbilitiesDoNotRequireRenderedSprites() throws Throwable {
        Path root = files.newFolder().toPath();
        CompletableFuture<Void> done = new CompletableFuture<>();
        new HeadlessApplication(new ApplicationAdapter() {
            @Override public void create() {
                try {
                    Game.version = "4.0.2";
                    Game.versionCode = 922;
                    GameSettings.set(new HeadlessPreferences(new FileHandle(root.resolve("prefs").toFile())));
                    FileUtils.setDefaultFileProperties(FileType.Absolute, root.resolve("saves") + "/");
                    Authority.markRenderThread(new Game(null, null) {{ requestedReset = false; }});
                    ModRuntime.freeze();
                    verifyNativeAbilities();
                    verifyKingWaves();
                    verifyCityArenaEntry();
                    done.complete(null);
                } catch (Throwable failure) {
                    done.completeExceptionally(failure);
                } finally {
                    Game.instance = null;
                    Gdx.app.exit();
                }
            }
        }, new HeadlessApplicationConfiguration());
        try { done.get(15, TimeUnit.SECONDS); }
        catch (ExecutionException failure) { throw failure.getCause(); }
    }

    private static void verifyNativeAbilities() throws IOException {
        Viewer seat = new Viewer();
        Authority authority = Authority.acquire(List.of(seat));
        try (Authority.Scope root = authority.enter()) {
            Level level = Dungeon.level = new PrisonLevel();
            Dungeon.depth = 7;
            Statistics.reset();
            level.setSize(9, 9);
            level.blobs = new HashMap<>();
            level.mobs = new HashSet<>();
            level.heaps = new SparseArray<>();
            level.plants = new SparseArray<>();
            level.traps = new SparseArray<>();
            for (int row = 1; row < 8; row++) Arrays.fill(level.map, row * 9 + 1, row * 9 + 8, Terrain.EMPTY);
            level.buildFlagMaps();
            level.cleanWalls();
            Arrays.fill(level.heroFOV, true);
            Hero hero = seat.hero = new Hero();
            int casterCell = 4 * 9 + 2, startCell = casterCell + 3;
            hero.pos = startCell;
            try (Authority.Scope floor = authority.floor(new Authority.Floor(List.of(seat)));
                 Authority.Scope member = authority.route(seat)) {
                Actor.add(hero);
                Authority.bind(hero);
                hero.sprite.visible = true;
                Guard guard = spawn(new Guard(), hero, casterCell);
                assertTrue("pull completes in the actor turn", act(guard));
                assertEquals(casterCell + 1, hero.pos);
                assertNotNull(hero.buff(Cripple.class));
                remove(level, guard);
                hero.pos = startCell;

                Necromancer necromancer = spawn(new Necromancer(), hero, casterCell);
                Necromancer.NecroSkeleton skeleton = (Necromancer.NecroSkeleton) summon(necromancer);
                skeleton.sprite.visible = true;
                skeleton.HP = skeleton.HT - 6;
                int before = skeleton.HP;
                assertTrue("heal does not suspend for a zap animation", act(necromancer));
                assertEquals(before + skeleton.HT / 5, skeleton.HP);
                skeleton.HP = skeleton.HT;
                assertTrue(act(necromancer));
                assertNotNull(skeleton.buff(Adrenaline.class));
                remove(level, necromancer);
                remove(level, skeleton);

                SpectralNecromancer spectral = spawn(new SpectralNecromancer(), hero, casterCell);
                Mob wraith = summon(spectral);
                assertTrue(wraith instanceof Wraith);
                remove(level, wraith);
                remove(level, spectral);

                Brute brute = spawn(new Brute(), hero, casterCell);
                Authority.ActorAccess actor = (Authority.ActorAccess) brute;
                float beforeRage = actor.authorityTime();
                brute.HP = 0;
                assertTrue("vanilla enrage keeps the brute alive at zero HP", brute.isAlive());
                assertTrue(brute.shielding() > 0);
                assertEquals("enrage spends exactly one turn", beforeRage + Actor.TICK, actor.authorityTime(), 0f);
                RoomEffects.Batch effects = Authority.effects().drainBatch(seat);
                assertNotNull(effects);
                assertEquals("capture does not re-enter enrage while emitting its cues", 1L,
                        RoomEffects.decodeWire(effects.encode(), level.length()).stream()
                                .filter(event -> event.actor == brute.id() && event.kind == RoomEffects.Kind.STATUS).count());
                remove(level, brute);

                Pylon pylon = spawn(new Pylon(), hero, casterCell);
                pylon.activate();
                hero.pos = casterCell + 1;
                hero.HP = hero.HT = 50;
                // Each turn checks opposite neighbors; a complete rotation takes four turns.
                for (int i = 0; i < 4; i++) assertTrue(act(pylon));
                assertTrue("rotation still shocks the hero", hero.HP < hero.HT);
                RoomEffects.Batch arcs = Authority.effects().drainBatch(seat);
                assertNotNull(arcs);
                assertEquals("rotation publishes both arcs each turn", 8L,
                        RoomEffects.decodeWire(arcs.encode(), level.length()).stream()
                                .filter(event -> event.actor == pylon.id() && event.kind == RoomEffects.Kind.LIGHTNING).count());
                remove(level, pylon);

                Elemental.ShockElemental shock = spawn(new Elemental.ShockElemental(), hero, casterCell);
                Mob secondary = spawn(new Guard(), hero, casterCell + 2);
                hero.HP = hero.HT;
                int secondaryHp = secondary.HP;
                shock.attackProc(hero, 20);
                assertEquals("dry primary target does not take extra chain damage", hero.HT, hero.HP);
                assertEquals("nearby actor still takes the native chain damage", secondaryHp - 8, secondary.HP);
                RoomEffects.Batch shockFx = Authority.effects().drainBatch(seat);
                assertNotNull(shockFx);
                assertTrue("the chain is published between its actual endpoints",
                        RoomEffects.decodeWire(shockFx.encode(), level.length()).stream().anyMatch(event ->
                                event.kind == RoomEffects.Kind.LIGHTNING && event.actor == hero.id()
                                        && event.value == secondary.id()));
                level.water[hero.pos] = true;
                shock.attackProc(hero, 20);
                assertEquals("wet primary target also takes the native chain damage", hero.HT - 8, hero.HP);
                level.water[hero.pos] = false;
                remove(level, secondary);
                remove(level, shock);
                hero.pos = startCell;

                TargetedCell.cells = new SparseArray<>();
                DM300 boss = spawn(new DM300(), hero, casterCell);
                Bundle ready = new Bundle();
                boss.storeInBundle(ready);
                ready.put("turns_since_last_ability", 20);
                boss.restoreFromBundle(ready);
                boss.aggro(hero);
                // This seed takes DM-300's initial rockfall branch with both sprites visible.
                Random.pushGenerator(0L);
                try { act(boss); }
                finally { Random.popGenerator(); }
                assertNotNull("rockfall is scheduled in the authority turn", boss.buff(DM300.FallingRockBuff.class));
                assertFalse("rockfall publishes warning cells before impact", TargetedCell.cells.valueList().isEmpty());
                remove(level, boss);

                Ghoul ghoul = spawn(new Ghoul(), hero, casterCell);
                Ghoul other = spawn(new Ghoul(), hero, casterCell + level.width());
                ghoul.HP = 0;
                ghoul.die(hero);
                assertFalse(level.mobs.contains(ghoul));
                assertNotNull("a downed ghoul life-links to its partner", other.buff(Ghoul.GhoulLifeLink.class));
                remove(level, other);

                TargetedCell.cells.clear();
                hero.pos = startCell;
                RipperDemon ripper = spawn(new RipperDemon(), hero, casterCell);
                act(ripper);
                assertFalse("the visible leap has a warning turn", TargetedCell.cells.valueList().isEmpty());
                assertEquals(casterCell, ripper.pos);
                act(ripper);
                assertNotEquals("the prepared leap still executes", casterCell, ripper.pos);
            }
        } finally {
            authority.release();
        }
    }

    private static void verifyKingWaves() {
        Viewer seat = new Viewer();
        Authority authority = Authority.acquire(List.of(seat), 4);
        try (Authority.Scope root = authority.enter()) {
            CityBossLevel level = new CityBossLevel();
            Dungeon.level = level;
            Dungeon.depth = 20;
            level.setSize(15, 48);
            level.mobs = new HashSet<>();
            seat.hero = new Hero();
            seat.hero.pos = CityBossLevel.throne + level.width();
            try (Authority.Scope floor = authority.floor(new Authority.Floor(List.of(seat)));
                 Authority.Scope member = authority.route(seat)) {
                Actor.add(seat.hero);
                Authority.bind(seat.hero);
                Dungeon.challenges = 0;
                checkKingWave(level, seat.hero, 4, 200, 1);
                checkKingWave(level, seat.hero, 8, 100, 4);
                Dungeon.challenges = Challenges.STRONGER_BOSSES;
                checkKingWave(level, seat.hero, 6, 300, 3);
                checkKingWave(level, seat.hero, 12, 150, 4);
            }
        } finally {
            authority.release();
        }
    }

    private static void checkKingWave(CityBossLevel level, Hero hero, int summoned, int gate, int waveSize) {
        DwarfKing king = new DwarfKing();
        int soloHealth = king.HT;
        Bundle state = new Bundle();
        king.storeInBundle(state);
        state.put("phase", 2);
        state.put("summons_made", summoned);
        king.restoreFromBundle(state);
        spawn(king, hero, CityBossLevel.throne + 1);
        assertEquals(soloHealth * 4, king.HT);
        DwarfKing.DKBarrior shield = Buff.affect(king, DwarfKing.DKBarrior.class);
        shield.setShield(gate * 4 + 1);
        act(king);
        assertTrue("the next wave waits for its shield threshold", king.buffs(DwarfKing.Summoning.class).isEmpty());
        shield.decShield();
        act(king);
        assertEquals("the next wave starts at the party-scaled threshold", waveSize, king.buffs(DwarfKing.Summoning.class).size());
        for (DwarfKing.Summoning summon : king.buffs(DwarfKing.Summoning.class)) summon.detach();
        shield.detach();
        remove(level, king);
    }

    private static void verifyCityArenaEntry() {
        Viewer lead = new Viewer(), late = new Viewer(), atGate = new Viewer(), remote = new Viewer();
        List<Viewer> floorSeats = List.of(lead, late, atGate);
        Authority authority = Authority.acquire(List.of(lead, late, atGate, remote), 4);
        try (Authority.Scope root = authority.enter()) {
            Dungeon.challenges = 0;
            Dungeon.depth = 20;
            Dungeon.branch = 0;
            Dungeon.seed = 1;
            CityBossLevel level = new CityBossLevel();
            Dungeon.hero = lead.hero = new Hero();
            Dungeon.level = level;
            level.create();
            int gate = CityBossLevel.throne + level.width();
            while (gate < level.length() && level.map[gate] != Terrain.DOOR) gate += level.width();
            assertTrue("the generated city arena has a lower gate", gate < level.length());
            int inside = gate - level.width();
            lead.hero.pos = inside;
            late.hero = new Hero();
            late.hero.pos = gate + level.width();
            atGate.hero = new Hero();
            atGate.hero.pos = gate;
            remote.hero = new Hero();
            int remoteCell = remote.hero.pos = level.entrance();
            try (Authority.Scope floor = authority.floor(new Authority.Floor(floorSeats))) {
                for (Viewer seat : floorSeats) {
                    try (Authority.Scope member = authority.route(seat)) {
                        Actor.add(seat.hero);
                        Authority.bind(seat.hero);
                    }
                }
                try (Authority.Scope member = authority.route(lead)) {
                    level.occupyCell(lead.hero);
                }
                assertEquals(Terrain.LOCKED_DOOR, level.map[gate]);
                assertEquals(inside, lead.hero.pos);
                assertEquals(remoteCell, remote.hero.pos);
                assertNotEquals(late.hero.pos, atGate.hero.pos);
                for (Hero hero : List.of(late.hero, atGate.hero)) {
                    assertTrue("the sealed gate doesn't strand living teammates", hero.pos / level.width() < gate / level.width());
                    assertTrue(level.passable[hero.pos]);
                    assertSame(hero, Actor.findChar(hero.pos));
                }
            }
        } finally {
            authority.release();
        }
    }

    private static Mob summon(Necromancer necromancer) {
        assertTrue(act(necromancer));
        assertTrue(necromancer.summoning);
        int cell = necromancer.summoningPos;
        assertTrue(act(necromancer));
        assertFalse(necromancer.summoning);
        Mob minion = Dungeon.level.findMob(cell);
        assertNotNull("native minion registered on its summon cell", minion);
        assertSame(minion, Actor.findById(minion.id()));
        return minion;
    }

    private static <T extends Mob> T spawn(T mob, Hero hero, int pos) {
        mob.pos = pos;
        Dungeon.level.mobs.add(mob);
        Actor.add(mob);
        mob.aggro(hero);
        Authority.bind(mob);
        mob.sprite.visible = true;
        assertNull(mob.sprite.parent);
        return mob;
    }

    private static void remove(Level level, Mob mob) {
        level.mobs.remove(mob);
        Actor.remove(mob);
    }

    private static boolean act(Mob mob) {
        Authority.ActorAccess actor = (Authority.ActorAccess) mob;
        actor.authorityBegin();
        try { return actor.authorityAct(); }
        finally { actor.authorityEnd(); }
    }

    private static final class Viewer implements Authority.Member {
        final QuickSlot quickslot = new QuickSlot();
        Hero hero;
        Char target;

        @Override public Hero hero() { return hero; }
        @Override public QuickSlot quickslot() { return quickslot; }
        @Override public boolean[] fov() { return Dungeon.level.heroFOV; }
        @Override public boolean[] visited() { return Dungeon.level.visited; }
        @Override public boolean[] mapped() { return Dungeon.level.mapped; }
        @Override public Char lastTarget() { return target; }
        @Override public void lastTarget(Char value) { target = value; }
    }
}
