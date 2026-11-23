package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Belongings;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.InventoryScroll;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfEnchantment;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfEnchantment;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.watabou.noosa.audio.Sample;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/** Enchantment candidates belong to one authority continuation, not the vanilla window statics. */
public final class ScrollEnchantmentRoom {
    private ScrollEnchantmentRoom() { }

    public static void read(Hero hero, ScrollOfEnchantment scroll) {
        if (!ItemRoomConfirmations.owned(hero, scroll)) {
            ItemRoomConfirmations.unavailable();
            return;
        }
        boolean detached = !scroll.isKnown();
        if (detached) {
            scroll.identify();
            scroll = (ScrollOfEnchantment) scroll.detach(hero.belongings.backpack);
        }
        selectItem(hero, scroll, detached);
    }

    private static void selectItem(Hero hero, ScrollOfEnchantment scroll, boolean detached) {
        if (!RoomPrompts.item(hero, detached ? null : scroll, new WndBag.ItemSelector() {
            @Override public String textPrompt() { return Messages.get(scroll, "inv_title"); }
            @Override public Class<? extends Bag> preferredBag() { return Belongings.Backpack.class; }
            @Override public boolean itemSelectable(Item item) { return ScrollOfEnchantment.enchantable(item); }
            @Override public void onSelect(Item item) {
                if (item == null) {
                    if (detached) discardUnknown(hero, scroll);
                    return;
                }
                if (!ItemRoomConfirmations.owned(hero, item) || !itemSelectable(item)) {
                    ItemRoomConfirmations.unavailable();
                    return;
                }
                Item consumed = detached ? scroll : scroll.detach(hero.belongings.backpack);
                if (consumed instanceof ScrollOfEnchantment) roll(hero, (ScrollOfEnchantment) consumed, item);
                else ItemRoomConfirmations.unavailable();
            }
        })) ItemRoomConfirmations.unavailable();
    }

    private static void discardUnknown(Hero hero, ScrollOfEnchantment scroll) {
        if (!RoomPrompts.options(hero, null, Messages.titleCase(scroll.name()), Messages.get(InventoryScroll.class, "warning"),
                new String[]{Messages.get(InventoryScroll.class, "yes"), Messages.get(InventoryScroll.class, "no")}, choice -> {
                    if (choice != null && choice == 0) hero.spendAndNext(1f); // Scroll.TIME_TO_READ
                    else selectItem(hero, scroll, true);
                })) ItemRoomConfirmations.unavailable();
    }

    private static void roll(Hero hero, ScrollOfEnchantment scroll, Item item) {
        if (item instanceof Weapon) {
            Weapon weapon = (Weapon) item;
            Weapon.Enchantment previous = weapon.enchantment;
            Class<? extends Weapon.Enchantment> existing = previous == null ? null : previous.getClass();
            Weapon.Enchantment common = Weapon.Enchantment.randomCommon(existing);
            Weapon.Enchantment uncommon = Weapon.Enchantment.randomUncommon(existing);
            Weapon.Enchantment third = Weapon.Enchantment.random(existing, common.getClass(), uncommon.getClass());
            Weapon.Enchantment[] choices = {common, uncommon, third};
            offer(hero, scroll, item, "weapon", new String[]{common.name(), uncommon.name(), third.name(), Messages.get(scroll, "cancel")},
                    List.of(common.desc(), uncommon.desc(), third.desc()), () -> weapon.enchantment == previous,
                    index -> weapon.enchant(choices[index]));
        } else {
            Armor armor = (Armor) item;
            Armor.Glyph previous = armor.glyph;
            Class<? extends Armor.Glyph> existing = previous == null ? null : previous.getClass();
            Armor.Glyph common = Armor.Glyph.randomCommon(existing);
            Armor.Glyph uncommon = Armor.Glyph.randomUncommon(existing);
            Armor.Glyph third = Armor.Glyph.random(existing, common.getClass(), uncommon.getClass());
            Armor.Glyph[] choices = {common, uncommon, third};
            offer(hero, scroll, item, "armor", new String[]{common.name(), uncommon.name(), third.name(), Messages.get(scroll, "cancel")},
                    List.of(common.desc(), uncommon.desc(), third.desc()), () -> armor.glyph == previous,
                    index -> armor.inscribe(choices[index]));
        }
    }

    private static void offer(Hero hero, ScrollOfEnchantment scroll, Item target, String kind, String[] labels,
                              List<String> descriptions, BooleanSupplier unchanged, IntConsumer apply) {
        // The decision clock checks this predicate with the foreground world still mounted.
        BooleanSupplier valid = () -> hero.isAlive() && target.quantity() > 0
                && hero.belongings.contains(target) && unchanged.getAsBoolean();
        if (!RoomPrompts.enchantment(hero, target, Messages.titleCase(scroll.name()), Messages.get(scroll, kind), labels,
                descriptions, valid, choice -> {
                    if (!valid.getAsBoolean() || !ScrollOfEnchantment.enchantable(target)) {
                        ItemRoomConfirmations.unavailable();
                    } else if (choice == null || choice == descriptions.size()) {
                        if (!RoomPrompts.options(hero, target, Messages.titleCase(scroll.name()), Messages.get(scroll, "cancel_warn"),
                                new String[]{Messages.get(scroll, "cancel_warn_yes"), Messages.get(scroll, "cancel_warn_no")}, confirm -> {
                                    if (confirm == null || confirm == 1) {
                                        if (valid.getAsBoolean()) offer(hero, scroll, target, kind, labels, descriptions, unchanged, apply);
                                        else ItemRoomConfirmations.unavailable();
                                    }
                                })) ItemRoomConfirmations.unavailable();
                    } else {
                        apply.accept(choice);
                        GLog.p(Messages.get(StoneOfEnchantment.class, kind));
                        scroll.readAnimation();
                        Sample.INSTANCE.play(Assets.Sounds.READ);
                    }
                })) ItemRoomConfirmations.unavailable();
    }
}
