package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.BodyForm;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.ClericSpell;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.HolyWard;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.HolyWeapon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.InventoryClericSpell;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.MindForm;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.SpiritForm;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.TargetedClericSpell;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HolyTome;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndClericSpells;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndGameInProgress;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndSupportPrompt;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndUpgrade;
import com.watabou.noosa.Image;
import com.watabou.utils.RectF;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntPredicate;

/** The room offers vanilla spells, but never instantiates the cleric's cast window. */
public final class ClericRoomPrompts {
    // Leave room for navigation in the stock options window, also on small screens.
    private static final int OPTIONS_PER_PAGE = 6;

    private ClericRoomPrompts() { }

    public static void open(HolyTome tome, Hero hero) {
        if (!canUse(tome, hero)) {
            unavailable();
            return;
        }
        List<String> labels = new ArrayList<>();
        List<ClericSpell> spells = new ArrayList<>();
        for (int tier = 1; tier <= Talent.MAX_TALENT_TIERS; tier++) {
            for (ClericSpell spell : ClericSpell.getSpellList(hero, tier)) {
                if (tome.canCast(hero, spell)) {
                    int cost = Math.max(0, (int) Math.ceil(spell.chargeUse(hero)));
                    labels.add(Messages.titleCase(spell.name()) + " (" + cost + ")");
                    spells.add(spell);
                }
            }
        }
        page(tome, hero, Messages.titleCase(Messages.get(WndClericSpells.class, "cast_title")),
                spells.isEmpty() ? Messages.get(tome, "no_spell") : "", labels, 0,
                () -> canUse(tome, hero), choice -> {
                    ClericSpell spell = spells.get(choice);
                    if (canCast(tome, hero, spell)) spell.onCast(tome, hero);
                    else unavailable();
                }, index -> opensPromptOrInstant(spells.get(index)));
    }

    private static boolean opensPromptOrInstant(ClericSpell spell) {
        return spell instanceof TargetedClericSpell || spell instanceof InventoryClericSpell
                || spell instanceof BodyForm || spell instanceof MindForm || spell instanceof SpiritForm
                || spell == HolyWeapon.INSTANCE || spell == HolyWard.INSTANCE;
    }

    static void page(HolyTome tome, Hero hero, String title, String body, List<String> options, int start,
                     BooleanSupplier valid, IntConsumer select) {
        page(tome, hero, title, body, options, start, valid, select, ignored -> true);
    }

    static void page(HolyTome tome, Hero hero, String title, String body, List<String> options, int start,
                     BooleanSupplier valid, IntConsumer select, IntPredicate instantOption) {
        if (options.isEmpty()) {
            if (!RoomPrompts.options(hero, tome, title, body,
                    new String[]{Messages.get(WndSupportPrompt.class, "close")}, ignored -> { }, ignored -> true)) unavailable();
            return;
        }

        int count = Math.min(OPTIONS_PER_PAGE, options.size() - start);
        boolean back = start > 0, more = start + count < options.size();
        String[] labels = new String[count + (back ? 1 : 0) + (more ? 1 : 0)];
        for (int i = 0; i < count; i++) labels[i] = options.get(start + i);
        if (back) labels[count] = Messages.get(WndUpgrade.class, "back");
        if (more) labels[labels.length - 1] = Messages.get(WndGameInProgress.class, "continue");

        if (!RoomPrompts.options(hero, tome, title, body, labels, choice -> {
            if (choice == null) return;
            if (!valid.getAsBoolean()) unavailable();
            else if (choice < count) select.accept(start + choice);
            else page(tome, hero, title, body, options,
                        start + (back && choice == count ? -OPTIONS_PER_PAGE : OPTIONS_PER_PAGE), valid, select, instantOption);
        }, choice -> choice >= 0 && choice < labels.length
                && (choice >= count || instantOption.test(start + choice)))) unavailable();
    }

    public static CellSelector.Listener guardCell(HolyTome tome, Hero hero, ClericSpell spell,
                                                  CellSelector.Listener nativeSelector) {
        return new CellSelector.Listener() {
            @Override public String prompt() { return nativeSelector.prompt(); }

            @Override public void onSelect(Integer cell) {
                if (cell == null) return;
                if (canCast(tome, hero, spell)) nativeSelector.onSelect(cell);
                else unavailable();
            }
        };
    }

    public static WndBag.ItemSelector guardItem(HolyTome tome, Hero hero, ClericSpell spell,
                                                WndBag.ItemSelector nativeSelector) {
        return new WndBag.ItemSelector() {
            @Override public String textPrompt() { return nativeSelector.textPrompt(); }

            @Override public boolean itemSelectable(Item item) {
                return hero.belongings.contains(item) && nativeSelector.itemSelectable(item);
            }

            @Override public void onSelect(Item item) {
                if (item == null) return;
                if (canCast(tome, hero, spell) && itemSelectable(item)) nativeSelector.onSelect(item);
                else unavailable();
            }
        };
    }

    private static boolean canUse(HolyTome tome, Hero hero) {
        return hero == Dungeon.hero && hero.isAlive() && hero.belongings.contains(tome)
                && tome.actions(hero).contains(HolyTome.AC_CAST);
    }

    static boolean canCast(HolyTome tome, Hero hero, ClericSpell spell) {
        if (!canUse(tome, hero) || !tome.canCast(hero, spell)) return false;
        for (int tier = 1; tier <= Talent.MAX_TALENT_TIERS; tier++) {
            if (ClericSpell.getSpellList(hero, tier).contains(spell)) return true;
        }
        return false;
    }

    public static Image untexturedBeam() { return BeamGeometry.SOURCE; }

    private static final class BeamGeometry extends Image {
        private static final Image SOURCE = new BeamGeometry();

        private BeamGeometry() {
            // Vanilla's Beam constructor copies this frame and divides by its width.
            frame = new RectF(0, 0, 1, 1);
            width = height = 1;
        }
    }

    static void unavailable() {
        Authority.requirePresentation(Messages.get(HolyTome.class, "no_spell"));
    }
}
