package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.sprites.RatSprite;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import dev.spdmaker.api.MobSpec;
import dev.spdmaker.api.ModRuntime;

/** Shared enemy proxy. Unavailable definitions leave a non-attacking monster in place. */
public final class RegisteredMob extends Mob implements ContentBundles.Content {
    private String id;
    private MobSpec spec;
    private String roomName, roomDescription;
    private Bundle unbound;
    private final ContentScriptState script = new ContentScriptState();

    public RegisteredMob() {
        spriteClass = RatSprite.class;
        HT = HP = 1;
        EXP = 0;
    }

    public RegisteredMob(MobSpec spec) {
        this();
        id = spec.id;
        bind(spec);
        HT = HP = spec.health;
    }

    private void bind(MobSpec spec) {
        this.spec = spec;
        defenseSkill = spec == null ? 0 : spec.defense;
        EXP = spec == null ? 0 : 1;
    }

    @Override public String contentId() { return id; }
    @Override public int attackSkill(Char target) { return spec == null ? 0 : spec.accuracy; }
    @Override public int damageRoll() {
        return spec == null ? 0 : script.damage("mob", id, Random.NormalIntRange(spec.minDamage, spec.maxDamage));
    }
    @Override public String name() {
        if (roomName != null) return roomName;
        return id == null ? "Missing monster" : ModRuntime.text(id + ".name", Messages.lang().code());
    }
    @Override public String description() {
        if (roomDescription != null) return roomDescription;
        return spec == null ? "This monster's mod is not installed." : ModRuntime.text(id + ".desc", Messages.lang().code());
    }

    @Override
    protected boolean act() {
        if (spec != null) return super.act();
        spend(Actor.TICK);
        return true;
    }

    @Override
    public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        ContentBundles.store(bundle, "mob", id, unbound);
        if (MirrorBundles.capturing() && id != null) ContentBundles.roomPresentation(bundle, name(), description());
        script.store(bundle);
    }

    @Override
    public void restoreFromBundle(Bundle bundle) {
        id = ContentBundles.readId(bundle);
        if (MirrorBundles.active() != null) {
            bind(null);
            unbound = null;
            roomName = bundle.getString(ContentBundles.ROOM_NAME);
            roomDescription = bundle.getString(ContentBundles.ROOM_DESCRIPTION);
            super.restoreFromBundle(bundle);
            return;
        }
        roomName = roomDescription = null;
        bind(id == null ? null : ModRuntime.mob(id));
        unbound = spec == null ? bundle : null;
        super.restoreFromBundle(bundle);
        script.restore(bundle);
    }
}
