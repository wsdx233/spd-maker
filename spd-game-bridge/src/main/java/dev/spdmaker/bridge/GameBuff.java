package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Burning;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Corrosion;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.FlavourBuff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Poison;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.world.BuffHandle;

final class GameBuff implements BuffHandle {
    private final GameWorld world;
    private final Buff buff;

    GameBuff(GameWorld world, Buff buff) { this.world = world; this.buff = buff; }

    private Buff buff() { world.check(); return buff; }
    @Override public String contentId() { return GameWorld.id(buff()); }
    @Override public float duration() {
        Buff buff = buff();
        if (buff instanceof RegisteredBuff) return ((RegisteredBuff) buff).duration();
        if (buff instanceof FlavourBuff) return Math.max(0, buff.cooldown());
        if (buff instanceof Burning || buff instanceof Poison || buff instanceof Corrosion) {
            // These native effects serialize their duration independently of the actor clock.
            Bundle data = new Bundle();
            buff.storeInBundle(data);
            return Math.max(0, data.getFloat("left"));
        }
        return Float.POSITIVE_INFINITY;
    }
    @Override public boolean setDuration(float duration) {
        Buff buff = buff();
        GameWorld.nonnegative(duration, "Duration");
        if (buff.target == null || !buff.target.buffs().contains(buff)) return false;
        if (buff instanceof RegisteredBuff) return ((RegisteredBuff) buff).duration(duration);
        if (buff instanceof FlavourBuff) buff.fixTime(buff.cooldown() - duration);
        else if (buff instanceof Burning) ((Burning) buff).extend(duration - duration());
        else if (buff instanceof Poison) ((Poison) buff).extend(duration - duration());
        else if (buff instanceof Corrosion) ((Corrosion) buff).extend(duration - duration());
        else return false;
        return true;
    }
    @Override public boolean postpone(float duration) {
        GameWorld.nonnegative(duration, "Duration");
        float current = duration();
        return Float.isFinite(current) && setDuration(Math.max(current, duration));
    }
    @Override public int stacks() { return buff() instanceof RegisteredBuff ? ((RegisteredBuff) buff).worldStacks() : 1; }
    @Override public boolean setStacks(int stacks) {
        Buff buff = buff();
        if (stacks < 1) throw new IllegalArgumentException("Buff stacks must be positive");
        if (!(buff instanceof RegisteredBuff) || !((RegisteredBuff) buff).attached()) return false;
        ((RegisteredBuff) buff).worldStacks(stacks);
        return true;
    }
    @Override public void detach() {
        Buff buff = buff();
        if (buff.target != null && buff.target.buffs().contains(buff)) buff.detach();
    }
    @Override public ModState state() { return world.state(buff()); }
}
