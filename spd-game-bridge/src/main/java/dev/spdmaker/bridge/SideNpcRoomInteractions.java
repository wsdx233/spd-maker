package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Badges;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.ArmorAbility;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.Ratmogrify;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.RatKing;
import com.shatteredpixel.shatteredpixeldungeon.items.KingsCrown;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndGameInProgress;

import java.util.function.Consumer;

/** Authority-side Rat King dialogue and shared reach checks for side NPCs. */
public final class SideNpcRoomInteractions {
    private static final int PAGE_CODE_POINTS = 120; // DungeonWorld's per-field wire limit.

    private SideNpcRoomInteractions() { }

    public static boolean inReach(Level level, Mob npc, Char customer) {
        if (!(customer instanceof Hero) || customer != Dungeon.hero || !customer.isAlive()
                || level == null || level != Dungeon.level || !npc.isAlive() || npc.invisible > 0
                || !level.mobs.contains(npc) || Actor.findById(npc.id()) != npc || !npc.heroShouldInteract()) {
            return false;
        }
        return npc.pos >= 0 && level.heroFOV != null && npc.pos < level.heroFOV.length
                && level.heroFOV[npc.pos] && npc.canInteract(customer);
    }

    public static boolean ratKing(RatKing king, Char customer) {
        Level level = Dungeon.level;
        if (!inReach(level, king, customer)) return false;
        Hero hero = (Hero) customer;
        king.sprite.turnTo(king.pos, hero.pos);
        if (king.state == king.SLEEPING) {
            king.notice();
            king.yell(text("not_sleeping"));
            king.state = king.WANDERING;
            return true;
        }

        KingsCrown crown = hero.belongings.getItem(KingsCrown.class);
        Armor armor = hero.belongings.armor();
        if (crown == null) {
            king.yell(text(hero.armorAbility instanceof Ratmogrify ? "crown_after" : "what_is_it"));
        } else if (armor == null) {
            king.yell(text("crown_clothes"));
        } else if (new Offer(level, king, hero, crown, armor).open()) {
            Badges.validateRatmogrify();
        } else {
            Authority.requirePresentation("The Rat King's offer needs a room prompt");
            return false;
        }
        return true;
    }

    private static final class Offer {
        private final Level level;
        private final RatKing king;
        private final Hero hero;
        private final KingsCrown crown;
        private final Armor armor;
        private final HeroClass heroClass;
        private final ArmorAbility previousAbility;

        Offer(Level level, RatKing king, Hero hero, KingsCrown crown, Armor armor) {
            this.level = level;
            this.king = king;
            this.hero = hero;
            this.crown = crown;
            this.armor = armor;
            heroClass = hero.heroClass;
            previousAbility = hero.armorAbility;
        }

        boolean open() {
            return page(king.name(), text("crown_desc"),
                    new String[]{text("crown_yes"), text("crown_info"), text("crown_no")}, choice -> {
                        switch (choice) {
                            case 0:
                                // Keep the authoritative parts of the vanilla upgrade, but do not
                                // reset RatKingSprite: room mobs have simulation sprites.
                                crown.upgradeArmor(hero, armor, new Ratmogrify());
                                Statistics.qualifiedForRandomVictoryBadge = false;
                                king.yell(text("crown_thankyou"));
                                break;
                            case 1:
                                info();
                                break;
                            case 2:
                                king.yell(text("crown_fine"));
                                break;
                            default:
                                break;
                        }
                    });
        }

        private void info() {
            Ratmogrify ability = new Ratmogrify();
            StringBuilder body = new StringBuilder(ability.desc());
            for (Talent talent : ability.talents()) {
                // Don't toggle Ratmogrify.useRatroicEnergy, a presentation static.
                String title = talent == Talent.HEROIC_ENERGY
                        ? Messages.get(Talent.class, "heroic_energy.rat_title") : talent.title();
                body.append("\n\n").append(Messages.titleCase(title)).append('\n').append(talent.desc());
            }
            page(ability.name(), body.toString(), new String[]{continueLabel()}, choice -> {
                if (choice == 0) open();
            });
        }

        private boolean available() {
            if (inReach(level, king, hero) && king.state != king.SLEEPING
                    && hero.belongings.contains(crown) && crown.quantity() > 0
                    && hero.belongings.armor() == armor && hero.heroClass == heroClass
                    && hero.armorAbility == previousAbility) return true;
            Authority.requirePresentation("The Rat King's offer is no longer available");
            return false;
        }

        private boolean page(String title, String body, String[] labels, Consumer<Integer> select) {
            if (body.codePointCount(0, body.length()) <= PAGE_CODE_POINTS) {
                return RoomPrompts.options(hero, null, Messages.titleCase(title), body, labels, choice -> {
                    if (choice != null && available()) select.accept(choice);
                });
            }
            int end = body.offsetByCodePoints(0, PAGE_CODE_POINTS);
            for (int i = end - 1; i > 0; i--) {
                if (Character.isWhitespace(body.charAt(i))) {
                    end = i;
                    break;
                }
            }
            String rest = body.substring(end).trim();
            return RoomPrompts.options(hero, null, Messages.titleCase(title), body.substring(0, end),
                    new String[]{continueLabel()}, choice -> {
                        if (choice != null && choice == 0 && available()) page(title, rest, labels, select);
                    });
        }
    }

    private static String text(String key) { return Messages.get(RatKing.class, key); }
    private static String continueLabel() { return Messages.get(WndGameInProgress.class, "continue"); }
}
