package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Berserk;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Combo;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Momentum;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MonkEnergy;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Preparation;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.SnipersMark;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroAction;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.items.KindOfWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HolyTome;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MeleeWeapon;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.ui.ActionIndicator;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndCombo;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndMonkAbilities;

import java.util.ArrayList;
import java.util.List;

/** Authority entry points for the routed hero's vanilla ActionIndicator. */
public final class RoomActionIndicator {
    public interface ComboSelection {
        Combo.ComboMove authorityComboMove();
        void authorityComboMove(Combo.ComboMove move);
    }

    private RoomActionIndicator() { }

    /** Call with the hero's floor and member mounted. No icon or window is constructed. */
    public static int offeredBuffId() {
        Buff buff = activeBuff();
        return buff == null ? 0 : buff.id();
    }

    /** Call inside the hero's semantic actor turn and RoomPrompts capture scope. */
    public static boolean activate(int expectedBuffId) {
        Buff buff = activeBuff();
        if (buff == null || buff.id() != expectedBuffId) return false;
        try (Authority.Scope context = AuthorityStatics.buffPromptContext(Dungeon.hero)) {
            ((ActionIndicator.Action) buff).doAction();
        }
        return true;
    }

    /** True when activating this offered ActionIndicator buff only opens a menu or targeting selector. */
    public static boolean isInstantActivation(int expectedBuffId) {
        Buff buff = activeBuff();
        if (buff == null || buff.id() != expectedBuffId) return false;
        if (buff instanceof Combo || buff instanceof MonkEnergy
                || buff instanceof Preparation || buff instanceof HolyTome.TomeRecharge) return true;
        if (buff instanceof MeleeWeapon.Charger) {
            Hero hero = Dungeon.hero;
            KindOfWeapon primary = hero == null ? null : hero.belongings.weapon();
            return primary instanceof MeleeWeapon && ((MeleeWeapon) primary).targetingPrompt() != null;
        }
        return false;
    }

    private static Buff activeBuff() {
        Authority.Member member = Authority.currentMember();
        if (member == null || member.hero() != Dungeon.hero || Dungeon.level == null) return null;
        ActionIndicator.Action action = ActionIndicator.action;
        if (!(action instanceof Berserk || action instanceof Combo || action instanceof Momentum
                || action instanceof MonkEnergy || action instanceof Preparation || action instanceof SnipersMark
                || action instanceof HolyTome.TomeRecharge || action instanceof MeleeWeapon.Charger)) return null;
        Buff buff = (Buff) action;
        return attached(buff, Dungeon.hero) && (!(buff instanceof Preparation) || preparing(Dungeon.hero)) ? buff : null;
    }

    private static boolean attached(Buff buff, Hero hero) {
        return hero != null && hero.isAlive() && buff.target == hero && Actor.findById(buff.id()) == buff;
    }

    private static boolean preparing(Hero hero) {
        return hero.subClass == HeroSubClass.ASSASSIN && hero.invisible > 0;
    }

    private static boolean valid(Buff buff, Hero hero, Level level) {
        return Authority.active() && Authority.currentMember() != null && hero == Dungeon.hero
                && level != null && level == Dungeon.level && attached(buff, hero);
    }

    public static void combo(Combo combo) {
        Hero hero = Dungeon.hero;
        Level level = Dungeon.level;
        List<Combo.ComboMove> moves = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (Combo.ComboMove move : Combo.ComboMove.values()) {
            if (!combo.canUseMove(move)) continue;
            moves.add(move);
            labels.add(Messages.titleCase(move.title()));
        }
        if (moves.isEmpty() || !RoomPrompts.options(hero, null, Messages.get(WndCombo.class, "title"), "",
                labels.toArray(new String[0]), choice -> {
                    if (choice == null) return;
                    Combo.ComboMove move = moves.get(choice);
                    if (!valid(combo, hero, level) || !combo.canUseMove(move)) {
                        unavailable();
                        return;
                    }
                    ComboSelection selection = (ComboSelection) combo;
                    Combo.ComboMove previous = selection.authorityComboMove();
                    try { combo.useMove(move); }
                    finally { selection.authorityComboMove(previous); }
                })) unavailable();
    }

    public static void monk(MonkEnergy energy) {
        Hero hero = Dungeon.hero;
        Level level = Dungeon.level;
        List<MonkEnergy.MonkAbility> abilities = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (MonkEnergy.MonkAbility ability : MonkEnergy.MonkAbility.abilities) {
            if (!ability.usable(energy)) continue;
            abilities.add(ability);
            labels.add(Messages.titleCase(ability.name()));
        }
        if (abilities.isEmpty() || !RoomPrompts.options(hero, null, Messages.get(WndMonkAbilities.class, "title"), "",
                labels.toArray(new String[0]), choice -> {
                    if (choice == null) return;
                    MonkEnergy.MonkAbility ability = abilities.get(choice);
                    if (!valid(energy, hero, level) || !ability.usable(energy)) {
                        unavailable();
                        return;
                    }
                    String prompt = ability.targetingPrompt();
                    if (prompt == null) ability.doAbility(hero, null);
                    else select(energy, new CellSelector.Listener() {
                        @Override public String prompt() { return prompt; }
                        @Override public void onSelect(Integer cell) {
                            if (ability.usable(energy)) ability.doAbility(hero, cell);
                            else unavailable();
                        }
                    });
                }, choice -> choice >= 0 && choice < abilities.size() && abilities.get(choice).targetingPrompt() != null)) unavailable();
    }

    public static void selectCombo(Combo combo, ComboSelection selection, Combo.ComboMove move,
                                   CellSelector.Listener listener) {
        select(combo, new CellSelector.Listener() {
            @Override public String prompt() { return listener.prompt(); }
            @Override public void onSelect(Integer cell) {
                if (!combo.canUseMove(move)) {
                    unavailable();
                    return;
                }
                Combo.ComboMove previous = selection.authorityComboMove();
                selection.authorityComboMove(move);
                try { listener.onSelect(cell); }
                finally { selection.authorityComboMove(previous); }
            }
        });
    }

    public static void selectPreparation(Preparation preparation, CellSelector.Listener listener) {
        Hero hero = Dungeon.hero;
        select(preparation, new CellSelector.Listener() {
            @Override public String prompt() { return listener.prompt(); }
            @Override public void onSelect(Integer cell) {
                if (!preparing(hero)) {
                    unavailable();
                    return;
                }
                Char enemy = Actor.findChar(cell);
                if (enemy == null || !enemy.isAlive() || enemy.invisible > 0 || enemy instanceof Hero) {
                    Authority.requirePresentation(Messages.get(Preparation.class, "no_target"));
                    return;
                }
                listener.onSelect(cell);
                // Solo queues the strike on the actor thread. Resolve it here without
                // letting Hero.act turn a failed blink (e.g. after a trap) into a walk.
                if (hero.curAction instanceof HeroAction.Attack && hero.isAlive()
                        && enemy.isAlive() && enemy.invisible == 0 && hero.canAttack(enemy)) hero.act();
            }
        });
    }

    /** Capture a native listener without keeping a scene selector alive. */
    private static void select(Buff buff, CellSelector.Listener nativeSelector) {
        Hero hero = Dungeon.hero;
        Level level = Dungeon.level;
        if (!RoomPrompts.cell(new CellSelector.Listener() {
            @Override public String prompt() { return nativeSelector.prompt(); }
            @Override public void onSelect(Integer cell) {
                if (cell == null) return;
                if (!valid(buff, hero, level) || cell < 0 || cell >= level.length()) {
                    unavailable();
                    return;
                }
                nativeSelector.onSelect(cell);
            }
        })) unavailable();
    }

    public static void unavailable() {
        Authority.requirePresentation("That action is no longer available");
    }
}
