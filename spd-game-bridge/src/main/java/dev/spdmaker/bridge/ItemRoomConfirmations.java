package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.MagicalInfusion;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndGameInProgress;

import java.util.function.Consumer;
import java.util.function.IntPredicate;

/** Item choices that must be resumed with the owning hero mounted, never in a server-side window. */
public final class ItemRoomConfirmations {
    private static final int PAGE_SIZE = 120; // DungeonWorld's per-field wire limit (code points).

    private ItemRoomConfirmations() { }

    public static boolean owned(Hero hero, Item item) {
        return hero != null && Dungeon.hero == hero && hero.isAlive()
                && item.quantity() > 0 && hero.belongings.contains(item);
    }

    public static void unavailable() {
        Authority.requirePresentation("That item choice is no longer available");
    }

    public static void options(Hero hero, Item source, String title, String body, String[] labels,
                               Consumer<Integer> select) {
        options(hero, source, title, body, labels, select, null);
    }

    public static void options(Hero hero, Item source, String title, String body, String[] labels,
                               Consumer<Integer> select, IntPredicate instantChoice) {
        // Do not let the transport silently truncate a damage warning or mode description.
        if (body.codePointCount(0, body.length()) > PAGE_SIZE) {
            int end = body.offsetByCodePoints(0, PAGE_SIZE);
            for (int i = end; i > 0; i--) {
                if (Character.isWhitespace(body.charAt(i - 1))) {
                    end = i;
                    break;
                }
            }
            String first = body.substring(0, end).trim();
            String rest = body.substring(end).trim();
            if (RoomPrompts.options(hero, source, title, first,
                    new String[]{Messages.get(WndGameInProgress.class, "continue")}, choice -> {
                        if (choice == null) return;
                        if (source == null ? Dungeon.hero == hero && hero.isAlive() : owned(hero, source)) {
                            options(hero, source, title, rest, labels, select, instantChoice);
                        } else unavailable();
                    }, ignored -> true)) return;
        } else if (RoomPrompts.options(hero, source, title, body, labels, select, instantChoice)) {
            return;
        }
        unavailable();
    }

    public static void infusion(Hero hero, MagicalInfusion infusion, Item target) {
        if (!validInfusion(hero, infusion, target)) {
            unavailable();
            return;
        }
        if (!RoomPrompts.upgradeConfirmation(hero, infusion, target, false, choice -> {
            if (choice == null || choice == 1) {
                if (owned(hero, infusion)) infusion.reShowSelector();
                else unavailable();
                return;
            }
            if (!validInfusion(hero, infusion, target)) {
                unavailable();
                return;
            }
            infusion.useAnimation();
            Item upgraded = infusion.upgradeItem(target);
            infusion.detach(hero.belongings.backpack);
            MagicalInfusion more = hero.belongings.getItem(infusion.getClass());
            if (more != null && owned(hero, upgraded) && upgraded.isUpgradable()) infusion(hero, more, upgraded);
        })) unavailable();
    }

    private static boolean validInfusion(Hero hero, MagicalInfusion infusion, Item target) {
        return owned(hero, infusion) && hero.belongings.backpack.contains(infusion)
                && target != null && owned(hero, target) && target.isUpgradable();
    }
}
