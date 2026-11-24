package dev.spdmaker.bridge;

import com.badlogic.gdx.utils.IntIntMap;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.Ratmogrify.TransmogRat;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mimic;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Pylon;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.NPC;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Honeypot;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.Key;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfStrength;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfUpgrade;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfEnchantment;
import com.shatteredpixel.shatteredpixeldungeon.items.trinkets.TrinketCatalyst;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MeleeWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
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
import com.watabou.utils.Reflection;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.ListIterator;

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

    /** One ordinal per extra nonstackable reward, shared by creation and later payouts on this floor. */
    static final class RewardStreams {
        private final long seed;
        private final IntIntMap ordinals = new IntIntMap();

        RewardStreams(long seed) { this.seed = seed; }

        long nextSeed(int cell) {
            int ordinal = ordinals.getAndIncrement(cell, 1, 1);
            // Vanilla's pushGenerator scrambles the seed. Pack the cell and ordinal into disjoint bits.
            return seed ^ 0xD1B54A32D192ED03L ^ ((long) cell << 32) ^ Integer.toUnsignedLong(ordinal);
        }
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
        if (generation != null && allocated(generation, item) && shareable(item)
                && level.map[heap.pos] != Terrain.CHASM && (Dungeon.level == null || !level.pit[heap.pos])) {
            if (item.stackable) item.quantity(item.quantity() * generation.size);
            heap.drop(item);
            if (!item.stackable) addHeapRewards(heap, item, generation.size);
            return;
        }
        heap.drop(item);
    }

    public static void stockMimic(Mimic mimic) {
        Generation generation = Authority.balanceGeneration();
        if (generation == null || mimic.items == null) return;
        ArrayList<Item> contents = mimic.items;
        int original = contents.size();
        for (int i = 0; i < original; i++) {
            Item item = contents.get(i);
            if (allocated(generation, item) && shareable(item)) {
                if (item.stackable) item.quantity(item.quantity() * generation.size);
                else addRewards(item, mimic.pos, contents.listIterator(contents.size()), generation.size);
            }
        }
    }

    private static boolean allocated(Generation generation, Item item) {
        return generation.allotment.remove(item) != null || generation.paintingRewards;
    }

    /** Rewards granted after generation (sacrificial fire and armed room guardians). */
    public static Heap dropReward(Level level, Item item, int cell) {
        int size = Authority.partySize();
        if (size == 1 || !shareable(item)) return level.drop(item, cell);
        if (Authority.balanceGeneration() != null) return level.drop(allot(item), cell);
        if (item.stackable) {
            item.quantity(item.quantity() * size);
            return level.drop(item, cell);
        }
        Heap heap = level.drop(item, cell);
        if (level.heaps.get(heap.pos) == heap) addHeapRewards(heap, item, size);
        return heap;
    }

    private static boolean shareable(Item item) {
        // The unique flag is also used to protect advancement items from destruction.
        return item != null && !(item instanceof Key) && !(item instanceof Honeypot.ShatteredPot)
                && (!item.unique || item instanceof PotionOfStrength || item instanceof ScrollOfUpgrade
                    || item instanceof StoneOfEnchantment || item instanceof TrinketCatalyst || item instanceof Artifact);
    }

    private static void addHeapRewards(Heap heap, Item original, int size) {
        int index = heap.items.indexOf(original);
        // Keep the native item at the front of its batch (for heap type, sprite and haunting checks).
        if (index >= 0) addRewards(original, heap.pos, heap.items.listIterator(index + 1), size);
    }

    private static void addRewards(Item original, int cell, ListIterator<Item> additions, int size) {
        RewardStreams streams = Authority.rewardStreams();
        if (original instanceof Artifact) Generator.removeArtifact(((Artifact) original).getClass());
        for (int i = 1; i < size; i++) {
            Random.pushGenerator(streams.nextSeed(cell));
            try {
                additions.add(roll(original));
            } finally {
                Random.popGenerator();
            }
        }
    }

    private static Item roll(Item original) {
        Item reward;
        if (original instanceof Artifact) {
            reward = rollArtifact();
        } else if (original instanceof MeleeWeapon) {
            reward = rollTier(Generator.wepTiers, ((MeleeWeapon) original).tier, original);
        } else if (original instanceof MissileWeapon) {
            reward = rollTier(Generator.misTiers, ((MissileWeapon) original).tier, original);
            if (reward.stackable) reward = fresh(original.getClass());
        } else if (original instanceof Wand) {
            reward = rollClass(Generator.Category.WAND);
        } else if (original instanceof Ring) {
            reward = rollClass(Generator.Category.RING);
        } else {
            // Vanilla has only one base armor type per tier. Fixed-type rewards also stay the same type.
            reward = fresh(original.getClass());
            if (!(reward instanceof Armor)) reward = reward.random();
        }

        reward.quantity(original.quantity());
        reward.cursed = original.cursed;
        reward.level(original.trueLevel());
        reward.levelKnown = original.levelKnown;
        reward.cursedKnown = original.cursedKnown;
        if (original instanceof Weapon && reward instanceof Weapon) {
            Weapon.Enchantment affix = ((Weapon) original).enchantment;
            if (affix != null) ((Weapon) reward).enchant(affix.curse()
                    ? Weapon.Enchantment.randomCurse() : Weapon.Enchantment.random());
        } else if (original instanceof Armor) {
            Armor.Glyph affix = ((Armor) original).glyph;
            if (affix != null) ((Armor) reward).inscribe(affix.curse() ? Armor.Glyph.randomCurse() : Armor.Glyph.random());
        } else if (reward instanceof Wand) {
            Wand wand = (Wand) reward;
            wand.curCharges = wand.maxCharges;
            wand.curChargeKnown = ((Wand) original).curChargeKnown;
        }
        return reward;
    }

    private static Item rollTier(Generator.Category[] tiers, int tier, Item original) {
        return tier > 0 && tier <= tiers.length ? rollClass(tiers[tier - 1]) : fresh(original.getClass());
    }

    private static Item rollClass(Generator.Category category) {
        return fresh(category.classes[Random.chances(category.defaultProbs)]);
    }

    private static Item rollArtifact() {
        Generator.Category category = Generator.Category.ARTIFACT;
        int index = Random.chances(category.probs);
        if (index == -1) return rollClass(Generator.Category.RING);
        Artifact artifact = (Artifact) fresh(category.classes[index]);
        // The mounted vanilla deck is run-wide. Reserve only the class, without ticking its native RNG cursor.
        Generator.removeArtifact(artifact.getClass());
        return artifact;
    }

    private static Item fresh(Class<?> type) {
        Item item = (Item) Reflection.newInstance(type);
        if (item == null) throw new IllegalStateException("Cannot roll prize " + type.getName());
        return item;

    }
}
