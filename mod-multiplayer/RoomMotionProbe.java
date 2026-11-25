package dev.spdmaker.mp.server;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.ToxicGas;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.effects.CellEmitter;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.BloodParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.LeafParticle;
import com.shatteredpixel.shatteredpixeldungeon.items.Gold;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingStone;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.WornDartTrap;
import com.shatteredpixel.shatteredpixeldungeon.plants.Sungrass;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.MirrorMapArt;
import dev.spdmaker.bridge.RegisteredPlant;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.mp.client.NativeMotionProbe;
import dev.spdmaker.mp.protocol.MirrorSections;
import dev.spdmaker.mp.protocol.Wire;
import org.json.JSONArray;
import org.json.JSONObject;

/** Authority creates the real per-seat mirror packets consumed by the native sprite probe. */
final class RoomMotionProbe {
    private static final WorldMirror.Metadata metadata = new WorldMirror.Metadata();

    static void run() throws Exception {
        Wire.Mirror[] frames = new Wire.Mirror[6];
        Wire.Mirror[][] crowds = new Wire.Mirror[4][];
        Wire.Mirror[] handoff;
        int start, door, grass, dark, lit, stash, casualtyCell, heroId, ratId, ratHp, heroHp, guardId, casualtyId;
        int allyId, allyFrom, allyTo;
        try (DungeonWorld world = new DungeonWorld(List.of(new DungeonWorld.Seat(1, "Walker", 0),
                new DungeonWorld.Seat(2, "Ally", 1)), 1, Wire.Mode.SPLIT)) {
            Field field = DungeonWorld.class.getDeclaredField("authority");
            field.setAccessible(true);
            Authority authority = (Authority) field.get(world);
            LevelWorldContext floor = world.currentFloor(1);
            DungeonWorld.Player walker = floor.members.get(0);
            Hero hero = walker.hero;
            Hero ally = floor.members.get(1).hero;
            try (Authority.Scope entered = authority.enter();
                 Authority.Scope mounted = floor.mount(authority, (Authority.ActorAccess) hero, true);
                 Authority.Scope routed = authority.route(walker)) {
                Level level = Dungeon.level;
                Arrays.fill(walker.visited(), false);
                Arrays.fill(walker.mapped(), false);
                byte[] remembered = new byte[level.length()];
                Arrays.fill(remembered, (byte) 255);
                WorldMirror.Statics statics = new WorldMirror.Statics();
                int width = level.width();
                start = 4 + 4 * width;
                door = start + 1;
                grass = door + 1;
                dark = grass + width + 1;
                lit = dark - width;
                stash = grass + width;
                casualtyCell = grass - width;
                allyFrom = start - 1;
                allyTo = start - width;
                ally.pos = allyFrom;
                allyId = ally.id();
                Level.set(allyFrom, Terrain.EMPTY);
                Level.set(allyTo, Terrain.GRASS);
                for (Mob mob : List.copyOf(level.mobs)) Actor.remove(mob);
                level.mobs.clear();
                level.heaps.clear();
                level.plants.clear();
                level.traps.clear();
                level.blobs.clear();
                Level.set(start, Terrain.EMPTY);
                Level.set(door, Terrain.DOOR);
                Level.set(door - width, Terrain.EMPTY);
                Level.set(grass, Terrain.HIGH_GRASS);
                Level.set(dark, Terrain.EMPTY);
                Level.set(lit, Terrain.EMPTY);
                Level.set(stash, Terrain.TRAP);
                Level.set(casualtyCell, Terrain.EMPTY);
                Heap chest = new Heap();
                chest.type = Heap.Type.CHEST;
                chest.pos = stash;
                chest.items.add(new ThrowingStone());
                level.heaps.put(stash, chest);
                Sungrass plant = new Sungrass();
                plant.pos = stash;
                level.plants.put(stash, plant);
                level.traps.put(stash, new WornDartTrap().set(stash).reveal());
                ToxicGas gas = new ToxicGas();
                gas.seed(level, stash, 10);
                gas.seed(level, dark, 5); // Unknown adjacent density must not be sent.
                level.blobs.put(ToxicGas.class, gas);
                hero.pos = start;
                heroId = hero.id();
                heroHp = hero.HP;
                Rat rat = rat(level, dark);
                Rat guard = rat(level, stash);
                guard.state = guard.SLEEPING;
                Rat casualty = rat(level, casualtyCell);
                guardId = guard.id();
                casualtyId = casualty.id();
                ratId = rat.id();
                ratHp = rat.HP;
                setSight(walker, start, door - width);
                RoomEffects room = Authority.effects();
                room.drain(walker);
                WorldMirror first = capture(walker, remembered, statics);
                frames[0] = first.delta(null, 1, 0).packet();

                hero.sprite.move(start, door);
                hero.move(door);
                if (level.map[door] != Terrain.OPEN_DOOR) throw new AssertionError("native step did not open the door");
                setSight(walker, start, door - width, door, grass, stash, casualtyCell);
                statics.observe(walker, level); // End of the movement act, before the same-round attacks.
                guard.notice();
                guard.state = guard.HUNTING;
                guard.sprite.hideAlert(); // A later mob turn can share this publication.
                guard.HP--;
                RoomEffects.health(guard);
                RoomEffects.death(casualty);
                level.mobs.remove(casualty);
                Actor.remove(casualty);
                Heap drop = new Heap();
                drop.pos = casualtyCell;
                drop.items.add(new Gold(2));
                level.heaps.put(casualtyCell, drop);
                hero.HP--;
                RoomEffects.health(hero);
                WorldMirror opened = capture(walker, remembered, statics);
                frames[1] = opened.delta(first, 2, 1).packet();
                JSONObject reveal = section(frames[1], MirrorSections.ENTITIES).getJSONObject("reveal");
                if (recordAt(reveal, "heaps", stash) == null || recordAt(reveal, "plants", stash) == null
                        || recordAt(reveal, "traps", stash) == null || recordAt(reveal, "heaps", casualtyCell) != null) {
                    throw new AssertionError("entity reveal lost its step-time statics or included a later drop");
                }
                // A heap can change between publications while still in sight. The
                // losing-sight boundary, not either publication, must freeze this 7.
                drop.peek().quantity(7);

                // Only the destination remains visible after the turn around the door/into grass.
                walker.fov()[grass] = false;
                hero.sprite.move(door, grass);
                hero.move(grass);
                boolean[] nextSight = new boolean[level.length()];
                nextSight[grass] = true;
                statics.leaving(level, walker.fov(), nextSight);
                setSight(walker, grass);
                // Remove everything offscreen. The packet must continue to report exactly what was seen.
                drop.peek().quantity(17);
                level.heaps.remove(casualtyCell);
                chest.items.clear();
                level.heaps.remove(stash);
                level.plants.remove(stash);
                level.traps.remove(stash);
                Level.set(stash, Terrain.EMPTY);
                WorldMirror rounded = capture(walker, remembered, statics);
                frames[2] = rounded.delta(opened, 3, 2).packet();
                assertGoldMemory(frames[2], casualtyCell, 7);

                rat.sprite.move(dark, lit);
                rat.move(lit);
                setSight(walker, grass, lit, stash);
                RoomEffects.projectile(hero, lit, rat, new ThrowingStone());
                rat.HP--;
                RoomEffects.health(rat);
                WorldMirror arrival = capture(walker, remembered, statics);
                frames[3] = arrival.delta(rounded, 4, 3).packet();

                rat.sprite.jump(lit, dark, 2f, .1f, null);
                rat.move(dark);
                setSight(walker, grass);
                WorldMirror departed = capture(walker, remembered, statics);
                frames[4] = departed.delta(arrival, 5, 4).packet();

                Heap allyDiscovery = new Heap();
                allyDiscovery.pos = allyTo;
                allyDiscovery.items.add(new Gold(5));
                level.heaps.put(allyTo, allyDiscovery);
                ally.sprite.move(allyFrom, allyTo);
                ally.pos = allyTo;
                setSight(walker, grass, allyTo);
                statics.observe(walker, level);
                frames[5] = capture(walker, remembered, statics).delta(departed, 6, 5).packet();
                checkStaticMutations(walker, remembered, statics, allyTo);
                for (int i = 0; i < crowds.length; i++) {
                    boolean repeat = i == 3;
                    crowds[i] = crowd(walker, repeat ? 1 : i + 1, repeat, false);
                }
                handoff = crowd(walker, 1, false, true);
            }
        }
        NativeMotionProbe.run(frames, start, door, grass, dark, lit, stash, casualtyCell, heroId, ratId, ratHp, heroHp,
                guardId, casualtyId, allyId, allyFrom, allyTo, crowds, handoff);
        checkSplitPublications();
    }

    private static Wire.Mirror[] crowd(DungeonWorld.Player walker, int enemies, boolean repeat, boolean handoff) throws Exception {
        Level level = Dungeon.level;
        for (Mob mob : List.copyOf(level.mobs)) Actor.remove(mob);
        level.mobs.clear();
        int origin = 2 + 2 * level.width();
        int grass = origin + 1, pool = origin + 2;
        int[] sight = new int[(1 + enemies) * 2 + 1];
        Rat[] rats = new Rat[enemies];
        Hero hero = walker.hero;
        for (int i = 0; i <= enemies; i++) {
            int cell = origin + i * level.width();
            for (int dx = 0; dx < 2; dx++) {
                sight[i * 2 + dx] = cell + dx;
                Level.set(cell + dx, Terrain.EMPTY);
            }
            if (i == 0) hero.pos = cell;
            else {
                rats[i - 1] = rat(level, cell);
                rats[i - 1].sprite.showAlert();
            }
        }
        Level.set(origin, Terrain.WATER);
        Level.set(grass, Terrain.FURROWED_GRASS);
        Level.set(pool, Terrain.WATER);
        sight[sight.length - 1] = pool;
        Arrays.fill(walker.visited(), false);
        Arrays.fill(walker.mapped(), false);
        setSight(walker, sight);
        byte[] remembered = new byte[level.length()];
        Arrays.fill(remembered, (byte) 255);
        WorldMirror.Statics statics = new WorldMirror.Statics();
        Authority.effects().drain(walker);
        WorldMirror before = capture(walker, remembered, statics);
        hero.sprite.move(origin, origin + 1);
        hero.move(grass); // HighGrass.trample on the moving hero's occupied destination.
        // The native sprite supplies the motion's ripple at origin. Exercise a separate wire cue.
        GameScene.ripple(pool);
        if (level.map[grass] != Terrain.GRASS) throw new AssertionError("grass did not trample");
        RoomEffects.logLine();
        RoomEffects.log("Crowd step");
        for (Rat rat : rats) {
            rat.sprite.hideAlert(); // Mob.act updates its notice icon before calling moveSprite
            int from = rat.pos;
            rat.move(from + 1);
            if (repeat || handoff) rat.sprite.jump(from, rat.pos, 2f, handoff ? .25f : .15f, null);
            else rat.sprite.move(from, rat.pos);
        }
        if (repeat) {
            hero.sprite.move(origin + 1, origin);
            hero.move(origin);
            CellEmitter.get(hero.pos).burst(LeafParticle.LEVEL_SPECIFIC, 4); // cell-origin, but actor-attributed
        }
        if (enemies == 2) {
            CellEmitter.get(grass).burst(BloodParticle.BURST, 4); // actorless, but still an impact
        }
        if (enemies == 2 || repeat) {
            hero.HP--;
            RoomEffects.health(hero);
        }
        WorldMirror after = capture(walker, remembered, statics);
        if (handoff) {
            hero.sprite.move(grass, pool);
            hero.move(pool);
            rats[0].HP--;
            RoomEffects.health(rats[0]);
            WorldMirror next = capture(walker, remembered, statics);
            return new Wire.Mirror[]{before.delta(null, 1, 0).packet(), after.delta(before, 2, 1).packet(), next.delta(after, 3, 2).packet()};
        }
        return new Wire.Mirror[]{before.delta(null, 1, 0).packet(), after.delta(before, 2, 1).packet()};
    }

    // Use real travel and per-seat fog here, not two hand-created Statics. The same
    // cell index on two resident floors must resolve against the currently mounted seat.
    private static void checkSplitPublications() throws Exception {
        Hero foregroundHero = Dungeon.hero;
        Level foregroundLevel = Dungeon.level;
        try (DungeonWorld world = new DungeonWorld(List.of(new DungeonWorld.Seat(1, "Traveler", 0),
                new DungeonWorld.Seat(2, "Resident", 1)), 1, Wire.Mode.SPLIT)) {
            Field field = DungeonWorld.class.getDeclaredField("authority");
            field.setAccessible(true);
            Authority authority = (Authority) field.get(world);
            LevelWorldContext first = world.currentFloor(1);
            DungeonWorld.Player traveler = first.members.get(0);
            try (Authority.Scope entered = authority.enter();
                 Authority.Scope mounted = first.mount(authority, (Authority.ActorAccess) traveler.hero, true);
                 Authority.Scope routed = authority.route(traveler)) {
                traveler.hero.pos = Dungeon.level.getTransition(LevelTransition.Type.REGULAR_EXIT).cell();
                world.refreshVision(first);
            }
            Wire.Action descend = new Wire.Action(1, first.depth, first.branch, Wire.Command.DESCEND, 0);
            String error = world.validate(1, descend);
            if (error != null) throw new AssertionError("split probe descent rejected: " + error);
            world.resolve(first, Map.of(1, descend), world.combat(first));
            world.finishTransitions();
            if (world.currentFloor(1).depth != 2 || world.currentFloor(2) != first) {
                throw new AssertionError("split probe did not separate the seats: " + world.takeTransitionError(1));
            }

            boolean[] upstairs = first.members.get(0).fov(), downstairs = traveler.fov();
            int cell = 1;
            while (cell < Math.min(upstairs.length, downstairs.length) && (upstairs[cell] || downstairs[cell])) cell++;
            if (cell == Math.min(upstairs.length, downstairs.length)) throw new AssertionError("no shared dark cell index");
            for (int seat = 1; seat <= 2; seat++) {
                LevelWorldContext floor = world.currentFloor(seat);
                DungeonWorld.Player player = floor.members.get(0);
                try (Authority.Scope entered = authority.enter();
                     Authority.Scope mounted = floor.mount(authority, (Authority.ActorAccess) player.hero, true);
                     Authority.Scope routed = authority.route(player)) {
                    Heap heap = new Heap();
                    heap.pos = cell;
                    heap.items.add(new Gold(10 * seat));
                    Dungeon.level.heaps.put(cell, heap);
                    // Lose this cell before either seat publishes. refreshVision must freeze
                    // its own floor's heap; neither offscreen mutation may appear on the wire.
                    player.fov()[cell] = player.visited()[cell] = true;
                    world.refreshVision(floor);
                    if (player.fov()[cell]) throw new AssertionError("split fixture cell remained visible");
                    heap.peek().quantity(99);
                }
            }
            try (Authority.Scope batch = world.batch()) {
                if (Authority.active()) throw new AssertionError("idle batch mounted the room");
                for (int seat : new int[]{1, 2, 1}) {
                    DungeonWorld.Publication view = world.publication(seat, 1, 1, false, 0,
                            Map.of(), Map.of(), Map.of(), true, 0, null);
                    Wire.Mirror packet = view.mirror.delta(null, 1, 0).packet();
                    if (packet.depth != world.currentFloor(seat).depth) throw new AssertionError("published the wrong floor");
                    assertGoldMemory(packet, cell, 10 * seat);
                    if (seat == 2) {
                        world.suspendBatch(); // Synchronous host listener boundary.
                        if (Authority.active() || Dungeon.hero != foregroundHero || Dungeon.level != foregroundLevel) {
                            throw new AssertionError("transport callback could see room statics");
                        }
                    }
                }
                world.mirror(-1);
                throw new AssertionError("unknown mirror selector accepted");
            } catch (IllegalArgumentException rejected) {
                if (!"Unknown seat".equals(rejected.getMessage())) throw rejected;
            }
            if (Dungeon.hero != foregroundHero || Dungeon.level != foregroundLevel) {
                throw new AssertionError("split publication left an authority floor mounted");
            }
        }
    }

    // A registered plant's room frame and a vanilla trap's active flag can both change
    // without replacing either object. An unchanged neighbor must survive those updates.
    private static void checkStaticMutations(DungeonWorld.Player walker, byte[] remembered,
                                             WorldMirror.Statics statics, int cell) throws Exception {
        Level level = Dungeon.level;
        RegisteredPlant plant = new RegisteredPlant("room_probe:sprout");
        plant.pos = cell;
        level.plants.put(cell, plant);
        WornDartTrap trap = new WornDartTrap();
        level.traps.put(cell, trap.set(cell).reveal());
        Sungrass unchanged = new Sungrass();
        unchanged.pos = cell + 1;
        level.plants.put(unchanged.pos, unchanged);
        setSight(walker, cell, unchanged.pos);
        plant.image = 2;
        WorldMirror before = capture(walker, remembered, statics);
        // Equal wire bytes would also pass if every publication rebuilt every record.
        // Inspect just the ordinary plant's detached record to distinguish actual reuse.
        Field plantRecords = WorldMirror.Statics.class.getDeclaredField("plants");
        plantRecords.setAccessible(true);
        Map<?, ?> cache = (Map<?, ?>) plantRecords.get(statics);
        Object reusable = cache.get(unchanged.pos);
        plant.image = 3;
        trap.active = false;
        WorldMirror changed = capture(walker, remembered, statics);
        if (reusable == null || cache.get(unchanged.pos) != reusable) {
            throw new AssertionError("unchanged vanilla plant record was rebuilt");
        }
        WorldMirror.Delta baseline = before.delta(null, 1, 0);
        assertFeatures(changed.delta(before, 2, 1).packet(), cell, 3, false);
        assertFeatures(baseline.packet(), cell, 2, true); // Published baselines are immutable.

        plant.image = 4;
        trap.active = true;
        boolean[] next = new boolean[level.length()];
        next[unchanged.pos] = true;
        statics.leaving(level, walker.fov(), next);
        setSight(walker, unchanged.pos);
        plant.image = 5;
        trap.visible = false;
        WorldMirror gray = capture(walker, remembered, statics);
        assertFeatures(gray.delta(changed, 3, 2).packet(), cell, 4, true);
        setSight(walker, cell, unchanged.pos);
        JSONObject seen = section(capture(walker, remembered, statics).delta(gray, 4, 3).packet(), MirrorSections.FEATURES);
        JSONObject refreshed = recordAt(seen, "plants", cell);
        if (refreshed == null || refreshed.getInt(MirrorMapArt.FRAME) != 5 || recordAt(seen, "traps", cell) != null) {
            throw new AssertionError("regaining sight did not refresh the plant and forget the hidden trap");
        }
    }

    private static void assertFeatures(Wire.Mirror packet, int cell, int frame, boolean active) throws Exception {
        JSONObject records = section(packet, MirrorSections.FEATURES);
        JSONObject plant = recordAt(records, "plants", cell), trap = recordAt(records, "traps", cell);
        if (plant == null || plant.getInt(MirrorMapArt.FRAME) != frame || trap == null || trap.getBoolean("active") != active
                || recordAt(records, "plants", cell + 1) == null) {
            throw new AssertionError("static memory at " + cell + " expected frame " + frame + ", trap active=" + active);
        }
    }

    private static JSONObject section(Wire.Mirror packet, int id) throws Exception {
        for (Wire.MirrorSegment section : packet.segments) {
            if (section.id == id) return new JSONObject(new String(section.inflate(), StandardCharsets.UTF_8));
        }
        throw new AssertionError("expected section " + id + " at revision " + packet.revision);
    }

    private static JSONObject recordAt(JSONObject records, String key, int cell) throws Exception {
        JSONArray array = records.getJSONArray(key);
        for (int i = 0; i < array.length(); i++) {
            JSONObject record = array.getJSONObject(i);
            if (record.getInt("pos") == cell) return record;
        }
        return null;
    }

    private static void assertGoldMemory(Wire.Mirror packet, int cell, int quantity) throws Exception {
        JSONObject heap = recordAt(section(packet, MirrorSections.HEAPS), "heaps", cell);
        if (heap == null || heap.getJSONArray("items").getJSONObject(0).getInt("quantity") != quantity) {
            throw new AssertionError("expected remembered gold quantity " + quantity + " at cell " + cell);
        }
    }

    private static void setSight(DungeonWorld.Player walker, int... cells) {
        Arrays.fill(walker.fov(), false);
        for (int cell : cells) walker.fov()[cell] = walker.visited()[cell] = true;
    }

    private static Rat rat(Level level, int pos) {
        Rat rat = new Rat();
        rat.pos = pos;
        level.mobs.add(rat);
        Authority.bind(rat);
        Actor.add(rat);
        return rat;
    }

    private static WorldMirror capture(DungeonWorld.Player walker, byte[] remembered, WorldMirror.Statics statics)
            throws ReflectiveOperationException {
        for (int cell = 0; cell < remembered.length; cell++) {
            if (walker.fov()[cell]) remembered[cell] = (byte) Dungeon.level.map[cell];
        }
        var prepare = DungeonWorld.class.getDeclaredMethod("prepareMirrorItemIds", DungeonWorld.Player.class);
        prepare.setAccessible(true);
        prepare.invoke(null, walker);
        return WorldMirror.capture(walker, walker.floor.members, remembered, statics, metadata, walker.mirrorItemIds);
    }
}
