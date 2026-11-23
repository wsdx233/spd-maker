package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.ArmorAbility;
import com.shatteredpixel.shatteredpixeldungeon.items.KingsCrown;
import com.shatteredpixel.shatteredpixeldungeon.items.TengusMask;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClassArmor;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.watabou.utils.Random;

import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Resolve the native progression choices on the seat's actor timeline, without opening server-side windows. */
public final class ClassRoomPrompts {
    private ClassRoomPrompts() { }

    public static boolean subclass(TengusMask mask, Hero hero) {
        HeroClass type = hero.heroClass;
        HeroSubClass previous = hero.subClass;
        HeroSubClass[] choices = type.subClasses();
        return RoomPrompts.progression(RoomPrompts.Kind.SUBCLASS, hero, mask, choices.length + 1,
                () -> choices.length > 0 && hero.heroClass == type && hero.subClass == previous,
                choose(choices.length, index -> mask.choose(choices[index])));
    }

    public static boolean ability(KingsCrown crown, Armor armor, Hero hero) {
        HeroClass type = hero.heroClass;
        ArmorAbility previous = hero.armorAbility;
        ArmorAbility[] choices = type.armorAbilities();
        return RoomPrompts.progression(RoomPrompts.Kind.ABILITY, hero, crown == null ? armor : crown,
                choices.length + (crown == null ? 0 : 1),
                () -> choices.length > 0 && armor != null && hero.belongings.armor() == armor && hero.heroClass == type
                        && hero.armorAbility == previous && (crown != null || previous == null),
                choose(choices.length, index -> (crown == null ? new KingsCrown() : crown)
                        .upgradeArmor(hero, crown == null ? null : armor, choices[index])));
    }

    public static void transfer(ClassArmor receiving, Hero hero, Consumer<Armor> apply) {
        String select = Messages.get(ClassArmor.class, "transfer_prompt");
        ItemRoomConfirmations.options(hero, receiving, Messages.get(ClassArmor.class, "transfer_title"),
                Messages.get(ClassArmor.class, "transfer_desc"),
                new String[]{select, Messages.get(ClassArmor.class, "transfer_cancel")}, choice -> {
                    if (choice == null || choice != 0) return;
                    if (!ItemRoomConfirmations.owned(hero, receiving)) {
                        ItemRoomConfirmations.unavailable();
                        return;
                    }
                    RoomPrompts.item(hero, receiving, new WndBag.ItemSelector() {
                        @Override public String textPrompt() { return select; }
                        @Override public boolean itemSelectable(Item item) { return item instanceof Armor && item != receiving; }
                        @Override public void onSelect(Item item) {
                            if (item == null) return;
                            if (!itemSelectable(item) || !ItemRoomConfirmations.owned(hero, item)) {
                                ItemRoomConfirmations.unavailable();
                                return;
                            }
                            apply.accept((Armor) item);
                        }
                    });
                });
    }

    private static Consumer<Integer> choose(int count, IntConsumer apply) {
        return index -> {
            if (index == null) return;
            boolean random = index == count;
            apply.accept(random ? Random.Int(count) : index);
            if (!random) Statistics.qualifiedForRandomVictoryBadge = false;
        };
    }
}
