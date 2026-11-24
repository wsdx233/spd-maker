package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MeleeWeapon;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.WeaponSpec;
import dev.spdmaker.api.world.ActionContext;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;

import java.util.ArrayList;

/** A durable melee weapon proxy keyed by a registered content ID. */
public class RegisteredWeapon extends MeleeWeapon implements ContentBundles.Content {
    private String id;
    private WeaponSpec spec;
    private boolean roomWeapon;
    private boolean restoring;
    private ConsumableUse.Presentation room;
    private String roomName, roomDescription;
    private Bundle unbound;
    private final ContentScriptState script = new ContentScriptState();

    public RegisteredWeapon() {
        tier = 1;
        image = ItemSpriteSheet.SOMETHING;
    }

    public RegisteredWeapon(String id) {
        bind(id);
    }

    @Override
    public String contentId() {
        return id;
    }

    @Override public dev.spdmaker.api.ModState state() { return script; }

    private void bind(String id) {
        this.id = id;
        spec = id == null ? null : ModRuntime.weapon(id);
        tier = spec == null ? 1 : spec.tier;
        image = spec == null || spec.imageId < ModRuntime.FIRST_MOD_IMAGE ? ItemSpriteSheet.SOMETHING : spec.imageId;
        var enhanced = enhanced();
        ACC = enhanced == null ? 1f : enhanced.accuracy;
        DLY = enhanced == null ? 1f : enhanced.delay;
        RCH = enhanced == null ? 1 : enhanced.reach;
    }

    @Override
    public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        ContentBundles.store(bundle, "weapon", id, unbound);
        if (MirrorBundles.capturing() && id != null) {
            ContentBundles.roomPresentation(bundle, name(), desc());
            bundle.put(ContentBundles.ROOM_TIER, tier);
            if (enhanced() != null) ConsumableUse.Presentation.store(this, bundle);
        }
        script.store(bundle);
    }

    @Override
    public void restoreFromBundle(Bundle bundle) {
        if (MirrorBundles.active() != null) {
            id = ContentBundles.readId(bundle);
            spec = null;
            unbound = null;
            roomWeapon = true;
            roomName = bundle.getString(ContentBundles.ROOM_NAME);
            roomDescription = bundle.getString(ContentBundles.ROOM_DESCRIPTION);
            tier = bundle.getInt(ContentBundles.ROOM_TIER);
            image = ItemSpriteSheet.SOMETHING;
            super.restoreFromBundle(bundle);
            room = bundle.contains("spd_bridge.item_actions") ? ConsumableUse.Presentation.restore(this, bundle) : null;
            return;
        }
        roomWeapon = false;
        room = null;
        roomName = roomDescription = null;
        bind(ContentBundles.readId(bundle));
        unbound = spec == null ? bundle : null;
        restoring = true;
        try { super.restoreFromBundle(bundle); }
        finally { restoring = false; }
        script.restore(bundle);
    }

    public boolean available() {
        return spec != null;
    }

    @Override
    public boolean isSimilar(Item other) {
        return other instanceof RegisteredWeapon && java.util.Objects.equals(id, ((RegisteredWeapon) other).id);
    }

    @Override
    public boolean collect(Bag container) {
        boolean collected = super.collect(container);
        if (collected && spec != null && isIdentified()) ModJournal.discover("weapon", id);
        return collected;
    }

    @Override
    public Item identify(boolean byHero) {
        super.identify(byHero);
        if (byHero && spec != null && Dungeon.hero != null && Dungeon.hero.isAlive()) ModJournal.discover("weapon", id);
        return this;
    }

    @Override
    public void activate(Char user) {
        if (spec != null) super.activate(user);
    }

    @Override
    public int proc(Char attacker, Char defender, int damage) {
        if (spec == null) return damage;
        int result = script.damage("weapon", id, super.proc(attacker, defender, damage));
        var enhanced = enhanced();
        return enhanced == null ? result : EquipmentActions.damage(this, this::context, Dungeon.hero,
                attacker, defender, result, enhanced.onProc);
    }

    @Override
    public int damageRoll(Char owner) {
        if (spec == null) return 0;
        int damage = super.damageRoll(owner);
        var enhanced = enhanced();
        if (enhanced != null && enhanced.onDamage != null) {
            ActionContext ctx = context(owner, Dungeon.hero);
            if (ctx != null) damage = enhanced.onDamage.apply(ctx, GameWorld.actor(owner), damage, GameWorld.item(this));
        }
        return damage;
    }

    @Override
    public boolean doEquip(Hero hero) {
        if (spec == null || !super.doEquip(hero)) return false;
        var enhanced = enhanced();
        if (enhanced != null) EquipmentActions.effect(this, this::context, hero, enhanced.onEquip);
        return true;
    }

    @Override
    public void execute(Hero hero, String action) {
        if (roomWeapon) {
            if (MirrorBundles.active() == null) NativePlay.useItem(this, hero, action);
            return;
        }
        var enhanced = enhanced();
        if (enhanced != null && EquipmentActions.execute(this, this::context, hero, action, enhanced.customActions, enhanced.onAction)) return;
        if (enhanced != null && AC_ABILITY.equals(action) && enhanced.duelistAbility == null && isEquipped(hero)) return;
        if (spec != null || (!AC_EQUIP.equals(action) && !AC_ABILITY.equals(action))) super.execute(hero, action);
    }

    @Override
    public ArrayList<String> actions(Hero hero) {
        if (room != null) return room.actions();
        ArrayList<String> actions = super.actions(hero);
        if (spec == null && !roomWeapon) {
            actions.remove(AC_EQUIP);
            actions.remove(AC_ABILITY);
        }
        var enhanced = enhanced();
        if (enhanced != null) {
            if (enhanced.duelistAbility == null && isEquipped(hero)) actions.remove(AC_ABILITY);
            if (enhanced.onAction != null) EquipmentActions.append(actions, enhanced.customActions);
        }
        return actions;
    }

    @Override
    public String name() {
        if (roomWeapon) return roomName;
        if (spec == null) return id == null ? "Missing weapon" : id;
        return ModRuntime.text(id + ".name", Messages.lang().code());
    }

    @Override
    public String desc() {
        if (roomWeapon) return roomDescription;
        if (spec == null) return "This weapon's mod is not installed.";
        return ModRuntime.text(id + ".desc", Messages.lang().code());
    }

    @Override public int value() {
        var s = enhanced();
        return s != null && s.price >= 0 ? s.price * quantity() : super.value();
    }

    @Override public int energyVal() {
        var s = enhanced();
        return s != null && s.alchemyEnergy >= 0 ? s.alchemyEnergy * quantity() : super.energyVal();
    }

    @Override public String defaultAction() {
        if (room != null) return room.defaultAction;
        var s = enhanced();
        if (s != null && s.duelistAbility == null && Dungeon.hero != null && isEquipped(Dungeon.hero)) return null;
        return super.defaultAction();
    }

    @Override public String actionName(String action, Hero hero) {
        var s = enhanced();
        if (room != null && room.actions().contains(action) && !EquipmentActions.nativeAction(action)) return action;
        if (s == null || !(AC_ABILITY.equals(action) || EquipmentActions.contains(action, s.customActions))) return super.actionName(action, hero);
        String key = id + ".action." + action.toLowerCase(java.util.Locale.ROOT);
        String label = ModRuntime.text(key, Messages.lang().code());
        return key.equals(label) ? action : label;
    }

    private dev.spdmaker.api.item.WeaponSpec enhanced() {
        if (id == null || roomWeapon || NativePlay.active() || MirrorBundles.active() != null) return null;
        var definition = ModRuntime.itemSpec(id);
        return definition instanceof dev.spdmaker.api.item.WeaponSpec ? (dev.spdmaker.api.item.WeaponSpec) definition : null;
    }

    private ActionContext context(Char actor, Hero hero) {
        if (enhanced() == null || Dungeon.level == null || (hero != null && hero != Dungeon.hero)) return null;
        return GameWorld.context(id.substring(0, id.indexOf(':')), actor, script);
    }

    @Override public int min(int level) {
        var s = enhanced();
        return s == null ? super.min(level) : Math.max(0, (s.minDmg < 0 ? super.min(0) : s.minDmg)
                + level * (s.minPerLvl < 0 ? super.min(1) - super.min(0) : s.minPerLvl));
    }

    @Override public int max(int level) {
        var s = enhanced();
        return s == null ? super.max(level) : Math.max(min(level), (s.maxDmg < 0 ? super.max(0) : s.maxDmg)
                + level * (s.maxPerLvl < 0 ? super.max(1) - super.max(0) : s.maxPerLvl));
    }

    @Override public int STRReq(int level) {
        var s = enhanced();
        return s == null || s.strReq < 0 ? super.STRReq(level) : Math.max(0, s.strReq + super.STRReq(level) - STRReq(tier, 0));
    }

    @Override public float accuracyFactor(Char owner, Char target) {
        float accuracy = super.accuracyFactor(owner, target);
        var s = enhanced();
        if (s != null && s.onAttackRoll != null) {
            ActionContext ctx = context(owner, Dungeon.hero);
            if (ctx != null) {
                float result = s.onAttackRoll.apply(ctx, GameWorld.actor(owner), GameWorld.actor(target), accuracy, GameWorld.item(this));
                if (Float.isFinite(result)) return Math.max(0f, result);
            }
        }
        return accuracy;
    }

    @Override public int defenseFactor(Char owner) {
        var s = enhanced();
        return s == null ? super.defenseFactor(owner) : s.defenseFactor;
    }

    public int onDefense(Hero hero, Char attacker, int damage) {
        var s = enhanced();
        return s == null ? damage : EquipmentActions.damage(this, this::context, hero, attacker, hero, damage, s.onDefense);
    }

    @Override public boolean doUnequip(Hero hero, boolean collect, boolean single) {
        if (!super.doUnequip(hero, collect, single)) return false;
        var s = enhanced();
        if (s != null) EquipmentActions.effect(this, this::context, hero, s.onUnequip);
        return true;
    }

    @Override public Item upgrade(boolean enchant) {
        Item item = super.upgrade(enchant);
        var s = enhanced();
        if (!restoring && s != null) EquipmentActions.effect(this, this::context, Dungeon.hero, s.onUpgrade);
        return item;
    }

    @Override public String targetingPrompt() {
        var s = enhanced();
        return s == null || s.duelistAbility == null ? super.targetingPrompt() : s.duelistAbility.prompt;
    }

    @Override protected int baseChargeUse(Hero hero, Char target) {
        var s = enhanced();
        return s == null || s.duelistAbility == null ? super.baseChargeUse(hero, target) : s.duelistAbility.charge;
    }

    @Override protected void duelistAbility(Hero hero, Integer cell) {
        var s = enhanced();
        if (s == null || s.duelistAbility == null || s.onDuelistAbility == null || cell == null
                || hero.heroClass != HeroClass.DUELIST || !isEquipped(hero) || !hero.isAlive()
                || Dungeon.level == null || cell < 0 || cell >= Dungeon.level.length() || STRReq() > hero.STR()) return;
        Charger charger = Buff.affect(hero, Charger.class);
        Char target = Actor.findChar(cell);
        if (charger.charges + charger.partialCharge < abilityChargeUse(hero, target)) return;
        beforeAbilityUsed(hero, target);
        try {
            EquipmentActions.cell(this, this::context, hero, cell, s.onDuelistAbility);
            if (target != null && !target.isAlive()) onAbilityKill(hero, target);
        } finally {
            afterAbilityUsed(hero);
        }
        if (s.duelistAbility.time > 0) hero.spendAndNext(s.duelistAbility.time);
    }
}
