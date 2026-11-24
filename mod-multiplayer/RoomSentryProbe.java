package dev.spdmaker.mp.server;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.Room;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.SentryRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.standard.EmptyRoom;
import com.watabou.noosa.Game;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.mp.client.NativeSentryProbe;
import dev.spdmaker.mp.client.RoomClient;
import dev.spdmaker.mp.protocol.Wire;

import java.lang.reflect.Field;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Real TCP room and native actor scheduler; only the floor layout and test HP are controlled. */
final class RoomSentryProbe {
    static void run() throws Exception {
        try (RoomServer room = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false, Game.version, 1L, Wire.Mode.SPLIT);
             RoomClient walker = connect(room, "Sentry walker", 0)) {
            pump(room, walker, walker, walker::joined);
            try (RoomClient teammate = connect(room, "Sentry teammate", 1)) {
                pump(room, walker, teammate, teammate::joined);
                walker.start();
                pump(room, walker, teammate, () -> walker.snapshot() != null && teammate.snapshot() != null
                        && walker.snapshot().depth == 1 && teammate.snapshot().depth == 1);
                DungeonWorld world = (DungeonWorld) field(RoomServer.class, "world").get(room);
                Fixture fixture = floor(world, walker.playerId(), teammate.playerId());
                int revision = walker.snapshot().revision;
                // The fixture changes native state outside RoomServer's normal action path.
                var worldChanged = RoomServer.class.getDeclaredMethod("worldChanged");
                worldChanged.setAccessible(true);
                worldChanged.invoke(room);
                pump(room, walker, teammate, () -> walker.snapshot().revision > revision && NativeSentryProbe.current(walker));
                NativeSentryProbe replay = new NativeSentryProbe(walker);
                replay.capture();
                check(entity(walker, Wire.Kind.MOB, fixture.sentry) == null, "sentry visible through the closed door");

                turn(room, walker, teammate, replay, walker, Wire.Command.MOVE, fixture.door);
                check(entity(walker, Wire.Kind.MOB, fixture.sentry) != null, "opening the door did not reveal the sentry");
                // Take the test alcove's safe doorway one tile from the sentry. The nearest
                // visible hero is now the wrong target, even while the walker is in danger.
                turn(room, walker, teammate, replay, teammate, Wire.Command.MOVE, fixture.lookout);
                check(entity(teammate, Wire.Kind.PLAYER, teammate.playerId()).cell == fixture.lookout,
                        "safe teammate did not reach the nearer lookout");
                for (int cell = fixture.door + 1; cell <= fixture.danger; cell++) {
                    turn(room, walker, teammate, replay, walker, Wire.Command.MOVE, cell);
                    check(entity(walker, Wire.Kind.PLAYER, walker.playerId()).cell == cell, "walk into sentry room failed");
                }
                int hp = fixture.hp;
                check(entity(walker, Wire.Kind.PLAYER, walker.playerId()).hp == hp, "initial charge skipped");
                // The walker submits no more actions. The safe teammate alone advances the floor.
                turn(room, walker, teammate, replay, teammate, Wire.Command.WAIT, 0);
                check(entity(walker, Wire.Kind.PLAYER, walker.playerId()).hp == hp, "initial charge fired a turn too soon");
                for (int i = 0; i < 6 && entity(walker, Wire.Kind.PLAYER, walker.playerId()).hp == hp; i++) {
                    turn(room, walker, teammate, replay, teammate, Wire.Command.WAIT, 0);
                }
                int shot = entity(walker, Wire.Kind.PLAYER, walker.playerId()).hp;
                check(shot < hp && shot >= hp - 5, "expected exactly one native ray hit on the idle player");
                check(entity(teammate, Wire.Kind.PLAYER, teammate.playerId()).hp == fixture.hp, "safe seat took damage");
                turn(room, walker, teammate, replay, teammate, Wire.Command.WAIT, 0);
                check(entity(walker, Wire.Kind.PLAYER, walker.playerId()).hp < shot, "repeat shot did not observe native cooldown");
                turn(room, walker, teammate, replay, walker, Wire.Command.MOVE, fixture.danger - 1);
                int safeHp = entity(walker, Wire.Kind.PLAYER, walker.playerId()).hp;
                turn(room, walker, teammate, replay, teammate, Wire.Command.WAIT, 0);
                check(entity(walker, Wire.Kind.PLAYER, walker.playerId()).hp == safeHp, "ray fired at a player on safe terrain");

                replay.run(fixture.door, fixture.danger, fixture.sentry, fixture.hp, safeHp);
                walker.chat("Sentry probe survived");
                pump(room, walker, teammate, () -> teammate.messages().stream().anyMatch(msg -> "Sentry probe survived".equals(msg.text)));
                check(walker.joined() && teammate.joined(), "client disconnected after the shot");
            }
        }
        System.out.println("PASS Sentry: real room TCP, door reveal, idle-seat targeting/cooldown, native particles, beam, audio and HP; no disconnect");
    }

    private static Fixture floor(DungeonWorld world, int walkerId, int teammateId) throws Exception {
        LevelWorldContext floor = world.currentFloor(walkerId);
        DungeonWorld.Player walker = floor.members.stream().filter(p -> p.seat.id == walkerId).findFirst().orElseThrow();
        DungeonWorld.Player teammate = floor.members.stream().filter(p -> p.seat.id == teammateId).findFirst().orElseThrow();
        Authority authority = (Authority) field(DungeonWorld.class, "authority").get(world);
        try (Authority.Scope entered = authority.enter();
             Authority.Scope mounted = floor.mount(authority, (Authority.ActorAccess) walker.hero, true);
             Authority.Scope routed = authority.route(walker)) {
            Level level = Dungeon.level;
            for (Mob mob : List.copyOf(level.mobs)) Actor.remove(mob);
            level.mobs.clear();
            level.heaps.clear();
            level.traps.clear();
            level.plants.clear();
            level.blobs.clear();
            level.transitions.clear();
            Arrays.fill(level.map, Terrain.WALL);
            SentryRoom sentryRoom = new SentryRoom();
            sentryRoom.set(4, 4, 12, 12);
            Room.Door door = new Room.Door(4, 6);
            sentryRoom.connected.put(new EmptyRoom(), door);
            sentryRoom.paint(level); // Generated by the real room painter, including nested EmptyRoom.
            int doorCell = level.pointToCell(door);
            level.map[doorCell] = Terrain.DOOR;
            level.map[doorCell - 1] = Terrain.EMPTY;
            walker.hero.pos = doorCell - 1;
            walker.hero.HT = walker.hero.HP = teammate.hero.HT = teammate.hero.HP = 80;
            field(Hero.class, "defenseSkill").setInt(walker.hero, 0);
            SentryRoom.Sentry sentry = (SentryRoom.Sentry) level.mobs.iterator().next();
            int lookout = sentry.pos + 1; // Fixture-only door onto the eastern perimeter.
            level.map[lookout] = Terrain.DOOR;
            level.map[lookout + 1] = Terrain.EMPTY;
            teammate.hero.pos = lookout + 1;
            Authority.bind(sentry);
            Actor.add(sentry);
            level.buildFlagMaps();
            level.cleanWalls();
            floor.rosterChanged = true;
            world.refreshVision(floor);
            int danger = doorCell + 1;
            while (level.map[danger] == Terrain.EMPTY) danger++;
            check(level.map[danger] == Terrain.EMPTY_SP, "fixture does not lead to native sentry terrain");
            return new Fixture(doorCell, lookout, danger, sentry.id(), walker.hero.HP);
        }
    }

    private static void turn(RoomServer room, RoomClient walker, RoomClient teammate, NativeSentryProbe replay,
                             RoomClient actor, Wire.Command command, int cell) throws Exception {
        int round = actor.snapshot().round;
        actor.action(command, cell);
        pump(room, walker, teammate, () -> actor.snapshot().round != round);
        int resolved = actor.snapshot().revision;
        pump(room, walker, teammate, () -> walker.snapshot().revision >= resolved && NativeSentryProbe.current(walker));
        replay.capture();
    }

    private static RoomClient connect(RoomServer room, String name, int archetype) {
        return new RoomClient(URI.create("tcp://127.0.0.1:" + room.address().getPort()), Game.version, name, archetype);
    }

    private static void pump(RoomServer room, RoomClient walker, RoomClient teammate, BooleanSupplier ready) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        do {
            room.tick();
            walker.tick();
            if (walker != teammate) teammate.tick();
            check(room.failure() == null, "authority failed: " + room.failure());
            check(!walker.status().contains("reconnecting") && !teammate.status().contains("reconnecting"), "client disconnected");
            if (ready.getAsBoolean()) return;
            Thread.sleep(2);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Sentry room timed out: " + walker.status() + ", " + teammate.status());
    }

    private static Wire.Entity entity(RoomClient client, Wire.Kind kind, int id) {
        return client.snapshot().entities.stream().filter(entry -> entry.kind == kind && entry.id == id).findFirst().orElse(null);
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static final class Fixture {
        final int door, lookout, danger, sentry, hp;
        Fixture(int door, int lookout, int danger, int sentry, int hp) {
            this.door = door;
            this.lookout = lookout;
            this.danger = danger;
            this.sentry = sentry;
            this.hp = hp;
        }
    }
}
