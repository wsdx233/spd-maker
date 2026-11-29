package dev.spdmaker.mp.client;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import com.badlogic.gdx.backends.headless.HeadlessPreferences;
import com.badlogic.gdx.files.FileHandle;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Paralysis;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MagesStaff;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingStone;
import com.watabou.noosa.Game;
import com.watabou.utils.FileUtils;
import com.watabou.utils.GameSettings;
import dev.spdmaker.api.Events;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.mp.Multiplayer;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.server.DungeonWorld;
import dev.spdmaker.mp.server.RoomServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

/** Real mirror input -> local connection -> RoomServer.act -> native item/selector callbacks. */
public final class AimTurnsRoomTest {
    @Rule public final TemporaryFolder files = new TemporaryFolder();
    private Hero mage;
    private ThrowingStone stones;
    private Wand embedded;
    private Rat target;
    private int turns;
    private float shotCost;

    @Test public void aimIsFreeAndOnlyTheReleasedShotIsChargedInEitherMode() throws Throwable {
        Path root = files.newFolder().toPath();
        CompletableFuture<Void> result = new CompletableFuture<>();
        new HeadlessApplication(new ApplicationAdapter() {
            @Override public void create() {
                try {
                    Game.version = "4.0.2";
                    Game.versionCode = 922;
                    GameSettings.set(new HeadlessPreferences(new FileHandle(root.resolve("prefs").toFile())));
                    FileUtils.setDefaultFileProperties(FileType.Absolute, Files.createDirectory(root.resolve("saves")) + "/");
                    SPDSettings.supportNagged(true);
                    Authority.markRenderThread(new Game(null, null) {{ requestedReset = false; }});
                    Multiplayer.register();
                    ModRuntime.load("aim_fixture", context -> {
                        context.on(Events.DungeonReady.class, 0, event -> {
                            if (!(Dungeon.hero.belongings.weapon instanceof MagesStaff)) return;
                            mage = Dungeon.hero;
                            target = null;
                            stones = new ThrowingStone();
                            stones.quantity(3);
                            assertTrue(stones.collect(mage.belongings.backpack));
                            Dungeon.quickslot.setSlot(1, stones);
                            embedded = mage.buffs(Wand.Charger.class).iterator().next().wand();
                        });
                        context.on(Events.ActorTurn.class, 0, event -> {
                            if (event.kind == Events.ActorTurn.Kind.HERO && event.actor.id() == mage.id()) {
                                if (target == null) {
                                    target = new Rat();
                                    target.HP = target.HT = 100;
                                    target.defenseSkill = 0;
                                    target.pos = adjacentFloor();
                                    target.state = target.HUNTING;
                                    Dungeon.level.mobs.add(target);
                                    Authority.bind(target);
                                    Actor.add(target);
                                    Buff.prolong(target, Paralysis.class, 50f);
                                }
                                turns++;
                                // Before FLOW rescales world time: measure native personal spend, not packet revisions.
                                shotCost = ((Authority.ActorAccess) mage).authorityTime() - event.time;
                            }
                        });
                    }, path -> null);
                    ModRuntime.freeze();
                    float[] flow = run(DungeonWorld.CombatMode.FLOW);
                    float[] sync = run(DungeonWorld.CombatMode.SYNC);
                    assertArrayEquals(sync, flow, 0.0001f);
                    result.complete(null);
                } catch (Throwable failure) {
                    result.completeExceptionally(failure);
                } finally {
                    Game.instance = null;
                    Gdx.app.exit();
                }
            }
        }, new HeadlessApplicationConfiguration());
        try { result.get(30, TimeUnit.SECONDS); }
        catch (ExecutionException failure) { throw failure.getCause(); }
    }

    private float[] run(DungeonWorld.CombatMode mode) throws Exception {
        try (RoomServer server = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false,
                Game.version, 0x51dL, Wire.Mode.GROUP, mode)) {
            URI uri = URI.create("tcp://127.0.0.1:" + server.address().getPort());
            try (RoomClient host = new RoomClient(uri, Game.version, "Mage", 1, server);
                 RoomClient guest = new RoomClient(uri, Game.version, "Warrior", 0)) {
                until(server, host, guest, () -> host.joined() && guest.joined());
                host.start();
                until(server, host, guest, () -> host.deciding() && guest.deciding() && host.mirror() != null);
                int startingRound = host.snapshot().round;
                host.search(); // Seed a visible stationary target before SYNC samples combat.
                if (host.snapshot().combat) guest.action(Wire.Command.WAIT, 0);
                until(server, host, guest, () -> host.snapshot().round != startingRound && host.deciding());
                assertEquals(mode == DungeonWorld.CombatMode.SYNC, host.snapshot().combat);
                NativeRoom room = new NativeRoom(host, revision -> {});
                NativePlay.begin(room);
                try {
                    room.installFloor(host.mirror(), host.run(), false);
                    int round = host.snapshot().round, before = turns, charges = embedded.curCharges;
                    float time = ((Authority.ActorAccess) mage).authorityTime();
                    int cell = target.pos, hp = target.HP;
                    Wire.Prompt bag = open(server, host, guest, room, false, 1);
                    Wire.Prompt slot = open(server, host, guest, room, true, 0);
                    assertNotEquals(bag.id, slot.id);
                    Wire.Prompt replacement = open(server, host, guest, room, false, 1);
                    host.respond(replacement, 0);
                    until(server, host, guest, () -> host.prompt() == null);
                    Wire.Prompt staff = open(server, host, guest, room, false, 0);
                    host.respond(staff, Dungeon.level.length() + 1);
                    until(server, host, guest, host::deciding); // Rejected: same selector can be answered again.
                    assertSame(staff, host.prompt());
                    host.respond(staff, mage.pos + 1); // No Shield Battery on this starting mage.
                    until(server, host, guest, () -> host.prompt() == null);
                    assertEquals(round, host.snapshot().round);
                    assertEquals(before, turns);
                    assertEquals(time, ((Authority.ActorAccess) mage).authorityTime(), 0f);
                    assertEquals(3, stones.quantity());
                    assertEquals(charges, embedded.curCharges);

                    float[] cost = new float[2];
                    for (int i = 0; i < 2; ++i) {
                        Wire.Prompt shot = open(server, host, guest, room, i == 0, i);
                        int previous = host.snapshot().round;
                        host.respond(shot, cell + 1);
                        if (host.snapshot().combat) guest.action(Wire.Command.WAIT, 0);
                        until(server, host, guest, () -> host.prompt() == null && host.snapshot().round != previous);
                        assertEquals(before + i + 1, turns);
                        cost[i] = shotCost;
                        assertTrue("an actual shot must spend native time", cost[i] > 0);
                        assertEquals(charges - 1, embedded.curCharges);
                        assertEquals(i == 0 ? 3 : 2, stones.quantity());
                        if (i == 0) assertTrue("the authority bolt hit the target", target.HP < hp);
                    }
                    return cost;
                } finally { NativePlay.beforeSceneCreate(null); }
            }
        }
    }

    private static Wire.Prompt open(RoomServer server, RoomClient host, RoomClient guest, NativeRoom room,
                                    boolean quickslot, int slot) throws Exception {
        room.installFloor(host.mirror(), host.run(), false);
        Wire.Prompt previous = host.prompt();
        if (quickslot) NativePlay.quickslot(slot);
        else {
            Item item = Dungeon.quickslot.getItem(slot);
            assertTrue(NativePlay.useItem(item, Dungeon.hero, item.defaultAction()));
        }
        until(server, host, guest, () -> host.prompt() != null && host.prompt() != previous);
        assertEquals(Wire.PromptKind.CELL, host.prompt().kind);
        assertEquals(quickslot, host.prompt().openerId > 0);
        return host.prompt();
    }

    private static int adjacentFloor() {
        for (int y = -1; y <= 1; ++y) for (int x = -1; x <= 1; ++x) {
            int cell = Dungeon.hero.pos + y * Dungeon.level.width() + x;
            if ((x != 0 || y != 0) && Dungeon.level.insideMap(cell) && Dungeon.level.passable[cell]
                    && Actor.findChar(cell) == null && Dungeon.level.heroFOV[cell]) return cell;
        }
        throw new AssertionError("No adjacent firing cell");
    }

    private static void until(RoomServer server, RoomClient host, RoomClient guest, BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
        do {
            host.tick(); guest.tick(); server.tick(); host.tick(); guest.tick();
            assertNull(server.failure(), server.failure());
            if (condition.getAsBoolean()) return;
            Thread.sleep(2);
        } while (System.nanoTime() < end);
        fail("Room did not settle: " + host.status() + " / " + guest.status());
    }
}
