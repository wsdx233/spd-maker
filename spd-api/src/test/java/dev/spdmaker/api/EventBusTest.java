package dev.spdmaker.api;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class EventBusTest {
    @Test public void cancellationStopsLowerPriorityAndPreservesEarlierMutations() {
        List<String> calls = new ArrayList<>();
        EventBus bus = new EventBus(Arrays.asList(
                sub(Events.DamageTaken.class, Integer.MIN_VALUE, event -> fail("Cancelled event propagated")),
                sub(Events.DamageTaken.class, 10, event -> {
                    calls.add("first equal");
                    assertEquals(12, event.damage());
                    event.setDamage(7);
                }),
                sub(Events.DamageTaken.class, Integer.MAX_VALUE, event -> {
                    calls.add("highest");
                    event.setDamage(12);
                }),
                sub(Events.DamageTaken.class, 10, event -> {
                    calls.add("second equal");
                    assertEquals(7, event.damage());
                    event.cancel();
                })));

        Events.DamageTaken event = new Events.DamageTaken(null, null, "vanilla:burning", 4);
        assertTrue(bus.hasListeners(Events.DamageTaken.class));
        assertFalse(bus.hasListeners(Events.MeleeDamage.class));
        assertFalse(bus.hasListeners(Events.Cancellable.class));
        bus.post(event);
        bus.post(event); // Already cancelled on entry.
        assertTrue(event.cancelled());
        assertEquals(Arrays.asList("highest", "first equal", "second equal"), calls);
    }

    @Test public void subsequentHandlersSeeChangedPriceDestinationAndRoll() {
        EventBus bus = new EventBus(Arrays.asList(
                sub(Events.ShopBuy.class, 10, event -> event.setPrice(0)),
                sub(Events.ShopBuy.class, 0, event -> assertEquals(0, event.price())),
                sub(Events.LevelTransition.class, 10, event -> { event.setToDepth(9); event.setToBranch(2); }),
                sub(Events.LevelTransition.class, 0, event -> { assertEquals(9, event.toDepth()); assertEquals(2, event.toBranch()); }),
                sub(Events.LootRolled.class, 10, event -> event.setItemId("demo:test_weapon")),
                sub(Events.LootRolled.class, 0, event -> assertEquals("demo:test_weapon", event.itemId())),
                sub(Events.AttackRoll.class, 10, event -> { event.setAccuracy(0.5f); event.setHit(false); }),
                sub(Events.AttackRoll.class, 0, event -> { assertEquals(0.5f, event.accuracy(), 0f); assertEquals(Boolean.FALSE, event.hit()); })));
        bus.post(new Events.ShopBuy(null, null, 10));
        bus.post(new Events.LevelTransition(null, 4, 0, 5, 0));
        bus.post(new Events.LootRolled(1, "demo:weapon"));
        bus.post(new Events.AttackRoll(null, null, null, 5f, 3f));
    }

    @Test public void legacyConstructorsRetainTheirPayloads() {
        Events.LootRolled loot = new Events.LootRolled(2, "demo:weapon");
        loot.setItemId("demo:other_weapon");
        assertEquals(2, loot.tier);
        assertEquals("demo:weapon", loot.contentId);
        Events.MobRolled mob = new Events.MobRolled(11, "demo:mob");
        mob.setMobId("demo:other_mob");
        assertEquals(11, mob.depth);
        assertEquals("demo:mob", mob.contentId);
        Events.ItemPickedUp pickup = new Events.ItemPickedUp(null, "demo:weapon", 7);
        assertEquals("demo:weapon", pickup.contentId);
        assertEquals(7, pickup.cell);
        pickup.cancel();
        assertTrue(pickup.cancelled());
    }

    private static <E extends Events.Event> EventBus.Subscription<E> sub(
            Class<E> type, int priority, EventBus.Listener<E> listener) {
        return new EventBus.Subscription<>(type, priority, listener);
    }
}
