package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.item.ArmorSpec;
import com.shatteredpixel.shatteredpixeldungeon.Challenges;
import java.util.ArrayList;

/** Native armor with a durable registered content ID. */
public class RegisteredArmor extends Armor implements ContentBundles.Content {
    private static final int FALLBACK = ItemSpriteSheet.SOMETHING;
    private final ItemContent content = new ItemContent("armor");
    private ConsumableUse.Presentation room;

    public RegisteredArmor() { super(1); image = FALLBACK; }
    public RegisteredArmor(String id) {
        this();
        content.bind(this, id, FALLBACK);
        configure(null);
    }

    private ArmorSpec spec() { return content == null ? null : content.spec(ArmorSpec.class); }
    @Override public String contentId() { return content.id(); }
    @Override public ModState state() { return content.state(); }
    @Override public boolean isSimilar(Item item) {
        return item instanceof RegisteredArmor && java.util.Objects.equals(contentId(), ((RegisteredArmor) item).contentId());
    }
    @Override public String name() { return content.name("Missing armor"); }
    @Override public String desc() { return content.desc("This armor's mod is not installed."); }
    @Override public int value() {
        ArmorSpec s = spec();
        return s != null && s.price >= 0 ? s.price * quantity() : super.value();
    }
    @Override public int energyVal() {
        ArmorSpec s = spec();
        return s != null && s.alchemyEnergy >= 0 ? s.alchemyEnergy * quantity() : super.energyVal();
    }
    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        content.store(this, bundle);
        ConsumableUse.Presentation.store(this, bundle);
        if (MirrorBundles.capturing()) bundle.put(ContentBundles.ROOM_TIER, tier);
    }
    @Override public void restoreFromBundle(Bundle bundle) {
        content.restore(this, bundle, FALLBACK);
        configure(bundle);
        super.restoreFromBundle(bundle);
        room = ConsumableUse.Presentation.restore(this, bundle);
    }

    private void configure(Bundle bundle) {
        ArmorSpec s = spec();
        tier = s == null ? (bundle != null && content.mirrored() ? Math.max(1, bundle.getInt(ContentBundles.ROOM_TIER)) : 1) : s.tier;
    }

    @Override public int DRMin(int level) {
        ArmorSpec s = spec();
        if (s == null || Dungeon.isChallenged(Challenges.NO_ARMOR) || (s.minDr < 0 && s.drPerLvl < 0)) return super.DRMin(level);
        return Math.max(0, Math.min(DRMax(level), (s.minDr < 0 ? 0 : s.minDr) + level * (s.drPerLvl < 0 ? 1 : s.drPerLvl)));
    }

    @Override public int DRMax(int level) {
        ArmorSpec s = spec();
        if (s == null || Dungeon.isChallenged(Challenges.NO_ARMOR) || (s.maxDr < 0 && s.drPerLvl < 0)) return super.DRMax(level);
        return Math.max(0, (s.maxDr < 0 ? 2 * tier : s.maxDr) + level * (s.drPerLvl < 0 ? tier : s.drPerLvl) + augment.defenseFactor(level));
    }

    @Override public int STRReq(int level) {
        ArmorSpec s = spec();
        return s == null || s.strReq < 0 ? super.STRReq(level) : Math.max(0, s.strReq + super.STRReq(level) - STRReq(tier, 0));
    }

    @Override public float evasionFactor(Char owner, float evasion) {
        float value = super.evasionFactor(owner, evasion);
        ArmorSpec s = spec();
        return s == null ? value : value * s.evasionFactor;
    }

    public float stealthFactor() { ArmorSpec s = spec(); return s == null ? 1 : s.stealthFactor; }

    @Override public int proc(Char attacker, Char defender, int damage) {
        int value = super.proc(attacker, defender, damage);
        ArmorSpec s = spec();
        return s == null ? value : EquipmentActions.damage(this, content::context, Dungeon.hero, attacker, defender, value, s.onDefenseProc);
    }

    public int onDamageTaken(Hero hero, Char attacker, int damage) {
        ArmorSpec s = spec();
        return s == null ? damage : EquipmentActions.damage(this, content::context, hero, attacker, hero, damage, s.onDamageTaken);
    }

    public void onTurn(Hero hero) {
        ArmorSpec s = spec();
        if (s != null) EquipmentActions.effect(this, content::context, hero, s.onTurn);
    }

    @Override public boolean doEquip(Hero hero) {
        if (spec() == null || !super.doEquip(hero)) return false;
        ArmorSpec s = spec();
        if (s != null) EquipmentActions.effect(this, content::context, hero, s.onEquip);
        return true;
    }

    @Override public boolean doUnequip(Hero hero, boolean collect, boolean single) {
        if (!super.doUnequip(hero, collect, single)) return false;
        ArmorSpec s = spec();
        if (s != null) EquipmentActions.effect(this, content::context, hero, s.onUnequip);
        return true;
    }

    @Override public ArrayList<String> actions(Hero hero) {
        if (room != null) return room.actions();
        ArrayList<String> actions = super.actions(hero);
        ArmorSpec s = spec();
        if (s != null && s.onAction != null) EquipmentActions.append(actions, s.customActions);
        if (s == null && !content.mirrored()) actions.remove(AC_EQUIP);
        return actions;
    }

    @Override public String actionName(String action, Hero hero) {
        ArmorSpec s = spec();
        if (room != null && room.actions().contains(action) && !EquipmentActions.nativeAction(action)) return action;
        return s != null && EquipmentActions.contains(action, s.customActions) ? content.actionName(action) : super.actionName(action, hero);
    }

    @Override public void execute(Hero hero, String action) {
        if (ConsumableUse.forward(content, this, hero, action)) return;
        ArmorSpec s = spec();
        if (s != null && EquipmentActions.execute(this, content::context, hero, action, s.customActions, s.onAction)) return;
        if (s != null || !AC_EQUIP.equals(action)) super.execute(hero, action);
    }

}
