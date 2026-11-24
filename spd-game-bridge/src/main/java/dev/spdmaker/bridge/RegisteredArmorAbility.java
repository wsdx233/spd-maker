package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Invisibility;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.ArmorAbility;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClassArmor;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.ui.QuickSlotButton;
import com.watabou.noosa.Image;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.hero.ArmorAbilitySpec;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.Targeting;

/** A class-armor ability that resolves its content ID on each use and survives disabled mods. */
public final class RegisteredArmorAbility extends ArmorAbility {
    private static final String ID = "spd_bridge.armor_ability_id";
    private static final Talent[] NO_NATIVE_TALENTS = new Talent[0];
    private String id;
    private final ContentScriptState state = new ContentScriptState();

    public RegisteredArmorAbility() { }
    public RegisteredArmorAbility(String id) { this.id = id; }
    public String id() { return id; }
    private ArmorAbilitySpec spec() { return ModRuntime.armorAbility(id); }

    @Override public String name() {
        return id == null ? "Armor ability" : HeroProgression.text(id, ".name", id);
    }

    @Override public String shortDesc() {
        return id == null ? name() : HeroProgression.text(id, ".short_desc", name());
    }

    @Override public String desc() {
        ArmorAbilitySpec spec = spec();
        if (spec == null) return name();
        return HeroProgression.text(id, ".desc", shortDesc()) + "\n\n"
                + Messages.get(ArmorAbility.class, "cost", Messages.decimalFormat("#.##", spec.chargeCost));
    }

    public Image artwork() {
        ArmorAbilitySpec spec = spec();
        return spec == null ? null : HeroProgression.icon(id, spec.icon);
    }

    @Override public String targetingPrompt() {
        ArmorAbilitySpec spec = spec();
        return spec != null && spec.targeting == Targeting.CELL
                ? HeroProgression.text(id, ".prompt", Messages.get(Item.class, "prompt")) : null;
    }

    @Override public int targetedPos(com.shatteredpixel.shatteredpixeldungeon.actors.Char user, int dst) { return dst; }

    @Override public float chargeUse(Hero hero) {
        ArmorAbilitySpec spec = spec();
        if (spec == null) return Float.POSITIVE_INFINITY;
        baseChargeUse = spec.chargeCost;
        return super.chargeUse(hero);
    }

    @Override public Talent[] talents() { return NO_NATIVE_TALENTS; }

    @Override public void use(ClassArmor armor, Hero hero) {
        if (useTargeting()) {
            GameWorld.world(namespace()).chooseCell(targetingPrompt(), target -> activate(armor, hero, target));
        } else activate(armor, hero, hero.pos);
    }

    private String namespace() { return HeroProgression.namespace(id); }

    @Override protected void activate(ClassArmor armor, Hero hero, Integer target) {
        ArmorAbilitySpec spec = spec();
        if (spec == null || target == null || Dungeon.level == null || Dungeon.hero != hero || !hero.isAlive()
                || hero.armorAbility != this || !armor.isEquipped(hero) || !Dungeon.level.insideMap(target)) return;
        float cost = chargeUse(hero);
        if (armor.charge < cost) return;
        armor.charge -= cost;
        Item.updateQuickslot();
        if (spec.targeting == Targeting.CELL) QuickSlotButton.target(Actor.findChar(target));
        Invisibility.dispel();
        ActionContext ctx = GameWorld.context(namespace(), hero, state);
        hero.spend(Actor.TICK);
        hero.busy();
        ConsumableUse.run(() -> spec.onActivate.run(ctx, ctx.hero(), target));
        hero.sprite.operate(hero.pos);
    }

    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        if (id != null) bundle.put(ID, id);
        state.store(bundle);
    }

    @Override public void restoreFromBundle(Bundle bundle) {
        super.restoreFromBundle(bundle);
        String saved = bundle.getString(ID);
        id = saved != null && Names.isQualifiedId(saved) ? saved : null;
        state.restore(bundle);
    }
}
