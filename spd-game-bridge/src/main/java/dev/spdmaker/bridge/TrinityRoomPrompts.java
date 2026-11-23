package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.cleric.Trinity;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.BodyForm;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.ClericSpell;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.MindForm;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.SpiritForm;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HolyTome;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.journal.Catalog;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndUpgrade;
import com.watabou.noosa.audio.Sample;
import com.watabou.utils.Bundlable;
import com.watabou.utils.Reflection;

import java.util.ArrayList;
import java.util.List;

/** Authority counterpart of the type picker opened by the three form spells, not Trinity activation. */
public final class TrinityRoomPrompts {
    public interface Imbues {
        void roomImbue(ClericSpell spell, Bundlable effect);
    }

    private TrinityRoomPrompts() { }

    public static void open(HolyTome tome, Hero hero, ClericSpell spell) {
        if (!(hero.armorAbility instanceof Trinity) || !ClericRoomPrompts.canCast(tome, hero, spell)) {
            ClericRoomPrompts.unavailable();
            return;
        }
        Trinity trinity = (Trinity) hero.armorAbility;
        List<Bundlable> effects = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (Catalog category : categories(spell)) {
            for (Class<?> type : category.items()) {
                if (type == HolyTome.class || !Statistics.itemTypesDiscovered.contains(type)) continue;
                Bundlable effect = Reflection.newInstance(type.asSubclass(Bundlable.class));
                if (effect == null) continue;
                effects.add(effect);
                labels.add(Messages.titleCase(name(effect)));
            }
        }
        ClericRoomPrompts.page(tome, hero, Messages.titleCase(spell.name()), effects.isEmpty()
                        ? "No eligible effects have been discovered." : Messages.get(Trinity.WndItemtypeSelect.class, "text"),
                labels, 0, () -> hero.armorAbility == trinity && ClericRoomPrompts.canCast(tome, hero, spell),
                choice -> confirm(tome, hero, spell, trinity, effects.get(choice), labels.get(choice)));
    }

    private static void confirm(HolyTome tome, Hero hero, ClericSpell spell, Trinity trinity, Bundlable effect, String label) {
        Class<?> type = effect.getClass();
        if (!eligible(tome, hero, spell, trinity, type)) {
            ClericRoomPrompts.unavailable();
            return;
        }
        String form = spell == BodyForm.INSTANCE ? "body" : spell == MindForm.INSTANCE ? "mind" : "spirit";
        if (!RoomPrompts.options(hero, tome, label, Trinity.trinityItemUseText(type),
                new String[]{Messages.get(Trinity.WndItemConfirm.class, form), Messages.get(WndUpgrade.class, "back")},
                choice -> {
                    if (choice == null) return;
                    if (choice != 0) {
                        open(tome, hero, spell);
                        return;
                    }
                    if (!eligible(tome, hero, spell, trinity, type)) {
                        ClericRoomPrompts.unavailable();
                        return;
                    }
                    ((Imbues) trinity).roomImbue(spell, effect);
                    spell.onSpellCast(tome, hero);
                    hero.sprite.operate(hero.pos);
                    Sample.INSTANCE.play(Assets.Sounds.TELEPORT);
                })) ClericRoomPrompts.unavailable();
    }

    private static boolean eligible(HolyTome tome, Hero hero, ClericSpell spell, Trinity trinity, Class<?> type) {
        return hero.armorAbility == trinity && ClericRoomPrompts.canCast(tome, hero, spell)
                && Statistics.itemTypesDiscovered.contains(type);
    }

    private static String name(Bundlable effect) {
        if (effect instanceof Weapon.Enchantment) return ((Weapon.Enchantment) effect).name();
        if (effect instanceof Armor.Glyph) return ((Armor.Glyph) effect).name();
        return Messages.get(effect, "name");
    }

    private static Catalog[] categories(ClericSpell spell) {
        if (spell == BodyForm.INSTANCE) return new Catalog[]{Catalog.ENCHANTMENTS, Catalog.GLYPHS};
        if (spell == MindForm.INSTANCE) return new Catalog[]{Catalog.WANDS, Catalog.THROWN_WEAPONS, Catalog.TIPPED_DARTS};
        if (spell == SpiritForm.INSTANCE) return new Catalog[]{Catalog.RINGS, Catalog.ARTIFACTS};
        throw new IllegalArgumentException("Not a Trinity form spell");
    }
}
