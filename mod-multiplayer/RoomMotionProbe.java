package dev.spdmaker.mp.server;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingStone;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.mp.client.NativeMotionProbe;
import dev.spdmaker.mp.protocol.Wire;

/** Authority creates the real per-seat mirror packets consumed by the native sprite probe. */
final class RoomMotionProbe {
    static void run() throws Exception {
        Wire.Mirror[] frames = new Wire.Mirror[5];
        int start, door, grass, dark, lit, heroId, ratId, ratHp, heroHp;
        try (DungeonWorld world = new DungeonWorld(List.of(new DungeonWorld.Seat(1, "Walker", 0)), 1, Wire.Mode.SPLIT)) {
            Field field = DungeonWorld.class.getDeclaredField("authority");
            field.setAccessible(true);
            Authority authority = (Authority) field.get(world);
            LevelWorldContext floor = world.currentFloor(1);
            DungeonWorld.Player walker = floor.members.get(0);
            Hero hero = walker.hero;
            try (Authority.Scope entered = authority.enter();
                 Authority.Scope mounted = floor.mount(authority, (Authority.ActorAccess) hero, true);
                 Authority.Scope routed = authority.route(walker)) {
                Level level = Dungeon.level;
                int width = level.width();
                start = 4 + 4 * width;
                door = start + 1;
                grass = door + 1;
                dark = grass + width + 1;
                lit = dark - width;
                for (Mob mob : List.copyOf(level.mobs)) Actor.remove(mob);
                level.mobs.clear();
                Level.set(start, Terrain.EMPTY);
                Level.set(door, Terrain.DOOR);
                Level.set(grass, Terrain.HIGH_GRASS);
                Level.set(dark, Terrain.EMPTY);
                Level.set(lit, Terrain.EMPTY);
                hero.pos = start;
                heroId = hero.id();
                heroHp = hero.HP;
                Rat rat = new Rat();
                rat.pos = dark;
                level.mobs.add(rat);
                Authority.bind(rat);
                Actor.add(rat);
                ratId = rat.id();
                ratHp = rat.HP;
                setSight(walker, start);
                RoomEffects room = Authority.effects();
                room.drain(walker);
                WorldMirror first = capture(walker);
                frames[0] = first.packet(null, 1, 0);

                hero.sprite.move(start, door);
                hero.move(door);
                if (level.map[door] != Terrain.OPEN_DOOR) throw new AssertionError("native step did not open the door");
                setSight(walker, start, door, grass);
                hero.HP--;
                RoomEffects.health(hero);
                WorldMirror opened = capture(walker);
                frames[1] = opened.packet(first, 2, 1);

                // Only the destination remains visible after the turn around the door/into grass.
                walker.fov()[grass] = false;
                hero.sprite.move(door, grass);
                hero.move(grass);
                setSight(walker, grass);
                WorldMirror rounded = capture(walker);
                frames[2] = rounded.packet(opened, 3, 2);

                rat.sprite.move(dark, lit);
                rat.move(lit);
                setSight(walker, grass, lit);
                RoomEffects.projectile(hero, lit, rat, new ThrowingStone());
                rat.HP--;
                RoomEffects.health(rat);
                WorldMirror arrival = capture(walker);
                frames[3] = arrival.packet(rounded, 4, 3);

                rat.sprite.jump(lit, dark, 2f, .1f, null);
                rat.move(dark);
                setSight(walker, grass);
                WorldMirror departed = capture(walker);
                frames[4] = departed.packet(arrival, 5, 4);
            }
        }
        NativeMotionProbe.run(frames, start, door, grass, dark, lit, heroId, ratId, ratHp, heroHp);
    }

    private static void setSight(DungeonWorld.Player walker, int... cells) {
        Arrays.fill(walker.fov(), false);
        for (int cell : cells) walker.fov()[cell] = walker.visited()[cell] = true;
    }

    private static WorldMirror capture(DungeonWorld.Player walker) {
        Level level = Dungeon.level;
        byte[] remembered = new byte[level.length()];
        Arrays.fill(remembered, (byte) 255);
        for (int cell = 0; cell < remembered.length; cell++) {
            if (walker.visited()[cell] || level.map[cell] == Terrain.DOOR) remembered[cell] = (byte) level.map[cell];
        }
        return WorldMirror.capture(walker, List.of(walker), remembered);
    }
}
