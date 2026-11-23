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

import java.util.ArrayList;

/** A durable melee weapon proxy keyed by a registered content ID. */
public class RegisteredWeapon extends MeleeWeapon implements ContentBundles.Content {
    private String id;
    private WeaponSpec spec;
    private boolean roomWeapon;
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

    private void bind(String id) {
        this.id = id;
        spec = id == null ? null : ModRuntime.weapon(id);
        tier = spec == null ? 1 : spec.tier;
        image = spec == null ? ItemSpriteSheet.SOMETHING : spec.imageId;
    }

    @Override
    public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        ContentBundles.store(bundle, "weapon", id, unbound);
        if (MirrorBundles.capturing() && id != null) {
            ContentBundles.roomPresentation(bundle, name(), desc());
            bundle.put(ContentBundles.ROOM_TIER, tier);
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
            return;
        }
        roomWeapon = false;
        roomName = roomDescription = null;
        bind(ContentBundles.readId(bundle));
        unbound = spec == null ? bundle : null;
        super.restoreFromBundle(bundle);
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
        return spec == null ? damage : script.damage("weapon", id, super.proc(attacker, defender, damage));
    }

    @Override
    public int damageRoll(Char owner) {
        return spec == null ? 0 : super.damageRoll(owner);
    }

    @Override
    public boolean doEquip(Hero hero) {
        return spec != null && super.doEquip(hero);
    }

    @Override
    public void execute(Hero hero, String action) {
        if (roomWeapon && NativePlay.useItem(this, hero, action)) return;
        if (spec != null || (!AC_EQUIP.equals(action) && !AC_ABILITY.equals(action))) super.execute(hero, action);
    }

    @Override
    public ArrayList<String> actions(Hero hero) {
        ArrayList<String> actions = super.actions(hero);
        if (spec == null && !roomWeapon) {
            actions.remove(AC_EQUIP);
            actions.remove(AC_ABILITY);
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
}
