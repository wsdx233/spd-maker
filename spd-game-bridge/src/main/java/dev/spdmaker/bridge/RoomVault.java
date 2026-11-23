package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.AscensionChallenge;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.LostInventory;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Imp;
import com.shatteredpixel.shatteredpixeldungeon.items.EquipableItem;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClothArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.EscapeCrystal;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MagesStaff;
import com.shatteredpixel.shatteredpixeldungeon.levels.VaultLevel;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndSupportPrompt;

/** Remote presentation of the Imp's vault exchange; the authority validates travel before touching equipment. */
public final class RoomVault {
    public interface CrystalAccess {
        void authorityLeaveVault(Item reward, int score);
    }

    @FunctionalInterface
    public interface EscapeHandler {
        String request(Hero hero, EscapeCrystal crystal, Item reward, int score);
    }

    private static EscapeHandler escape;

    private RoomVault() { }

    public static Authority.Scope captureEscape(EscapeHandler handler) {
        if (!Authority.active() || escape != null) throw new IllegalStateException("Invalid vault travel scope");
        escape = handler;
        return () -> escape = null;
    }

    public static boolean canEnter(Hero hero) {
        return !Imp.Quest.isOld() && Imp.Quest.given() && !Imp.Quest.isCompleted()
                && hero.buff(AscensionChallenge.class) == null && hero.buff(LostInventory.class) == null
                && hero.belongings.getItem(EscapeCrystal.class) == null;
    }

    public static void confirmEntry(Hero hero, Runnable accept) {
        ItemRoomConfirmations.options(hero, null, impTitle(), Messages.get(Imp.class, "enter_text"),
                new String[]{Messages.get(Imp.class, "enter_yes"), Messages.get(Imp.class, "enter_no")}, choice -> {
                    if (choice != null && choice == 0) accept.run();
                });
    }

    public static void enter(Hero hero) {
        hero.live();
        hero.HP = hero.HT;
        EscapeCrystal crystal = new EscapeCrystal();
        // Currency belongs to the room or floor, never to a seat's serialized backpack.
        int gold = Dungeon.gold, energy = Dungeon.energy;
        Dungeon.gold = Dungeon.energy = 0;
        try {
            crystal.storeHeroBelongings(hero);
        } finally {
            Dungeon.gold = gold;
            Dungeon.energy = energy;
        }
        crystal.collect();
        hero.belongings.armor = new ClothArmor();
        hero.belongings.armor.identify();
        hero.updateHT(false);
    }

    public static boolean hasStash(EscapeCrystal crystal) {
        return crystal != null && crystal.storedItems != null && crystal.storedItems.contains(EscapeCrystal.BELONGINGS);
    }

    public static void restore(EscapeCrystal crystal, Item reward, int score) {
        int gold = Dungeon.gold, energy = Dungeon.energy;
        try {
            ((CrystalAccess) crystal).authorityLeaveVault(reward, score);
        } finally {
            Dungeon.gold = gold;
            Dungeon.energy = energy;
        }
    }

    public static void cannotLeaveYet(Hero hero, EscapeCrystal crystal) {
        ItemRoomConfirmations.options(hero, crystal, impTitle(), Messages.get(EscapeCrystal.class, "leaving_start"),
                new String[]{Messages.get(WndSupportPrompt.class, "close")}, ignored -> { });
    }

    public static void confirmEscape(Hero hero, EscapeCrystal crystal, int score, String body) {
        ItemRoomConfirmations.options(hero, crystal, impTitle(), body, exitLabels(), choice -> {
            if (choice == null || choice != 0 || !available(hero, crystal)) return;
            if (score < 500) {
                requestEscape(hero, crystal, null, score);
                return;
            }
            RoomPrompts.item(hero, crystal, new WndBag.ItemSelector() {
                @Override public String textPrompt() { return Messages.get(EscapeCrystal.class, "prompt"); }
                @Override public boolean itemSelectable(Item item) { return eligible(item, score); }
                @Override public void onSelect(Item item) {
                    if (item == null || !available(hero, crystal) || !eligible(item, score)) return;
                    String desc = Messages.get(EscapeCrystal.class, "leaving_item");
                    if (item instanceof Armor && ((Armor) item).checkSeal() != null) {
                        desc += "\n\n" + Messages.get(EscapeCrystal.class, "leaving_seal");
                    } else if (item instanceof MagesStaff) {
                        desc += "\n\n" + Messages.get(EscapeCrystal.class, "leaving_staff");
                    }
                    ItemRoomConfirmations.options(hero, crystal, Messages.titleCase(item.title()), desc, exitLabels(), selected -> {
                        if (selected == null || selected != 0 || !available(hero, crystal)) return;
                        if (!ItemRoomConfirmations.owned(hero, item) || !eligible(item, score)) {
                            Authority.requirePresentation("That vault reward is no longer available");
                            return;
                        }
                        requestEscape(hero, crystal, item, score);
                    });
                }
            });
        });
    }

    /** Same eligibility as the native bag callback in EscapeCrystal.execute. */
    private static boolean eligible(Item item, int score) {
        if (item instanceof EscapeCrystal) return false;
        if (score <= 1000) return !item.unique && !(item instanceof EquipableItem || item instanceof Wand);
        if (score >= 4000) return item instanceof MagesStaff ? ((MagesStaff) item).wandClass() != null : !item.unique;
        int maxLevel = score > 2000 ? 1 : 0;
        if (item instanceof MagesStaff) return ((MagesStaff) item).wandClass() != null && item.level() <= maxLevel + 1;
        if (item instanceof Armor && ((Armor) item).checkSeal() != null) return item.level() <= maxLevel + 1;
        return item.level() <= maxLevel && !item.unique;
    }

    public static Item takeOneReward(Item reward) {
        return reward == null || reward instanceof EquipableItem ? reward : reward.duplicate().quantity(1);
    }

    private static boolean available(Hero hero, EscapeCrystal crystal) {
        return Dungeon.level instanceof VaultLevel && !Imp.Quest.isCompleted() && hasStash(crystal)
                && ItemRoomConfirmations.owned(hero, crystal);
    }

    private static void requestEscape(Hero hero, EscapeCrystal crystal, Item reward, int score) {
        String error = escape == null ? "Vault travel is unavailable" : escape.request(hero, crystal, reward, score);
        if (error != null) Authority.requirePresentation(error);
    }

    private static String impTitle() { return Messages.titleCase(Messages.get(Imp.class, "name")); }

    private static String[] exitLabels() {
        return new String[]{Messages.get(EscapeCrystal.class, "leaving_yes"), Messages.get(EscapeCrystal.class, "leaving_no")};
    }
}
