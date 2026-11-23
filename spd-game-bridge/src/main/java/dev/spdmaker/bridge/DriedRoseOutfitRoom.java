package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Belongings;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.EquipableItem;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MeleeWeapon;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;

import java.util.function.Consumer;

/** The vanilla outfit picker and rejection messages, without constructing a window on authority. */
public final class DriedRoseOutfitRoom {
    private static final String MESSAGE_PREFIX = "items.artifacts.driedrose$wndghosthero.";

    private DriedRoseOutfitRoom() { }

    public static boolean select(Hero hero, DriedRose rose, boolean weaponSlot, Consumer<EquipableItem> selected) {
        return RoomPrompts.item(hero, rose, new WndBag.ItemSelector() {
            @Override public String textPrompt() {
                return Messages.get(MESSAGE_PREFIX + (weaponSlot ? "weapon_prompt" : "armor_prompt"));
            }

            @Override public Class<? extends Bag> preferredBag() { return Belongings.Backpack.class; }

            @Override public boolean itemSelectable(Item item) { return selectable(hero, weaponSlot, item); }

            @Override public void onSelect(Item item) {
                if (item == null || itemSelectable(item)) selected.accept((EquipableItem) item);
                else ItemRoomConfirmations.unavailable();
            }
        });
    }

    private static boolean selectable(Hero hero, boolean weaponSlot, Item item) {
        // Keep type-matching gear selectable: vanilla explains why ineligible items are rejected.
        return (weaponSlot ? item instanceof MeleeWeapon : item instanceof Armor)
                && ItemRoomConfirmations.owned(hero, item);
    }

    public static String rejection(DriedRose rose, EquipableItem item) {
        if (item.unique || (item instanceof Armor && ((Armor) item).checkSeal() != null)) {
            return Messages.get(MESSAGE_PREFIX + "cant_unique");
        }
        if (item.cursed || !item.cursedKnown) return Messages.get(MESSAGE_PREFIX + "cant_cursed");
        int strength = rose.ghostStrength();
        if (item instanceof MeleeWeapon) {
            MeleeWeapon weapon = (MeleeWeapon) item;
            if (!item.levelKnown && weapon.STRReq(0) > strength) return Messages.get(MESSAGE_PREFIX + "cant_strength_unknown");
            if (weapon.STRReq() > strength) return Messages.get(MESSAGE_PREFIX + "cant_strength");
        } else {
            Armor armor = (Armor) item;
            if (!item.levelKnown && armor.STRReq(0) > strength) return Messages.get(MESSAGE_PREFIX + "cant_strength_unknown");
            if (armor.STRReq() > strength) return Messages.get(MESSAGE_PREFIX + "cant_strength");
        }
        return null;
    }
}
