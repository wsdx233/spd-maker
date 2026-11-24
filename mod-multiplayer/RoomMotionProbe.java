package dev.spdmaker.mp.server;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.ToxicGas;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.Gold;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingStone;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.WornDartTrap;
import com.shatteredpixel.shatteredpixeldungeon.plants.Sungrass;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.mp.client.NativeMotionProbe;
import dev.spdmaker.mp.protocol.Wire;

/** Authority creates the real per-seat mirror packets consumed by the native sprite probe. */
final class RoomMotionProbe {
    static void run() throws Exception {
        Wire.Mirror[] frames = new Wire.Mirror[6];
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
                Rat casualty = rat(level, casualtyCell);
                guardId = guard.id();
                casualtyId = casualty.id();
                ratId = rat.id();
                ratHp = rat.HP;
                setSight(walker, start, door - width);
                RoomEffects room = Authority.effects();
                room.drain(walker);
                WorldMirror first = capture(walker, remembered, statics);
                frames[0] = first.packet(null, 1, 0);

                hero.sprite.move(start, door);
                hero.move(door);
                if (level.map[door] != Terrain.OPEN_DOOR) throw new AssertionError("native step did not open the door");
                setSight(walker, start, door - width, door, grass, stash, casualtyCell);
                statics.observe(walker, level); // End of the movement act, before the same-round attacks.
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
                frames[1] = opened.packet(first, 2, 1);

                // Only the destination remains visible after the turn around the door/into grass.
                walker.fov()[grass] = false;
                hero.sprite.move(door, grass);
                hero.move(grass);
                setSight(walker, grass);
                // Remove everything offscreen. The packet must continue to report exactly what was seen.
                chest.items.clear();
                level.heaps.remove(stash);
                level.plants.remove(stash);
                level.traps.remove(stash);
                Level.set(stash, Terrain.EMPTY);
                WorldMirror rounded = capture(walker, remembered, statics);
                frames[2] = rounded.packet(opened, 3, 2);

                rat.sprite.move(dark, lit);
                rat.move(lit);
                setSight(walker, grass, lit, stash);
                RoomEffects.projectile(hero, lit, rat, new ThrowingStone());
                rat.HP--;
                RoomEffects.health(rat);
                WorldMirror arrival = capture(walker, remembered, statics);
                frames[3] = arrival.packet(rounded, 4, 3);

                rat.sprite.jump(lit, dark, 2f, .1f, null);
                rat.move(dark);
                setSight(walker, grass);
                WorldMirror departed = capture(walker, remembered, statics);
                frames[4] = departed.packet(arrival, 5, 4);

                Heap allyDiscovery = new Heap();
                allyDiscovery.pos = allyTo;
                allyDiscovery.items.add(new Gold(5));
                level.heaps.put(allyTo, allyDiscovery);
                ally.sprite.move(allyFrom, allyTo);
                ally.pos = allyTo;
                setSight(walker, grass, allyTo);
                statics.observe(walker, level);
                frames[5] = capture(walker, remembered, statics).packet(departed, 6, 5);
            }
        }
        NativeMotionProbe.run(frames, start, door, grass, dark, lit, stash, casualtyCell, heroId, ratId, ratHp, heroHp,
                guardId, casualtyId, allyId, allyFrom, allyTo);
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

    private static WorldMirror capture(DungeonWorld.Player walker, byte[] remembered, WorldMirror.Statics statics) {
        for (int cell = 0; cell < remembered.length; cell++) {
            if (walker.fov()[cell]) remembered[cell] = (byte) Dungeon.level.map[cell];
        }
        return WorldMirror.capture(walker, walker.floor.members, remembered, statics);
    }
}
