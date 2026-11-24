package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.GamesInProgress;
import com.shatteredpixel.shatteredpixeldungeon.QuickSlot;
import com.shatteredpixel.shatteredpixeldungeon.Rankings;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.BrokenSeal;
import com.shatteredpixel.shatteredpixeldungeon.items.EquipableItem;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.KindOfWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHealing;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfRage;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingSpike;
import com.shatteredpixel.shatteredpixeldungeon.journal.Catalog;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.scenes.HeroSelectScene;
import com.watabou.noosa.Game;
import com.watabou.noosa.Image;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.HeroArchetype;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.Vfs;
import dev.spdmaker.api.hero.HeroSpec;

import java.io.IOException;

/** Runtime side of the stable HeroClass slot added by the game patch. */
public final class HeroArchetypes {
    private static final String SLOT = "SPD_MODDED";
    public static final String SAVE_ID = "spd_bridge.hero_id";
    private static final HeroClass[] BUILTINS = {HeroClass.WARRIOR, HeroClass.MAGE, HeroClass.ROGUE,
            HeroClass.HUNTRESS, HeroClass.DUELIST, HeroClass.CLERIC};
    private static final ThreadLocal<String> PREVIEW = new ThreadLocal<>();
    private static String selection;

    public interface Identity {
        String spdBridge$heroId();
        void spdBridge$heroId(String id);
    }

    public interface StartingStats {
        void spdBridge$startingSkills(HeroSpec.Stats stats);
    }

    public static void applyStartingStats(Hero hero) {
        HeroSpec spec = spec(hero);
        if (spec == null) return;
        hero.STR = spec.stats.baseStr;
        hero.HT = hero.HP = spec.stats.baseHp;
        hero.viewDistance = spec.stats.viewDistance;
        ((StartingStats) hero).spdBridge$startingSkills(spec.stats);
    }

    @FunctionalInterface public interface Scope extends AutoCloseable {
        @Override void close();
    }

    public static Scope preview(String id) {
        String previous = PREVIEW.get();
        PREVIEW.set(id);
        return () -> { if (previous == null) PREVIEW.remove(); else PREVIEW.set(previous); };
    }

    public static HeroClass slot() { return HeroClass.valueOf(SLOT); }

    public static void select(String id) {
        if (ModRuntime.hero(id) == null) throw new IllegalArgumentException("Unknown hero: " + id);
        selection = id;
    }

    public static void clearSelection() { selection = null; }

    public static String selectedId() {
        if (NativeHeroSelect.active() || Authority.active()) return configuredId();
        return ModRuntime.hero(selection) != null ? selection : firstId();
    }

    private static String firstId() {
        return ModRuntime.heroes().isEmpty() ? null : ModRuntime.heroes().keySet().iterator().next();
    }

    public static String id(Hero hero) {
        return hero instanceof Identity ? ((Identity) hero).spdBridge$heroId() : null;
    }

    public static String previewId(int slot) {
        GamesInProgress.Info info = GamesInProgress.check(slot);
        return info instanceof Identity ? ((Identity) info).spdBridge$heroId() : null;
    }

    public static String previewTitle(HeroClass cls, int slot) {
        GamesInProgress.Info info = GamesInProgress.check(slot);
        String subclass = info instanceof HeroProgression.SubclassHolder
                ? ((HeroProgression.SubclassHolder) info).spdBridge$subclassId() : null;
        if (ModRuntime.subclass(subclass) != null) return HeroProgression.subclassName(subclass);
        String id = info instanceof Identity ? ((Identity) info).spdBridge$heroId() : null;
        return ModRuntime.hero(id) == null ? cls.title() : name(id);
    }

    public static String id(HeroClass heroClass) {
        if (!isSlot(heroClass)) return null;
        String preview = PREVIEW.get();
        if (preview != null) return preview;
        if (Game.scene() instanceof HeroSelectScene || NativeHeroSelect.active()) return selectedId();
        if (Dungeon.hero != null && Dungeon.hero.heroClass == heroClass && id(Dungeon.hero) != null) return id(Dungeon.hero);
        return selectedId();
    }

    public static HeroSpec spec(Hero hero) { return ModRuntime.hero(id(hero)); }
    public static String subclassId(Hero hero) { return HeroProgression.subclassId(hero); }

    public static void bind(Hero hero, HeroClass cls) {
        String id = isSlot(cls) ? selectedId() : null;
        ((Identity) hero).spdBridge$heroId(id);
        if (!NativeHeroSelect.active() && !Authority.active()) clearSelection();
    }

    private HeroArchetypes() {}

    public static boolean isSlot(HeroClass heroClass) {
        return heroClass != null && SLOT.equals(heroClass.name());
    }

    public static HeroClass base(HeroClass heroClass) { return base(heroClass, id(heroClass)); }

    public static HeroClass base(Hero hero) { return base(hero.heroClass, id(hero)); }

    public static HeroClass base(HeroClass cls, String id) {
        if (!isSlot(cls)) return cls;
        HeroSpec definition = ModRuntime.hero(id);
        return definition == null ? HeroClass.WARRIOR : HeroClass.valueOf(definition.base.name());
    }

    public static int kitOrdinal(HeroClass cls, Hero hero) {
        // The original Java archetype has a special Warrior kit without the native throwing stones.
        return isSlot(cls) && ModRuntime.legacyHero(id(hero)) == null ? base(hero).ordinal() : cls.ordinal();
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
        return (NativeHeroSelect.active() ? configured() : !ModRuntime.heroes().isEmpty()) ? HeroClass.values() : builtins();
    }

    public static int selectionWidth(int vanilla, float safeWidth) {
        if (NativeHeroSelect.active() ? !configured() : ModRuntime.heroes().isEmpty()) return vanilla;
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
        String id = bundle.contains(SAVE_ID) ? bundle.getString(SAVE_ID) : null;
        return Names.isQualifiedId(id) ? id : null;
    }

    public static void storeClass(Bundle bundle, String key, HeroClass heroClass, String retainedId) {
        String id = retainedId == null && isSlot(heroClass) ? id(heroClass) : retainedId;
        bundle.put(key, base(heroClass, id));
        if (id != null) bundle.put(SAVE_ID, id);
    }

    public static final String ROOM_SHEET = "spd_bridge.room_hero_sheet";
    public static final String ROOM_AVATAR = "spd_bridge.room_hero_avatar";

    public static void storeRoomArt(Bundle bundle, Hero hero) {
        String id = id(hero);
        HeroSpec spec = ModRuntime.hero(id);
        if (spec == null) return;
        String sheet = MirrorMapArt.reference(id, spec.spritesheet);
        String avatar = MirrorMapArt.reference(id, spec.avatar);
        if (sheet != null) bundle.put(ROOM_SHEET, sheet);
        if (avatar != null) bundle.put(ROOM_AVATAR, avatar);
    }

    public static HeroClass restoreClass(HeroClass vanillaClass, String savedId) {
        if (ModRuntime.hero(savedId) != null) return slot();
        return isSlot(vanillaClass) || vanillaClass == null ? HeroClass.WARRIOR : vanillaClass;
    }

    public static HeroClass restoreRankingClass(HeroClass vanillaClass, Bundle gameData) {
        return restoreClass(vanillaClass, gameData == null || !gameData.contains(Rankings.HERO)
                ? null : savedId(gameData.getBundle(Rankings.HERO)));
    }

    public static String name() {
        return name(id(slot()));
    }

    public static String name(String id) {
        return id == null ? HeroClass.WARRIOR.title() : text(id + ".name", id);
    }

    public static String description() {
        return description(id(slot()));
    }

    public static String description(String id) {
        HeroClass base = base(slot(), id);
        return id == null ? base.desc() : text(id + ".desc", base.desc());
    }

    public static String text(String key, String fallback) {
        String value = ModRuntime.text(key, Messages.lang().code());
        return key.equals(value) ? fallback : value;
    }

    public static String texture(String id, String path, String fallback) {
        if (id == null || path == null) return fallback;
        String key = id.substring(0, id.indexOf(':') + 1) + path;
        try { return Vfs.resolve(key) == null ? fallback : key; }
        catch (IOException e) { return fallback; }
    }

    public static String spritesheet(String id) {
        HeroSpec spec = ModRuntime.hero(id);
        return texture(id, spec == null ? null : spec.spritesheet, base(slot(), id).spritesheet());
    }

    public static String splash(String id) {
        HeroSpec spec = ModRuntime.hero(id);
        return texture(id, spec == null ? null : spec.splash, base(slot(), id).splashArt());
    }

    public static Image avatar(String id) {
        HeroSpec spec = ModRuntime.hero(id);
        String path = spec == null ? null : texture(id, spec.avatar, null);
        if (path == null) return null;
        try { return new Image(path); }
        catch (RuntimeException ex) {
            Game.reportException(ex);
            return null;
        }
    }

    public static ItemSprite starterIcon() {
        HeroSpec spec = ModRuntime.hero(id(slot()));
        Item item = spec == null || spec.kit.weapon == null ? null : ContentBundles.newItem(spec.kit.weapon.id);
        return item == null ? null : new ItemSprite(item);
    }

    public static void grantKit(Hero hero) {
        HeroArchetype type = ModRuntime.legacyHero(id(hero));
        if (type == null) {
            HeroSpec spec = spec(hero);
            if (spec != null) grantCustomKit(hero, spec.kit);
            return;
        }
        hero.belongings.weapon = new RegisteredWeapon(type.starterWeaponId());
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

    private static void grantCustomKit(Hero hero, HeroSpec.Kit kit) {
        KindOfWeapon weapon = configuredItem(kit.weapon, KindOfWeapon.class);
        if (weapon != null) {
            replace(hero, hero.belongings.weapon, weapon, kit.weapon);
            hero.belongings.weapon = weapon;
            weapon.activate(hero);
        }
        Armor armor = configuredItem(kit.armor, Armor.class);
        if (armor != null) {
            replace(hero, hero.belongings.armor, armor, kit.armor);
            hero.belongings.armor = armor;
            armor.activate(hero);
        }
        Artifact artifact = configuredItem(kit.artifact, Artifact.class);
        if (artifact != null) {
            replace(hero, hero.belongings.artifact, artifact, kit.artifact);
            hero.belongings.artifact = artifact;
            artifact.activate(hero);
        }
        for (HeroSpec.Entry entry : kit.items) {
            Item item = configuredItem(entry, Item.class);
            if (item != null) StartingInventory.collect(hero.belongings.backpack, item, entry.options.quickslot);
        }
        for (String id : kit.identified) {
            Item item = ContentBundles.newItem(id);
            if (item != null) item.identify(false);
            for (Item owned : hero.belongings) if (id.equals(GameWorld.id(owned))) owned.identify(false);
        }
    }

    private static <T extends Item> T configuredItem(HeroSpec.Entry entry, Class<T> type) {
        if (entry == null) return null;
        Item item = ContentBundles.newItem(entry.id);
        if (!type.isInstance(item)) return null; // Cross-mod kit references can disappear independently.
        StartingInventory.configure(item, entry.options);
        return type.cast(item);
    }

    private static void replace(Hero hero, EquipableItem old, EquipableItem next, HeroSpec.Entry entry) {
        int quickslot = entry.options.quickslot;
        if (old != null) {
            if (quickslot < 0) quickslot = Dungeon.quickslot.getSlot(old);
            Dungeon.quickslot.clearItem(old);
        }
        if (quickslot >= 0 && quickslot < QuickSlot.SIZE) Dungeon.quickslot.setSlot(quickslot, next);
    }
}
