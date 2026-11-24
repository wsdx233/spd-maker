package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Poison;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Rat;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfMagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.watabou.utils.Random;
import com.watabou.utils.SparseArray;
import dev.spdmaker.api.Events;
import dev.spdmaker.api.ModData;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ActorHandle;
import dev.spdmaker.api.world.BuffHandle;
import dev.spdmaker.api.world.BuffOptions;
import dev.spdmaker.api.world.ItemHandle;
import dev.spdmaker.api.world.World;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.IdentityHashMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.FutureTask;

import static org.junit.Assert.*;

public final class GameWorldTest {
    private Level level;
    private Hero hero;

    private static final class TestLevel extends Level {
        @Override protected boolean build() { return true; }
        @Override protected void createMobs() { }
        @Override protected void createItems() { }
    }

    @Before public void enterFloor() {
        Actor.clear();
        Dungeon.depth = 1;
        Dungeon.branch = 0;
        Dungeon.hero = hero = new Hero();
        Dungeon.level = level = new TestLevel();
        level.blobs = new HashMap<>();
        level.mobs = new HashSet<>();
        level.traps = new SparseArray<>();
        level.setSize(7, 5);
        for (int y = 1; y < 4; y++) for (int x = 1; x < 6; x++) level.map[y * 7 + x] = Terrain.EMPTY;
        level.buildFlagMaps();
        hero.pos = 8;
        hero.HP = hero.HT = 20;
    }

    @After public void leaveFloor() {
        Actor.clear();
        Dungeon.level = null;
        Dungeon.hero = null;
        Dungeon.depth = 0;
        Dungeon.branch = 0;
    }

    @Test public void geometryAndTerrainUseTheNativeMap() {
        World world = GameWorld.world("test");
        assertEquals(7, world.width());
        assertEquals(5, world.height());
        assertEquals(8, world.cell(1, 1));
        assertEquals(-1, world.cell(7, 0));
        assertEquals(3, world.distance(8, 18));
        assertEquals(List.of(1, 7, 8), world.neighbors(0));
        assertEquals(1, world.x(8));
        assertEquals(1, world.y(8));
        assertTrue(world.isPassable(9));
        world.setTerrain(9, "vanilla:wall");
        assertFalse(world.isPassable(9));
        assertEquals(VanillaIds.terrainId(Terrain.WALL), world.terrain(9));
        World.Ballistics shot = world.ballistica(8, 11, World.PROJECTILE);
        assertEquals(8, shot.collisionCell());
        assertEquals(0, shot.distance());
        assertThrows(UnsupportedOperationException.class, () -> shot.path().add(9));
        assertThrows(IllegalArgumentException.class, () -> world.setTerrain(0, VanillaIds.terrainId(Terrain.EMPTY)));
        assertFalse(world.transitTo(11, 1, -1));
        assertFalse(world.transitTo(0, 0, -1));
    }

    @Test public void actorAndItemHandlesReadAndMutateNativeInstances() {
        Rat rat = new Rat();
        rat.pos = 10;
        level.mobs.add(rat);
        Actor.add(rat);
        ActionContext context = GameWorld.context("test", rat, null);
        ActorHandle actor = context.actor();
        Events.Actor legacy = actor;
        assertEquals(actor.id(), context.world().actorAt(10).id());
        assertEquals(actor.id(), context.world().findActor(actor.id()).id());
        List<ActorHandle> nearby = context.world().mobsInRadius(9, 1);
        assertEquals(1, nearby.size());
        assertEquals(actor.id(), nearby.get(0).id());
        assertEquals(hero.id(), context.hero().id());
        assertEquals("test:one", context.id("one"));
        assertEquals(actor.hp(), legacy.health());
        actor.setMaxHp(25);
        actor.setHp(2);
        actor.heal(Integer.MAX_VALUE);
        assertEquals(25, rat.HP);
        actor.setAlignment(ActorHandle.Alignment.ALLY);
        assertEquals(ActorHandle.Alignment.ALLY, actor.alignment());
        actor.spend(2f);
        assertEquals(2f, rat.cooldown(), 0f);

        ItemHandle handle = GameWorld.item(new WandOfMagicMissile());
        assertEquals(ItemHandle.Kind.WAND, handle.kind());
        assertTrue(handle.setCharge(Integer.MAX_VALUE));
        assertEquals(handle.maxCharge(), handle.charge());
        assertTrue(handle.setCharge(0));
        assertEquals(0, handle.charge());
        handle.setQuantity(2);
        assertEquals(2, handle.quantity());
        assertThrows(IllegalArgumentException.class, () -> handle.setQuantity(0));
    }

    @Test public void nativeTimedBuffsAndRngUseAuthoritativeState() {
        Rat rat = new Rat();
        rat.pos = 10;
        ActionContext context = GameWorld.context("test", rat, null);
        String poisonId = VanillaIds.id(Poison.class);
        BuffHandle poison = context.actor().applyBuff(poisonId, BuffOptions.duration(3.5f));
        assertNotNull(poison);
        assertEquals(3.5f, poison.duration(), 0f);
        assertTrue(poison.postpone(6));
        assertTrue(poison.setDuration(2));
        assertEquals(2f, poison.duration(), 0f);
        assertFalse(poison.setStacks(2));
        poison.detach();
        assertFalse(context.actor().hasBuff(poisonId));

        Random.pushGenerator(413L);
        int expected;
        try { expected = Random.IntRange(3, 13); }
        finally { Random.popGenerator(); }
        Random.pushGenerator(413L);
        try {
            assertEquals(expected, context.rng().nextInt(3, 13));
            assertEquals(Integer.MAX_VALUE, context.rng().nextInt(Integer.MAX_VALUE, Integer.MAX_VALUE));
            assertTrue(context.rng().chance(1));
            assertFalse(context.rng().chance(0));
        } finally { Random.popGenerator(); }
    }

    @Test public void viewsRejectForeignLanesAndKeepDataNamespaced() throws Exception {
        GameWorld world = GameWorld.world("first");
        Map<String, String> values = new LinkedHashMap<>();
        ModData root = new ModData() {
            @Override public String get(String key) { return values.get(key); }
            @Override public void put(String key, String value) { values.put(key, value); }
            @Override public boolean remove(String key) { return values.remove(key) != null; }
            @Override public Set<String> keys() { return values.keySet(); }
        };
        ModData first = world.scoped(root);
        ModData second = GameWorld.world("second").scoped(root);
        first.putInt("count", 2);
        second.putInt("count", 4);
        assertEquals(2, first.getInt("count", 0));
        assertEquals(4, second.getInt("count", 0));
        assertSame(first, first.scoped("first"));
        assertThrows(IllegalArgumentException.class, () -> first.get("second:count"));

        FutureTask<Void> foreignThread = new FutureTask<>(() -> {
            assertThrows(IllegalStateException.class, world::width);
            return null;
        });
        new Thread(foreignThread).start();
        foreignThread.get();
        try (MirrorBundles ignored = new MirrorBundles(new IdentityHashMap<>(), new IdentityHashMap<>())) {
            assertThrows(IllegalStateException.class, GameWorld::world);
            assertThrows(IllegalStateException.class, world::width);
        }
        Dungeon.level = new TestLevel();
        assertThrows(IllegalStateException.class, world::width);
        assertThrows(IllegalStateException.class, () -> first.put("count", "unsafe"));
    }
}
