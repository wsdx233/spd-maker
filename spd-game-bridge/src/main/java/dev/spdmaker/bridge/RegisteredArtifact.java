package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.item.ArtifactSpec;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Regeneration;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfEnergy;
import dev.spdmaker.api.ModRuntime;
import java.util.ArrayList;

/** Native artifact with a durable registered content ID. */
public class RegisteredArtifact extends Artifact implements ContentBundles.Content {
    private static final int FALLBACK = ItemSpriteSheet.SOMETHING;
    private final ItemContent content = new ItemContent("artifact");

    public RegisteredArtifact() { image = FALLBACK; }
    public RegisteredArtifact(String id) {
        this();
        content.bind(this, id, FALLBACK);
        configure();
    }

    private ArtifactSpec spec() { return content == null ? null : content.spec(ArtifactSpec.class); }
    @Override public String contentId() { return content.id(); }
    @Override public ModState state() { return content.state(); }
    @Override public boolean isSimilar(Item item) {
        return item instanceof RegisteredArtifact && java.util.Objects.equals(contentId(), ((RegisteredArtifact) item).contentId());
    }
    @Override public String name() { return content.name("Missing artifact"); }
    @Override public String desc() { return content.desc("This artifact's mod is not installed."); }
    @Override public int value() {
        ArtifactSpec s = spec();
        return s != null && s.price >= 0 ? s.price * quantity() : super.value();
    }
    @Override public int energyVal() {
        ArtifactSpec s = spec();
        return s != null && s.alchemyEnergy >= 0 ? s.alchemyEnergy * quantity() : super.energyVal();
    }
    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        content.store(this, bundle);
        ConsumableUse.Presentation.store(this, bundle);
        if (cooldown != 0) bundle.put(COOLDOWN, cooldown);
        if (MirrorBundles.capturing()) {
            bundle.put("spd_bridge.artifact_level_cap", levelCap);
            bundle.put("spd_bridge.artifact_charge_cap", chargeCap);
        }
    }
    @Override public void restoreFromBundle(Bundle bundle) {
        content.restore(this, bundle, FALLBACK);
        levelCap = Math.max(1, bundle.getInt("spd_bridge.artifact_level_cap"));
        chargeCap = Math.max(0, bundle.getInt("spd_bridge.artifact_charge_cap"));
        restoring = true;
        try { super.restoreFromBundle(bundle); }
        finally { restoring = false; }
        room = ConsumableUse.Presentation.restore(this, bundle);
        cooldown = Math.max(0, bundle.getInt(COOLDOWN));
        configure();
    }

    private static final String COOLDOWN = "spd_bridge.artifact_cooldown";
    private boolean restoring;
    private ConsumableUse.Presentation room;

    /** Unique drops are tracked for the active dungeon, not across runs or rooms. */
    public static boolean uniqueDrop(String id) {
        var spec = ModRuntime.itemSpec(id);
        ModDataComponent data = ModDataComponent.dungeon();
        return spec instanceof ArtifactSpec && (!((ArtifactSpec) spec).unique || data == null || !data.artifactGenerated(id));
    }

    public static void markGenerated(String id) {
        var spec = ModRuntime.itemSpec(id);
        ModDataComponent data = ModDataComponent.dungeon();
        if (spec instanceof ArtifactSpec && ((ArtifactSpec) spec).unique && data != null) data.markArtifactGenerated(id);
    }

    private void configure() {
        ArtifactSpec s = spec();
        if (s == null) { levelCap = Math.max(1, levelCap); return; }
        levelCap = s.levelCap;
        unique = s.unique;
        usesTargeting = s.activeAction != null && s.targeting == dev.spdmaker.api.world.Targeting.CELL;
        chargeCap = (int) Math.min(Integer.MAX_VALUE, (long) s.chargeCap + (long) s.chargeCapPerLvl * Math.max(0, level()));
        charge = Math.max(0, Math.min(charge, chargeCap));
        if (charge == chargeCap) partialCharge = 0;
    }

    @Override public Item level(int level) {
        ArtifactSpec s = spec();
        super.level(s == null ? level : Math.min(level, s.levelCap));
        configure();
        return this;
    }

    @Override public Item upgrade() {
        if (restoring) {
            super.upgrade();
            configure();
            return this;
        }
        ArtifactSpec s = spec();
        if (s == null || level() >= s.levelCap) return this;
        super.upgrade();
        configure();
        EquipmentActions.effect(this, content::context, Dungeon.hero, s.onUpgrade);
        return this;
    }

    @Override public boolean doEquip(Hero hero) {
        if (spec() == null || !super.doEquip(hero)) return false;
        ArtifactSpec s = spec();
        if (s != null) EquipmentActions.effect(this, content::context, hero, s.onEquip);
        return true;
    }

    @Override public void activate(Char ch) {
        if (spec() != null) super.activate(ch);
    }

    @Override protected ArtifactBuff passiveBuff() { return new Passive(); }

    private final class Passive extends ArtifactBuff {
        @Override public boolean act() {
            ArtifactSpec s = spec();
            if (s != null && target instanceof Hero && isEquipped((Hero) target)) {
                Hero hero = (Hero) target;
                if (cooldown > 0) { cooldown--; updateQuickslot(); }
                if (hero.buff(MagicImmune.class) == null) {
                    if (cursed) EquipmentActions.effect(RegisteredArtifact.this, content::context, hero, s.onCursedEffect);
                    else {
                        if (Regeneration.regenOn()) charge(hero, s.chargeRate + s.chargeRatePerLvl * level());
                        EquipmentActions.effect(RegisteredArtifact.this, content::context, hero, s.onPassiveTurn);
                    }
                }
            }
            spend(TICK);
            return true;
        }
    }

    @Override public boolean doUnequip(Hero hero, boolean collect, boolean single) {
        if (!super.doUnequip(hero, collect, single)) return false;
        ArtifactSpec s = spec();
        if (s != null) EquipmentActions.effect(this, content::context, hero, s.onUnequip);
        return true;
    }

    @Override public void charge(Hero hero, float amount) {
        if (spec() == null || cursed || hero == null || !isEquipped(hero) || hero.buff(MagicImmune.class) != null
                || !(amount > 0) || charge >= chargeCap) return;
        double total = partialCharge + amount * (double) RingOfEnergy.artifactChargeMultiplier(hero);
        int gained = (int) Math.min(chargeCap - charge, total);
        charge += gained;
        partialCharge = charge == chargeCap ? 0 : (float) (total - gained);
        if (gained != 0) updateQuickslot();
    }

    @Override public void onHeroGainExp(float percent, Hero hero) {
        ArtifactSpec s = spec();
        if (s != null) charge(hero, percent * s.chargeOnExp);
    }

    public void onKill(Hero hero) {
        ArtifactSpec s = spec();
        if (s != null) charge(hero, s.chargeOnKill);
    }

    private boolean ready(Hero hero, ArtifactSpec s) {
        return isEquipped(hero) && !cursed && cooldown == 0 && charge >= s.activeCost && hero.buff(MagicImmune.class) == null;
    }

    @Override public String defaultAction() {
        if (room != null) return room.defaultAction;
        ArtifactSpec s = spec();
        return s == null || s.onActivate == null ? super.defaultAction() : s.activeAction;
    }

    @Override public ArrayList<String> actions(Hero hero) {
        if (room != null) return room.actions();
        ArrayList<String> actions = super.actions(hero);
        ArtifactSpec s = spec();
        if (s == null) {
            if (!content.mirrored()) actions.remove(AC_EQUIP);
        } else {
            if (s.activeAction != null && s.onActivate != null && isEquipped(hero)) actions.add(s.activeAction);
            if (s.onAction != null) EquipmentActions.append(actions, s.customActions);
        }
        return actions;
    }

    @Override public String actionName(String action, Hero hero) {
        ArtifactSpec s = spec();
        if (room != null && room.actions().contains(action) && !EquipmentActions.nativeAction(action)) return action;
        if (s != null && (action.equals(s.activeAction) || EquipmentActions.contains(action, s.customActions))) return content.actionName(action);
        return super.actionName(action, hero);
    }

    @Override public void execute(Hero hero, String action) {
        if (ConsumableUse.forward(content, this, hero, action)) return;
        ArtifactSpec s = spec();
        if (s != null && action.equals(s.activeAction)) {
            if (s.onActivate == null || !ready(hero, s)) return;
            EquipmentActions.target(this, content::context, hero, action, s.targeting, s.itemFilter,
                    () -> ready(hero, s), (ctx, target) -> {
                        charge -= s.activeCost;
                        cooldown = s.cooldown;
                        updateQuickslot();
                        try {
                            s.onActivate.run(ctx, ctx.hero(), GameWorld.item(this), target);
                            HeroActions.item(hero, this, HeroActions.ItemUse.ARTIFACT);
                        }
                        finally { if (s.activeTime > 0) hero.spendAndNext(s.activeTime); }
                    });
            return;
        }
        if (s != null && EquipmentActions.execute(this, content::context, hero, action, s.customActions, s.onAction)) return;
        if (s != null || !AC_EQUIP.equals(action)) super.execute(hero, action);
    }

    @Override public String status() {
        ArtifactSpec s = spec();
        if (s != null) {
            String override = EquipmentActions.text(this, content::context, s.statusText, s.onStatusText);
            if (override != null) return override;
        }
        return super.status();
    }

    @Override public String info() {
        String base = super.info();
        ArtifactSpec s = spec();
        String extra = s == null ? null : EquipmentActions.text(this, content::context, s.descExtra, s.onDescExtra);
        return extra == null || extra.isEmpty() ? base : base + "\n\n" + extra;
    }

}
