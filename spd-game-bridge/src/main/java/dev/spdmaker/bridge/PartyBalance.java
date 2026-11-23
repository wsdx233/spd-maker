package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.Ratmogrify.TransmogRat;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mimic;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Pylon;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.NPC;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.Honeypot;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.Key;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfStrength;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfUpgrade;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfEnchantment;
import com.shatteredpixel.shatteredpixeldungeon.items.trinkets.TrinketCatalyst;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.Room;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.quest.vault.VaultFinalRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.standard.GrassyGraveRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.standard.RitualRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.standard.StudyRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.standard.SuspiciousChestRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.ShopRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.SpecialRoom;
import com.watabou.utils.Random;

import java.util.ArrayList;
import java.util.IdentityHashMap;

/** Server-only balance rules; a floor's residents and loot retain their state between mounts. */
public final class PartyBalance {
    private PartyBalance() { }

    public interface Health {
        int partyHealthScale();
        void partyHealthScale(int scale);
    }

    /** At actor registration, after the concrete mob has initialized and applied native onAdd. */
    public static void register(Mob mob) {
        int size = Authority.partySize();
        // Ratmogrify transfers an already-registered enemy's HP and HT to its temporary form.
        if (size == 1 || mob instanceof NPC || mob instanceof TransmogRat || mob.HT <= 0 || mob.HP <= 0) return;
        // Mimics start disguised and pylons start inactive; both are damageable encounter enemies.
        if (mob.alignment != Char.Alignment.ENEMY && !(mob instanceof Mimic) && !(mob instanceof Pylon)) return;
        Health state = (Health) mob;
        if (state.partyHealthScale() != 1) return;
        mob.HT *= size;
        mob.HP *= size;
        state.partyHealthScale(size);
    }

    public static int healthScale(Mob mob) {
        return Authority.partySize() == 1 ? 1 : ((Health) mob).partyHealthScale();
    }

    public static float lootChance(Mob mob) {
        float chance = mob.lootChance();
        int size = Authority.partySize();
        return size == 1 ? chance : Math.min(1f, chance * size);
    }

    static final class Generation {
        final int size;
        final IdentityHashMap<Item, Boolean> allotment = new IdentityHashMap<>();
        boolean paintingRewards;

        Generation(int size) { this.size = size; }
    }

    /** Register a vanilla allocation without adding more candidates to findPrizeItem(). */
    public static Item allot(Item item) {
        Generation generation = Authority.balanceGeneration();
        if (generation != null && item != null) generation.allotment.put(item, Boolean.TRUE);
        return item;
    }

    public static void paint(Room room, Level level) {
        Generation generation = Authority.balanceGeneration();
        boolean rewardRoom = room instanceof SpecialRoom && !(room instanceof ShopRoom) && !(room instanceof VaultFinalRoom)
                || room instanceof GrassyGraveRoom || room instanceof RitualRoom || room instanceof StudyRoom
                || room instanceof SuspiciousChestRoom;
        if (generation == null || !rewardRoom) {
            room.paint(level);
            return;
        }
        boolean wasPainting = generation.paintingRewards;
        generation.paintingRewards = true; // SecretRoom is also a SpecialRoom.
        try { room.paint(level); }
        finally { generation.paintingRewards = wasPainting; }
    }

    public static void place(Level level, Heap heap, Item item) {
        Generation generation = Authority.balanceGeneration();
        if (generation != null && (generation.paintingRewards || generation.allotment.containsKey(item))
                && shareable(item) && level.map[heap.pos] != Terrain.CHASM) {
            if (item.stackable) {
                item.quantity(item.quantity() * generation.size);
                heap.drop(item);
            } else {
                heap.drop(item);
                for (int i = 1; i < generation.size; i++) heap.drop(copy(item));
            }
        } else {
            heap.drop(item);
        }
    }

    public static void stockMimic(Mimic mimic) {
        Generation generation = Authority.balanceGeneration();
        if (generation == null || mimic.items == null) return;
        ArrayList<Item> contents = mimic.items;
        int original = contents.size();
        for (int i = 0; i < original; i++) {
            Item item = contents.get(i);
            if ((generation.paintingRewards || generation.allotment.containsKey(item)) && shareable(item)) {
                if (item.stackable) item.quantity(item.quantity() * generation.size);
                else for (int j = 1; j < generation.size; j++) contents.add(copy(item));
            }
        }
    }

    /** Rewards granted after generation (sacrificial fire and armed room guardians). */
    public static Heap dropReward(Level level, Item item, int cell) {
        int size = Authority.partySize();
        if (size == 1 || !shareable(item)) return level.drop(item, cell);
        if (item.stackable) {
            item.quantity(item.quantity() * size);
            return level.drop(item, cell);
        }
        Heap heap = level.drop(item, cell);
        if (level.heaps.get(heap.pos) == heap) {
            for (int i = 1; i < size; i++) heap.drop(copy(item));
        }
        return heap;
    }

    private static boolean shareable(Item item) {
        // The unique flag is also used to protect advancement items from destruction.
        return item != null && !(item instanceof Key) && !(item instanceof Honeypot.ShatteredPot)
                && (!item.unique || item instanceof PotionOfStrength || item instanceof ScrollOfUpgrade
                    || item instanceof StoneOfEnchantment || item instanceof TrinketCatalyst || item instanceof Artifact);
    }

    private static Item copy(Item item) {
        // Restoring gear can consume randomness. Do not advance the floor's native random stream.
        Random.pushGenerator(0L);
        try {
            Item copy = item.duplicate();
            if (copy == null) throw new IllegalStateException("Cannot duplicate prize " + item.getClass().getName());
            return copy;
        } finally {
            Random.popGenerator();
        }
    }
}
