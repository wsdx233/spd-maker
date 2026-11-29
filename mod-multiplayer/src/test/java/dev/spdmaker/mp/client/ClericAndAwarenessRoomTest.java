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
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.WaterOfAwareness;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.WaterOfHealth;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Awareness;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Hunger;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Poison;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.ClericSpell;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.GuidingLight;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.HolyWard;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.HolyWeapon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.RecallInscription;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.Ankh;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HolyTome;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfAggression;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.curses.Wayward;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Shortsword;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.watabou.noosa.Game;
import com.watabou.utils.FileUtils;
import com.watabou.utils.GameSettings;
import com.watabou.utils.PathFinder;
import dev.spdmaker.api.Events;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.bridge.NativePlay;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.*;

public final class ClericAndAwarenessRoomTest {
    @Rule public final TemporaryFolder files = new TemporaryFolder();
    private RoomServer server;
    private RoomClient client;
    private NativeRoom room;
    private Hero caster;
    private Rat rat;
    private Shortsword sword;
    private Level floor;
    private int heroWell, itemWell, secret;
    private int healthStep, healthThrow;
    private boolean prepareRecall, prepareHealth;

    @Test public void nativeClericCastsAndBothWellInteractionsSurviveWithoutAScene() throws Throwable {
        Path root = files.newFolder().toPath();
        CompletableFuture<Void> done = new CompletableFuture<>();
        new HeadlessApplication(new ApplicationAdapter() {
            @Override public void create() {
                try { runRoom(root); done.complete(null); }
                catch (Throwable failure) { done.completeExceptionally(failure); }
                finally { Gdx.app.exit(); }
            }
        }, new HeadlessApplicationConfiguration());
        try { done.get(30, TimeUnit.SECONDS); }
        catch (ExecutionException failure) { throw failure.getCause(); }
    }

    private void runRoom(Path root) throws Exception {
        Game.version = "4.0.2";
        Game.versionCode = 922;
        GameSettings.set(new HeadlessPreferences(new FileHandle(root.resolve("prefs").toFile())));
        FileUtils.setDefaultFileProperties(FileType.Absolute, Files.createDirectory(root.resolve("saves")) + "/");
        SPDSettings.supportNagged(true);
        Game game = new Game(null, null) {{ requestedReset = false; }};
        Authority.markRenderThread(game);
        Multiplayer.register();
        // Only set up state; never call any spell, pressCell, or identification logic from the fixture.
        ModRuntime.load("cleric_well_fixture", ctx -> ctx.on(Events.ItemUsed.class, 0, event -> {
            if (prepareHealth && Item.AC_THROW.equals(event.action)) {
                prepareHealth = false;
                prepareHealthWells();
            }
            if (!HolyTome.AC_CAST.equals(event.action)) return;
            assertTrue(Authority.active());
            if (caster == null) prepareFloor();
            if (prepareRecall) {
                ((HolyTome) caster.belongings.artifact).directCharge(3);
                caster.upgradeTalent(Talent.RECALL_INSCRIPTION);
                Buff.prolong(caster, RecallInscription.UsedItemTracker.class, 10f).item = StoneOfAggression.class;
                prepareRecall = false;
            }
        }), path -> null);
        ModRuntime.freeze();
        try (RoomServer host = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false,
                Game.version, 0x51dL, Wire.Mode.SPLIT);
             RoomClient cleric = new RoomClient(URI.create("tcp://127.0.0.1:" + host.address().getPort()),
                     Game.version, "Cleric", HeroArchetypes.roomSlot(HeroClass.CLERIC), host)) {
            server = host;
            client = cleric;
            until("join", client::joined);
            client.start();
            until("starting cleric mirror", () -> client.mirror() != null && client.deciding());
            room = new NativeRoom(client, revision -> {});
            NativePlay.begin(room);
            try {
                install();
                assertEquals(HeroClass.CLERIC, Dungeon.hero.heroClass);
                assertSame(Dungeon.hero.belongings.artifact, Dungeon.quickslot.getItem(0));
                assertTrue(Dungeon.quickslot.getItem(0) instanceof HolyTome);
                assertEquals("3/3", tome().status());
                assertTrue(tome().actions(Dungeon.hero).contains(HolyTome.AC_CAST));
                cast(HolyWeapon.INSTANCE, 2, null);
                assertNotSame(caster, Dungeon.hero);
                assertNotNull(caster.buff(HolyWeapon.HolyWepBuff.class));
                assertNotNull(Dungeon.hero.buff(HolyWeapon.HolyWepBuff.class));
                assertEquals("1/3", tome().status());
                cast(HolyWard.INSTANCE, 1, null);
                assertNotNull(caster.buff(HolyWard.HolyArmBuff.class));
                assertNotNull(Dungeon.hero.buff(HolyWard.HolyArmBuff.class));
                assertEquals("0/3", tome().status());

                prepareRecall = true;
                cast(GuidingLight.INSTANCE, 1, Wire.PromptKind.CELL);
                finishResponse(0); // cancelling the native target must spend no charge
                assertEquals(80, rat.HP);
                assertEquals("3/3", tome().status());
                cast(GuidingLight.INSTANCE, 1, Wire.PromptKind.CELL);
                finishResponse(rat.pos + 1);
                assertTrue("native light inflicted damage", rat.HP > 0 && rat.HP < 80);
                assertNotNull(rat.buff(GuidingLight.Illuminated.class));
                assertEquals("2/3", tome().status());
                assertEquals(rat.HP, Dungeon.level.findMob(rat.pos).HP);
                assertEquals(StoneOfAggression.class, Dungeon.hero.buff(RecallInscription.UsedItemTracker.class).item);

                cast(RecallInscription.INSTANCE, 2, Wire.PromptKind.CELL);
                finishResponse(rat.pos + 1);
                assertNotNull("the transient recalled stone actually activated", rat.buff(StoneOfAggression.Aggression.class));
                assertNull(Dungeon.hero.buff(RecallInscription.UsedItemTracker.class));
                assertTrue(tome().status().startsWith("0/"));

                // A known item is ejected without using up the well.
                throwIntoWell(Dungeon.hero.belongings.getItem(Food.class));
                assertNull(floor.heaps.get(itemWell));
                assertEquals(Terrain.WELL, Dungeon.level.map[itemWell]);

                Shortsword mirrored = Dungeon.hero.belongings.getItem(Shortsword.class);
                assertNotNull(mirrored);
                assertFalse(mirrored.isIdentified());
                throwIntoWell(mirrored);
                assertSame(sword, floor.heaps.get(itemWell).peek());
                assertTrue(sword.isIdentified());
                assertEquals(Terrain.EMPTY_WELL, Dungeon.level.map[itemWell]);
                assertTrue(Dungeon.level.heaps.get(itemWell).peek().isIdentified());
                assertEquals(Terrain.WELL, Dungeon.level.map[heroWell]);
                assertNull(caster.buff(Awareness.class));
                assertFalse(caster.belongings.weapon.isIdentified());
                assertEquals(Terrain.SECRET_DOOR, floor.map[secret]);

                assertNull(floor.blobs.get(WaterOfAwareness.class).emitter);
                Dungeon.hero.handle(heroWell); // same input path as a tap in GameScene
                until("hero steps into second well", () -> client.member().cell == heroWell && client.deciding());
                install();
                assertNotNull(Dungeon.hero.buff(Awareness.class));
                assertTrue(Dungeon.hero.belongings.weapon.isIdentified());
                assertEquals(Terrain.DOOR, floor.map[secret]);
                assertEquals(Terrain.EMPTY_WELL, Dungeon.level.map[heroWell]);

                prepareHealth = true;
                Ankh ankh = Dungeon.hero.belongings.getItem(Ankh.class);
                assertNotNull(ankh);
                assertFalse(ankh.isBlessed());
                assertTrue(NativePlay.useItem(ankh, Dungeon.hero, Item.AC_THROW));
                awaitPrompt(Wire.PromptKind.CELL);
                finishResponse(healthThrow + 1);
                assertTrue(((Ankh) Dungeon.level.heaps.get(healthThrow).peek()).isBlessed());
                assertEquals(Terrain.EMPTY_WELL, Dungeon.level.map[healthThrow]);
                assertEquals(Terrain.WELL, Dungeon.level.map[healthStep]);
                assertNull(floor.blobs.get(WaterOfHealth.class).emitter);
                assertTrue(Dungeon.hero.HP < Dungeon.hero.HT);
                assertTrue(Dungeon.hero.belongings.weapon.cursed);
                assertNotNull(Dungeon.hero.buff(Poison.class));
                assertTrue(Dungeon.hero.buff(Hunger.class).isStarving());

                Dungeon.hero.handle(healthStep);
                until("hero steps into life well", () -> client.member().cell == healthStep && client.deciding()
                        && !client.presentationPending());
                install();
                assertEquals(Dungeon.hero.HT, Dungeon.hero.HP);
                assertNull(Dungeon.hero.buff(Poison.class));
                assertTrue(Dungeon.hero.buff(Hunger.class).hunger() < Hunger.HUNGRY);
                assertFalse(Dungeon.hero.belongings.weapon.cursed);
                assertFalse(((Weapon) Dungeon.hero.belongings.weapon).hasCurseEnchant());
                assertEquals(Terrain.EMPTY_WELL, Dungeon.level.map[healthStep]);
            } finally { NativePlay.beforeSceneCreate(null); }
        } finally { Game.instance = null; }
    }

    private void prepareFloor() {
        caster = Dungeon.hero;
        floor = Dungeon.level;
        caster.belongings.weapon.levelKnown = false;
        sword = new Shortsword();
        assertTrue(sword.collect(caster.belongings.backpack));
        assertTrue(new Ankh().collect(caster.belongings.backpack));
        int[] cells = new int[4];
        int n = 0;
        for (int offset : PathFinder.NEIGHBOURS8) {
            int c = caster.pos + offset;
            if (floor.insideMap(c) && !floor.pit[c] && Actor.findChar(c) == null && floor.heaps.get(c) == null
                    && floor.traps.get(c) == null && floor.plants.get(c) == null) {
                cells[n++] = c;
                if (n == cells.length) break;
            }
        }
        assertEquals("four free neighbors at seed entrance", cells.length, n);
        rat = new Rat();
        rat.pos = cells[0];
        Level.set(rat.pos, Terrain.EMPTY);
        rat.HT = rat.HP = 80;
        rat.state = rat.PASSIVE;
        floor.mobs.add(rat);
        Actor.add(rat);
        Authority.bind(rat);
        itemWell = cells[1];
        heroWell = cells[2];
        secret = cells[3];
        Level.set(secret, Terrain.SECRET_DOOR);
        for (int c : new int[]{heroWell, itemWell}) {
            Level.set(c, Terrain.WELL);
            WaterOfAwareness well = Blob.seed(c, 1, WaterOfAwareness.class);
            Actor.add(well);
            assertNull(well.emitter);
        }
    }

    private void prepareHealthWells() {
        for (int offset : PathFinder.NEIGHBOURS8) {
            int cell = caster.pos + offset;
            if (!floor.insideMap(cell) || floor.pit[cell] || Actor.findChar(cell) != null
                    || floor.heaps.get(cell) != null || floor.traps.get(cell) != null || floor.plants.get(cell) != null) continue;
            Level.set(cell, Terrain.WELL);
            Actor.add(Blob.seed(cell, 1, WaterOfHealth.class));
            if (healthStep == 0) healthStep = cell;
            else {
                healthThrow = cell;
                break;
            }
        }
        assertTrue("two free cells near the cleric", healthThrow > 0);
        caster.HP = caster.HT / 2;
        caster.buff(Hunger.class).affectHunger(-Hunger.STARVING);
        Buff.affect(caster, Poison.class).set(20f);
        caster.belongings.weapon.cursed = true;
        ((Weapon) caster.belongings.weapon).enchant(new Wayward());
    }

    private void throwIntoWell(Item item) throws Exception {
        assertNotNull(item);
        assertTrue(NativePlay.useItem(item, Dungeon.hero, Item.AC_THROW));
        awaitPrompt(Wire.PromptKind.CELL);
        finishResponse(itemWell + 1);
    }

    private HolyTome tome() { return (HolyTome) Dungeon.quickslot.getItem(0); }
    private void install() throws Exception { room.installFloor(client.mirror(), client.run(), false); }

    private void cast(ClericSpell spell, int cost, Wire.PromptKind followup) throws Exception {
        tome().execute(Dungeon.hero); // native quickslot's default action, not a fabricated item ID
        awaitPrompt(Wire.PromptKind.OPTIONS);
        String label = Messages.titleCase(spell.name()) + " (" + cost + ")";
        int choice = client.prompt().options.indexOf(label);
        assertTrue("missing " + label + " in " + client.prompt().options, choice >= 0);
        if (followup == null) finishResponse(choice + 1);
        else {
            client.respond(client.prompt(), choice + 1);
            awaitPrompt(followup);
        }
    }

    private void finishResponse(int value) throws Exception {
        int before = client.mirror().revision;
        int snapshotBefore = client.snapshot().revision;
        client.respond(client.prompt(), value);
        until("applied response " + value, () -> client.prompt() == null && client.deciding()
                && client.snapshot().revision > snapshotBefore && (value == 0 || client.mirror().revision > before)
                && !client.presentationPending());
        install();
    }

    private void awaitPrompt(Wire.PromptKind kind) throws Exception {
        until(kind.name(), () -> client.prompt() != null && client.prompt().kind == kind && client.deciding());
    }

    private void until(String stage, BooleanSupplier ready) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            client.tick();
            server.tick();
            client.tick();
            assertNull(server.failure(), server.failure());
            assertFalse(client.status(), client.stopped());
            if (ready.getAsBoolean()) return;
            Thread.sleep(2);
        } while (System.nanoTime() < deadline);
        fail(stage + ": " + client.status());
    }
}
