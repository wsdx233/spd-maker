package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.item.WandSpec;
import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MagesStaff;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Visual;
import com.watabou.noosa.audio.Sample;
import com.watabou.noosa.particles.Emitter;
import com.watabou.utils.Callback;
import com.watabou.utils.Random;
import java.util.ArrayList;
import java.util.Locale;

/** Native wand with a durable registered content ID. */
public class RegisteredWand extends Wand implements ContentBundles.Content {
    private static final int FALLBACK = ItemSpriteSheet.WAND_MAGIC_MISSILE;
    private final ItemContent content = new ItemContent("wand");

    public RegisteredWand() { image = FALLBACK; }
    public RegisteredWand(String id) {
        this();
        content.bind(this, id, FALLBACK);
        updateLevel();
        curCharges = maxCharges;
    }

    private WandSpec spec() { return content == null ? null : content.spec(WandSpec.class); }
    @Override public String contentId() { return content.id(); }
    @Override public ModState state() { return content.state(); }
    @Override public boolean isSimilar(Item item) {
        return item instanceof RegisteredWand && java.util.Objects.equals(contentId(), ((RegisteredWand) item).contentId());
    }
    @Override public String name() { return content.name("Missing wand"); }
    @Override public String desc() { return content.desc("This wand's mod is not installed."); }
    @Override public int value() {
        WandSpec s = spec();
        return s != null && s.price >= 0 ? s.price * quantity() : super.value();
    }
    @Override public int energyVal() {
        WandSpec s = spec();
        return s != null && s.alchemyEnergy >= 0 ? s.alchemyEnergy * quantity() : super.energyVal();
    }
    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        content.store(this, bundle);
        if (MirrorBundles.capturing()) bundle.put("spd_bridge.wand_max_charges", maxCharges);
    }
    @Override public void restoreFromBundle(Bundle bundle) {
        content.restore(this, bundle, FALLBACK);
        super.restoreFromBundle(bundle);
        if (content.mirrored() && bundle.contains("spd_bridge.wand_max_charges")) {
            maxCharges = Math.max(1, bundle.getInt("spd_bridge.wand_max_charges"));
        }
    }

    @Override public int initialCharges() {
        WandSpec s = spec();
        return s == null ? super.initialCharges() : s.initialCharges;
    }

    @Override public void updateLevel() {
        WandSpec s = spec();
        if (s == null) { super.updateLevel(); return; }
        maxCharges = (int) Math.max(1, Math.min(s.maxCharges, (long) s.initialCharges + level()));
        curCharges = Math.min(curCharges, maxCharges);
    }

    @Override public int collisionProperties(int target) {
        WandSpec s = spec();
        if (s == null || cursed) return super.collisionProperties(target);
        switch (s.collisionFlags) {
            case PROJECTILE: return Ballistica.PROJECTILE;
            case STOP_TARGET: return Ballistica.STOP_TARGET;
            case STOP_SOLID: return Ballistica.STOP_SOLID;
            default: return Ballistica.MAGIC_BOLT;
        }
    }

    @Override public void onZap(Ballistica attack) {
        WandSpec s = spec();
        if (s == null) return;
        Char target = Actor.findChar(attack.collisionPos);
        if (target != null && target != curUser) wandProc(target, chargesPerCast());
        if (s.onZap != null) {
            EquipmentActions.cell(this, content::context, curUser, attack.collisionPos, s.onZap);
        } else if (target != null && target != curUser) {
            int scaled = buffedLvl() * s.perLvl;
            int min = Math.max(0, s.minDmg + scaled);
            int max = Math.max(min, s.maxDmg + scaled);
            if (max > 0) target.damage(Random.NormalIntRange(min, max), this);
        }
    }

    @Override public void onHit(MagesStaff staff, Char attacker, Char defender, int damage) {
        WandSpec s = spec();
        if (s != null && s.onBattlemageHit != null && attacker instanceof Hero) {
            Hero hero = (Hero) attacker;
            var ctx = content.context(hero);
            if (ctx != null) s.onBattlemageHit.run(ctx, ctx.hero(), GameWorld.actor(defender), damage, GameWorld.item(this));
        }
    }

    public void onCursedZap(Char caster, int cell) {
        WandSpec s = spec();
        if (s != null && cursed && caster instanceof Hero) {
            EquipmentActions.cell(this, content::context, (Hero) caster, cell, s.onCursedZap);
        }
    }

    private static int style(String name) {
        switch (name.toLowerCase(Locale.ROOT)) {
            case "force": return MagicMissile.FORCE;
            case "fire": return MagicMissile.FIRE;
            case "frost": return MagicMissile.FROST;
            case "corrosion": return MagicMissile.CORROSION;
            case "shadow": return MagicMissile.SHADOW;
            case "earth": return MagicMissile.EARTH;
            case "ward": return MagicMissile.WARD;
            default: return MagicMissile.MAGIC_MISSILE;
        }
    }

    @Override public void fx(Ballistica bolt, Callback callback) {
        WandSpec s = spec();
        if (s == null) { super.fx(bolt, callback); return; }
        int style = style(s.zapVfx);
        if (Authority.active()) {
            RoomAudio.capture(curUser, Assets.Sounds.ZAP, 1f, 1f, 1f, 0f);
            RoomEffects.wandMissile(curUser, bolt.sourcePos, bolt.collisionPos,
                    style == MagicMissile.FIRE ? MagicMissile.MAGIC_MISSILE : style);
            WandImpact.finishMissile(callback);
            return;
        }
        if (s.zapColor == 0xFFFFFF) {
            MagicMissile.boltFromChar(curUser.sprite.parent, style, curUser.sprite, bolt.collisionPos, callback);
        } else {
            TintedMissile missile = (TintedMissile) curUser.sprite.parent.recycle(TintedMissile.class);
            Char target = Actor.findChar(bolt.collisionPos);
            if (target != null && target.sprite != null) missile.reset(style, curUser.sprite.center(), target.sprite.destinationCenter(), callback);
            else missile.reset(style, curUser.sprite, bolt.collisionPos, callback);
            missile.tint(s.zapColor);
        }
        Sample.INSTANCE.play(Assets.Sounds.ZAP);
    }

    public static class TintedMissile extends MagicMissile {
        void tint(int color) {
            Emitter.Factory source = factory;
            factory = new Emitter.Factory() {
                @Override public void emit(Emitter emitter, int index, float x, float y) {
                    source.emit(emitter, index, x, y);
                    // The native factory owns particle lifetime and motion; tint the emitted visuals.
                    for (int i = 0; i < length; i++) {
                        Gizmo child = members.get(i);
                        if (child instanceof Visual && child.alive) ((Visual) child).hardlight(color);
                    }
                }
                @Override public boolean lightMode() { return source.lightMode(); }
            };
        }
    }

    @Override public void staffFx(MagesStaff.StaffParticle particle) {
        super.staffFx(particle);
        WandSpec s = spec();
        if (s != null) particle.color(s.zapColor);
    }

    @Override public ArrayList<String> actions(Hero hero) {
        ArrayList<String> actions = super.actions(hero);
        if (spec() == null && !content.mirrored()) actions.remove(AC_ZAP);
        return actions;
    }

    @Override public void execute(Hero hero, String action) {
        if (ConsumableUse.forward(content, this, hero, action)) return;
        if (spec() != null || !AC_ZAP.equals(action)) super.execute(hero, action);
    }

}
