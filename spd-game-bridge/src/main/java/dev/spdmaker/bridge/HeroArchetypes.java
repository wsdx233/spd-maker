package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.Rankings;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.BrokenSeal;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHealing;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfRage;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.WornShortsword;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingSpike;
import com.shatteredpixel.shatteredpixeldungeon.journal.Catalog;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.HeroArchetype;
import dev.spdmaker.api.ModRuntime;

/** Runtime side of the stable HeroClass slot added by the game patch. */
public final class HeroArchetypes {
    private static final String SLOT = "SPD_MODDED";
    public static final String SAVE_ID = "spd_bridge.hero_id";
    private static final HeroClass[] BUILTINS = {HeroClass.WARRIOR, HeroClass.MAGE, HeroClass.ROGUE,
            HeroClass.HUNTRESS, HeroClass.DUELIST, HeroClass.CLERIC};

    private HeroArchetypes() {}

    public static boolean isSlot(HeroClass heroClass) {
        return heroClass != null && SLOT.equals(heroClass.name());
    }

    public static HeroClass base(HeroClass heroClass) {
        return isSlot(heroClass) ? HeroClass.WARRIOR : heroClass;
    }

    public static HeroClass[] builtins() {
        return BUILTINS.clone();
    }

    /** Stable room slots: the six original classes, followed by the optional instance archetype. */
    public static HeroClass roomClass(int slot) {
        if (slot < 0 || slot > BUILTINS.length) return null;
        if (slot < BUILTINS.length) return BUILTINS[slot];
        return configured() ? HeroClass.valueOf(SLOT) : null;
    }

    public static int roomSlot(HeroClass heroClass) {
        for (int i = 0; i < BUILTINS.length; i++) if (BUILTINS[i] == heroClass) return i;
        return isSlot(heroClass) && configured() ? BUILTINS.length : -1;
    }

    public static HeroClass[] selectable() {
        return configured() ? HeroClass.values() : builtins();
    }

    public static int selectionWidth(int vanilla, float safeWidth) {
        if (!configured()) return vanilla;
        float limit = vanilla == 35 ? (Math.max(100f, safeWidth / 3f) - 6f) / 4f : safeWidth / 7f;
        return Math.max(1, Math.min(vanilla, (int) limit));
    }

    public static boolean configured() {
        return ModRuntime.heroArchetype() != null;
    }

    public static String configuredId() {
        HeroArchetype type = ModRuntime.heroArchetype();
        return type == null ? null : type.id();
    }

    public static String savedId(Bundle bundle) {
        return bundle.contains(SAVE_ID) ? bundle.getString(SAVE_ID) : null;
    }

    public static void storeClass(Bundle bundle, String key, HeroClass heroClass, String retainedId) {
        bundle.put(key, base(heroClass));
        String id = retainedId == null && isSlot(heroClass) ? configuredId() : retainedId;
        if (id != null) bundle.put(SAVE_ID, id);
    }

    public static HeroClass restoreClass(HeroClass vanillaClass, String savedId) {
        if (savedId == null) return base(vanillaClass);
        return savedId.equals(configuredId()) ? HeroClass.valueOf(SLOT) : HeroClass.WARRIOR;
    }

    public static HeroClass restoreRankingClass(HeroClass vanillaClass, Bundle gameData) {
        return restoreClass(vanillaClass, gameData == null || !gameData.contains(Rankings.HERO)
                ? null : savedId(gameData.getBundle(Rankings.HERO)));
    }

    public static String name() {
        String id = configuredId();
        return id == null ? HeroClass.WARRIOR.title() : text(id + ".name");
    }

    public static String description() {
        String id = configuredId();
        if (id == null) return HeroClass.WARRIOR.desc();
        // WndHeroInfo lays out one icon per paragraph and has three Warrior icons.
        return text(id + ".desc").replace('\n', ' ').replace('\r', ' ');
    }

    private static String text(String key) {
        return ModRuntime.text(key, Messages.lang().code());
    }

    public static ItemSprite starterIcon() {
        HeroArchetype type = ModRuntime.heroArchetype();
        return type == null ? null : new ItemSprite(new RegisteredWeapon(type.starterWeaponId()));
    }

    public static void grantKit(Hero hero) {
        HeroArchetype type = ModRuntime.heroArchetype();
        hero.belongings.weapon = type == null ? new WornShortsword() : new RegisteredWeapon(type.starterWeaponId());
        hero.belongings.weapon.identify();
        hero.belongings.weapon.activate(hero);

        ThrowingSpike spikes = new ThrowingSpike();
        spikes.quantity(2).identify().collect(hero.belongings.backpack);
        Dungeon.quickslot.setSlot(0, spikes);

        if (hero.belongings.armor != null) {
            hero.belongings.armor.affixSeal(new BrokenSeal());
            Catalog.setSeen(BrokenSeal.class);
        }
        new PotionOfHealing().identify();
        new ScrollOfRage().identify();
    }
}
