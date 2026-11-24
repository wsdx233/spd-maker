package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.item.RingSpec;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import java.util.ArrayList;

/** Native ring with a durable registered content ID. */
public class RegisteredRing extends Ring implements ContentBundles.Content {
    private static final int FALLBACK = ItemSpriteSheet.RING_HOLDER;
    private final ItemContent content = new ItemContent("ring");

    public RegisteredRing() { image = FALLBACK; }
    public RegisteredRing(String id) {
        this();
        content.bind(this, id, FALLBACK);
        RingSpec s = spec();
        if (s != null && s.identifiedByDefault) levelKnown = cursedKnown = true;
    }

    private RingSpec spec() { return content == null ? null : content.spec(RingSpec.class); }
    @Override public String contentId() { return content.id(); }
    @Override public ModState state() { return content.state(); }
    @Override public boolean isSimilar(Item item) {
        return item instanceof RegisteredRing && java.util.Objects.equals(contentId(), ((RegisteredRing) item).contentId());
    }
    @Override public int image() { return spec() != null && !isKnown() ? FALLBACK : super.image(); }
    @Override public String name() { return spec() != null && !isKnown() ? super.name() : content.name("Missing ring"); }
    @Override public String desc() {
        return spec() != null && !isKnown() ? com.shatteredpixel.shatteredpixeldungeon.messages.Messages.get(Ring.class, "unknown_desc")
                : content.desc("This ring's mod is not installed.");
    }
    @Override public int value() {
        RingSpec s = spec();
        return s != null && s.price >= 0 ? s.price * quantity() : super.value();
    }
    @Override public int energyVal() {
        RingSpec s = spec();
        return s != null && s.alchemyEnergy >= 0 ? s.alchemyEnergy * quantity() : super.energyVal();
    }
    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        content.store(this, bundle);
        if (MirrorBundles.capturing()) {
            bundle.put(IDENTIFIED, isKnown());
        }
    }
    @Override public void restoreFromBundle(Bundle bundle) {
        content.restore(this, bundle, FALLBACK);
        super.restoreFromBundle(bundle);
        displayKnown = bundle.getBoolean(IDENTIFIED);
    }

    private static final String IDENTIFIED = "spd_bridge.ring_known";
    private boolean displayKnown;

    @Override public boolean isKnown() {
        RingSpec s = spec();
        return anonymous || (content != null && content.mirrored() ? displayKnown
                : s != null && ModIdentification.known(contentId(), s.identifiedByDefault));
    }

    @Override public void setKnown() {
        if (!anonymous && contentId() != null && !content.mirrored()) ModIdentification.identify(contentId());
    }

    @Override public boolean isIdentified() {
        return content != null && content.mirrored() ? displayKnown && levelKnown && cursedKnown : super.isIdentified();
    }

    @Override public void reset() {
        super.reset();
        if (content != null && contentId() != null && !content.mirrored()) content.bind(this, contentId(), FALLBACK);
    }

    @Override protected RingBuff buff() { return new Passive(); }

    private final class Passive extends RingBuff {
        @Override public boolean act() {
            RingSpec s = spec();
            if (s != null && target instanceof Hero && target.buff(MagicImmune.class) == null && isEquipped((Hero) target)) {
                EquipmentActions.effect(RegisteredRing.this, content::context, (Hero) target, s.onPassiveTurn);
            }
            return super.act();
        }
    }

    @Override public boolean doEquip(Hero hero) {
        if (spec() == null || !super.doEquip(hero)) return false;
        RingSpec s = spec();
        if (s != null) {
            if (s.statModifiers.containsKey(RingSpec.Stat.MAX_HEALTH)) hero.updateHT(false);
            EquipmentActions.effect(this, content::context, hero, s.onEquip);
        }
        return true;
    }

    @Override public boolean doUnequip(Hero hero, boolean collect, boolean single) {
        if (!super.doUnequip(hero, collect, single)) return false;
        RingSpec s = spec();
        if (s != null) {
            if (s.statModifiers.containsKey(RingSpec.Stat.MAX_HEALTH)) hero.updateHT(false);
            EquipmentActions.effect(this, content::context, hero, s.onUnequip);
        }
        return true;
    }

    @Override public Item upgrade() {
        Item item = super.upgrade();
        Hero hero = Dungeon.hero;
        RingSpec s = spec();
        if (s != null && hero != null && isEquipped(hero) && s.statModifiers.containsKey(RingSpec.Stat.MAX_HEALTH)) hero.updateHT(false);
        return item;
    }

    @Override protected String statsInfo() {
        RingSpec s = spec();
        if (s == null || s.statModifiers.isEmpty() || !isKnown()) return "";
        StringBuilder lines = new StringBuilder();
        for (RingSpec.Stat stat : RingSpec.Stat.values()) {
            if (!s.statModifiers.containsKey(stat)) continue;
            if (lines.length() > 0) lines.append('\n');
            lines.append(stat.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ')).append(": ");
            float value = s.statModifiers.get(stat) * (isIdentified() && Dungeon.hero != null ? soloBuffedBonus() : 1);
            boolean flat = stat == RingSpec.Stat.STRENGTH || stat == RingSpec.Stat.MELEE_DAMAGE || stat == RingSpec.Stat.MISSILE_LEVEL;
            lines.append(com.shatteredpixel.shatteredpixeldungeon.messages.Messages.decimalFormat("+#.##;-#.##", flat ? value : value * 100));
            if (!flat) lines.append('%');
        }
        return lines.toString();
    }

    float modifier(RingSpec.Stat stat, boolean buffed) {
        RingSpec s = spec();
        if (s == null) return 0;
        Float value = s.statModifiers.get(stat);
        if (value == null) return 0;
        return value * (buffed && Dungeon.hero != null ? soloBuffedBonus() : soloBonus());
    }

    int meleeDamage(Hero hero, Char enemy, int damage) {
        RingSpec s = spec();
        return s == null ? damage : EquipmentActions.damage(this, content::context, hero, hero, enemy, damage, s.onMeleeDamage);
    }

    int damageTaken(Hero hero, Char source, int damage) {
        RingSpec s = spec();
        return s == null ? damage : EquipmentActions.damage(this, content::context, hero, source, hero, damage, s.onDamageTaken);
    }

    @Override public ArrayList<String> actions(Hero hero) {
        ArrayList<String> actions = super.actions(hero);
        if (spec() == null && !content.mirrored()) actions.remove(AC_EQUIP);
        return actions;
    }

    @Override public void execute(Hero hero, String action) {
        if (ConsumableUse.forward(content, this, hero, action)) return;
        if (spec() != null || !AC_EQUIP.equals(action)) super.execute(hero, action);
    }

}
