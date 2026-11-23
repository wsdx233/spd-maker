package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.FlavourBuff;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.BuffSpec;
import dev.spdmaker.api.ModRuntime;

/** Timed registered effect. A missing definition contributes no protection and expires normally. */
public final class RegisteredBuff extends FlavourBuff implements ContentBundles.Content {
    private String id;
    private BuffSpec spec;
    private String roomName, roomDescription;
    private boolean roomVisible;
    private Bundle unbound;
    private final ContentScriptState script = new ContentScriptState();

    public static boolean apply(Char actor, String id) {
        BuffSpec spec = ModRuntime.buff(id);
        if (spec == null) return false;
        for (RegisteredBuff buff : actor.buffs(RegisteredBuff.class)) {
            if (id.equals(buff.id)) {
                buff.postpone(spec.duration);
                return true;
            }
        }
        RegisteredBuff buff = new RegisteredBuff();
        buff.id = id;
        buff.spec = spec;
        buff.type = buffType.POSITIVE;
        if (!buff.attachTo(actor)) return false;
        buff.spend(spec.duration);
        return true;
    }

    int protect(int damage) {
        return spec == null || damage <= 0 ? damage
                : script.damage("buff", id, Math.max(0, damage - spec.meleeProtection));
    }

    @Override public String contentId() { return id; }
    @Override public int icon() { return spec != null || roomVisible ? BuffIndicator.ARMOR : BuffIndicator.NONE; }
    @Override public String name() {
        if (roomName != null) return roomName;
        return id == null ? "Missing effect" : ModRuntime.text(id + ".name", Messages.lang().code());
    }
    @Override public String desc() {
        if (roomDescription != null) return roomDescription;
        return spec == null ? "This effect's mod is not installed." : ModRuntime.text(id + ".desc", Messages.lang().code());
    }

    @Override
    public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        ContentBundles.store(bundle, "buff", id, unbound);
        if (MirrorBundles.capturing() && id != null) {
            ContentBundles.roomPresentation(bundle, name(), desc());
            bundle.put(ContentBundles.ROOM_BUFF_VISIBLE, icon() != BuffIndicator.NONE);
        }
        script.store(bundle);
    }

    @Override
    public void restoreFromBundle(Bundle bundle) {
        id = ContentBundles.readId(bundle);
        if (MirrorBundles.active() != null) {
            spec = null;
            unbound = null;
            roomName = bundle.getString(ContentBundles.ROOM_NAME);
            roomDescription = bundle.getString(ContentBundles.ROOM_DESCRIPTION);
            roomVisible = bundle.getBoolean(ContentBundles.ROOM_BUFF_VISIBLE);
            if (roomVisible) type = buffType.POSITIVE;
            super.restoreFromBundle(bundle);
            return;
        }
        roomName = roomDescription = null;
        roomVisible = false;
        spec = id == null ? null : ModRuntime.buff(id);
        unbound = spec == null ? bundle : null;
        if (spec != null) type = buffType.POSITIVE;
        super.restoreFromBundle(bundle);
        script.restore(bundle);
    }
}
