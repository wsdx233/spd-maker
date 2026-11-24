package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.watabou.utils.Random;
import com.watabou.utils.Reflection;
import dev.spdmaker.api.MobSpec;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.WeaponSpec;
import dev.spdmaker.api.item.ArtifactSpec;
import dev.spdmaker.api.item.ItemSpec;
import dev.spdmaker.api.item.MissileSpec;
import dev.spdmaker.api.meta.LootRule;
import dev.spdmaker.api.meta.ShopRule;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Additive pools leave the sizes and saved indexes of the native decks unchanged. */
public final class GamePools {
    private static final int VANILLA_WEIGHT = 100;

    private GamePools() { }

    public static boolean authoritative() {
        return MirrorBundles.active() == null && !MirrorBundles.capturing() && (Authority.active() || !NativePlay.active());
    }

    public static boolean moddedRolls() { return !Dungeon.daily && !Dungeon.dailyReplay && authoritative(); }

    public static Item added(Generator.Category category) {
        if (!moddedRolls()) return null;
        Map<String, ItemSpec> items = ModRuntime.itemSpecs();
        List<LootRule> rules = ModRuntime.lootRules();
        if (items.isEmpty() && rules.isEmpty()) return null;
        String pool = category.name().toLowerCase(Locale.ROOT);
        Map<String, Long> weights = null;
        for (Map.Entry<String, ItemSpec> item : items.entrySet()) {
            int weight = item.getValue().dropWeight;
            if (weight <= 0 || !categoryMatches(category, item.getValue()) || !eligible(item.getKey())) continue;
            if (weights == null) weights = new LinkedHashMap<>();
            weights.put(item.getKey(), (long) weight);
        }
        for (LootRule rule : rules) {
            if (!pool.equals(rule.poolCategory) || !eligible(rule.itemId)) continue;
            ItemSpec spec = items.get(rule.itemId);
            if (spec != null ? !categoryMatches(category, spec) : !compatibleVanillaOrLegacy(category, rule.itemId)) continue;
            if (weights == null) weights = new LinkedHashMap<>();
            weights.merge(rule.itemId, (long) rule.weight, Long::sum);
        }
        String selected = draw(weights);
        if (selected == null) return null;
        Item item = ContentBundles.newItem(selected);
        if (item == null || !category.superClass.isInstance(item)) return null;
        if (!reserveArtifact(item)) return null;
        return item.random();
    }

    private static boolean eligible(String id) {
        if (ModRuntime.itemSpec(id) instanceof ArtifactSpec) return RegisteredArtifact.uniqueDrop(id);
        if (!id.startsWith("vanilla:")) return true;
        Class<? extends Artifact> type = VanillaIds.type(id, Artifact.class);
        if (type == null) return true;
        Generator.Category category = Generator.Category.ARTIFACT;
        for (int i = 0; i < category.classes.length; i++) {
            if (category.classes[i] == type) return category.probs[i] > 0;
        }
        return false;
    }

    private static boolean reserveArtifact(Item item) {
        if (!(item instanceof Artifact)) return true;
        if (item instanceof RegisteredArtifact) {
            String id = ContentBundles.id(item);
            if (!RegisteredArtifact.uniqueDrop(id)) return false;
            RegisteredArtifact.markGenerated(id);
            return true;
        }
        return Generator.removeArtifact(item.getClass().asSubclass(Artifact.class));
    }

    private static boolean compatibleVanillaOrLegacy(Generator.Category category, String id) {
        if (id.startsWith("vanilla:")) {
            return VanillaIds.type(id, category.superClass) != null;
        }
        WeaponSpec weapon = weaponTier(category) == 0 ? null : ModRuntime.weapon(id);
        return weapon != null && weapon.tier == weaponTier(category);
    }

    private static boolean categoryMatches(Generator.Category category, ItemSpec spec) {
        switch (spec.kind) {
            case WEAPON: return weaponTier(category) != 0 && weaponTier(category) == ((dev.spdmaker.api.item.WeaponSpec) spec).tier;
            case MISSILE: return missileTier(category) != 0 && missileTier(category) == ((MissileSpec) spec).tier;
            case ARMOR: return category == Generator.Category.ARMOR;
            case POTION: return category == Generator.Category.POTION;
            case SCROLL: return category == Generator.Category.SCROLL;
            case ARTIFACT: return category == Generator.Category.ARTIFACT;
            case WAND: return category == Generator.Category.WAND;
            case RING: return category == Generator.Category.RING;
            case FOOD: return category == Generator.Category.FOOD;
            case RUNESTONE: return category == Generator.Category.STONE;
            case TRINKET: return category == Generator.Category.TRINKET;
            default: return false;
        }
    }

    private static String draw(Map<String, Long> weights) {
        if (weights == null) return null;
        long total = VANILLA_WEIGHT;
        for (long weight : weights.values()) total += weight;
        double roll = (total <= Integer.MAX_VALUE ? Random.Int((int) total) : Random.Float() * (double) total) - VANILLA_WEIGHT;
        if (roll < 0) return null;
        for (Map.Entry<String, Long> entry : weights.entrySet()) {
            roll -= entry.getValue();
            if (roll < 0) return entry.getKey();
        }
        return null;
    }

    public static int weaponTier(Generator.Category category) {
        int tier = category.ordinal() - Generator.Category.WEP_T1.ordinal() + 1;
        return tier >= 1 && tier <= 5 ? tier : 0;
    }

    public static int missileTier(Generator.Category category) {
        int tier = category.ordinal() - Generator.Category.MIS_T1.ordinal() + 1;
        return tier >= 1 && tier <= 5 ? tier : 0;
    }

    public static Item generated(Item item, Generator.Category category) {
        if (item == null || !moddedRolls()) return item;
        int weaponTier = weaponTier(category), missileTier = missileTier(category);
        if (weaponTier != 0) return GameEvents.loot(item, Generator.Category.WEAPON, weaponTier);
        if (missileTier != 0) return GameEvents.loot(item, Generator.Category.MISSILE, missileTier);
        int tier = item instanceof Armor ? ((Armor) item).tier : 0;
        Item result = GameEvents.loot(item, category, tier);
        if (category == Generator.Category.ARTIFACT && result != item && !reserveArtifact(result)) return item;
        return result;
    }

    public static Item legacyWeapon(Item item, Generator.Category category) {
        if (!moddedRolls()) return item;
        WeaponSpec replacement = ModRuntime.rollWeapon(weaponTier(category), Random::Int);
        return replacement == null ? item : new RegisteredWeapon(replacement.id).random();
    }

    public static void shopStock(ArrayList<Item> stock) {
        if (!moddedRolls()) return;
        int chapter = Dungeon.depth == 20 ? 4 : Math.max(1, (Dungeon.depth - 1) / 5);
        for (ShopRule rule : ModRuntime.shopRules()) {
            if (rule.chapter != chapter || rule.chance == 0 || !eligible(rule.itemId)) continue;
            Item item = ContentBundles.newItem(rule.itemId);
            if (item != null && (rule.chance == 1f || Random.Float() < rule.chance) && reserveArtifact(item)) {
                ((ShopPrice) item).spdBridge$setShopPrice(rule.price);
                stock.add(item);
            }
        }
        Map<String, Long> weights = null;
        for (Map.Entry<String, ItemSpec> entry : ModRuntime.itemSpecs().entrySet()) {
            if (entry.getValue().shopWeight <= 0 || !eligible(entry.getKey())) continue;
            if (weights == null) weights = new LinkedHashMap<>();
            weights.put(entry.getKey(), (long) entry.getValue().shopWeight);
        }
        String selected = draw(weights);
        if (selected != null) {
            Item item = ContentBundles.newItem(selected);
            if (item != null && reserveArtifact(item)) {
                stock.add(item);
            }
        }
    }

    public interface ShopPrice {
        int spdBridge$shopPrice();
        void spdBridge$setShopPrice(int price);
    }

    public static Mob mob(Class<?> vanillaType) {
        int depth = Dungeon.depth;
        MobSpec replacement = Dungeon.daily || Dungeon.dailyReplay || Dungeon.branch != 0 || Dungeon.bossLevel(depth)
                ? null : ModRuntime.rollMob(depth, Random::Int);
        Mob mob = replacement == null ? (Mob) Reflection.newInstance(vanillaType) : new RegisteredMob(replacement);
        return GameEvents.mob(mob);
    }
}
