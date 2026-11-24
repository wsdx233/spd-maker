package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import dev.spdmaker.api.item.RingSpec.Stat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Native integration points for effects that cannot be expressed by an Item override. */
public final class EquipmentHooks {
    private EquipmentHooks() { }

    public static float ringBonus(Char target, Stat stat, boolean buffed) {
        if (!(target instanceof Hero) || target.buff(MagicImmune.class) != null) return 0;
        Hero hero = (Hero) target;
        Item ring = hero.belongings.ring();
        Item misc = hero.belongings.misc();
        return (ring instanceof RegisteredRing ? ((RegisteredRing) ring).modifier(stat, buffed) : 0f)
                + (misc instanceof RegisteredRing && misc != ring ? ((RegisteredRing) misc).modifier(stat, buffed) : 0f);
    }

    public static float ringMultiplier(Char target, Stat stat) {
        return Math.max(0.01f, 1f + ringBonus(target, stat, true));
    }

    public static float chargeMultiplier(Char target, Stat stat) {
        return Math.max(0.01f, 1f + ringBonus(target, stat, true) + ringBonus(target, Stat.CHARGE, true));
    }

    private static boolean active(Hero hero) {
        return hero != null && hero == Dungeon.hero && Dungeon.level != null && hero.isAlive() && !NativePlay.active();
    }

    private static List<RegisteredTrinket> trinkets(Hero hero) {
        List<RegisteredTrinket> items = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        for (Item item : hero.belongings) {
            if (item instanceof RegisteredTrinket && hero.belongings.contains(item)) {
                RegisteredTrinket trinket = (RegisteredTrinket) item;
                if (seen.add(trinket.contentId())) items.add(trinket);
            }
        }
        return items;
    }

    public static void turn(Hero hero) {
        if (!active(hero)) return;
        if (hero.belongings.armor() instanceof RegisteredArmor) ((RegisteredArmor) hero.belongings.armor()).onTurn(hero);
        for (RegisteredTrinket trinket : trinkets(hero)) if (hero.belongings.contains(trinket)) trinket.onTurn(hero);
    }

    public static Item loot(Hero hero, Item candidate, String category, int tier, Class<?> poolType) {
        if (!active(hero)) return candidate;
        Item result = candidate;
        for (RegisteredTrinket trinket : trinkets(hero)) {
            if (!hero.belongings.contains(trinket)) continue;
            Item replacement = trinket.onLoot(hero, result, category, tier);
            if (replacement != null && poolType != null && poolType.isInstance(replacement)
                    && !hero.belongings.contains(replacement)) result = replacement;
        }
        return result;
    }

    public static void spawned(Hero hero, Mob mob) {
        if (!active(hero) || mob == null) return;
        for (RegisteredTrinket trinket : trinkets(hero)) if (hero.belongings.contains(trinket)) trinket.onSpawn(hero, mob);
    }

    public static void kill(Hero hero) {
        if (!active(hero)) return;
        Item artifact = hero.belongings.artifact();
        Item misc = hero.belongings.misc();
        if (artifact instanceof RegisteredArtifact) ((RegisteredArtifact) artifact).onKill(hero);
        if (misc instanceof RegisteredArtifact && misc != artifact) ((RegisteredArtifact) misc).onKill(hero);
    }

    public static int defense(Hero hero, Char attacker, int amount) {
        Item weapon = hero.belongings.weapon();
        return active(hero) && weapon instanceof RegisteredWeapon ? ((RegisteredWeapon) weapon).onDefense(hero, attacker, amount) : amount;
    }

    public static int melee(Hero hero, Char target, int amount) {
        if (!active(hero) || hero.belongings.attackingWeapon() instanceof MissileWeapon) return amount;
        int damage = amount;
        Item ring = hero.belongings.ring();
        Item misc = hero.belongings.misc();
        if (ring instanceof RegisteredRing) damage = ((RegisteredRing) ring).meleeDamage(hero, target, damage);
        if (misc instanceof RegisteredRing && misc != ring) damage = ((RegisteredRing) misc).meleeDamage(hero, target, damage);
        return damage;
    }

    public static int damaged(Hero hero, Object source, int amount) {
        if (!active(hero)) return amount;
        Char attacker = source instanceof Char ? (Char) source : null;
        Item armor = hero.belongings.armor();
        int damage = armor instanceof RegisteredArmor ? ((RegisteredArmor) armor).onDamageTaken(hero, attacker, amount) : amount;
        Item ring = hero.belongings.ring();
        Item misc = hero.belongings.misc();
        if (ring instanceof RegisteredRing) damage = ((RegisteredRing) ring).damageTaken(hero, attacker, damage);
        if (misc instanceof RegisteredRing && misc != ring) damage = ((RegisteredRing) misc).damageTaken(hero, attacker, damage);
        return Math.max(0, damage);
    }

    public static float stealth(Char owner, float stealth) {
        if (!(owner instanceof Hero) || !active((Hero) owner)) return stealth;
        Item armor = ((Hero) owner).belongings.armor();
        // Native stealth is a bonus above zero, not a multiplier above one.
        return armor instanceof RegisteredArmor ? (1 + stealth) * ((RegisteredArmor) armor).stealthFactor() - 1 : stealth;
    }
}
