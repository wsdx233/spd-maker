package dev.spdmaker.bridge;

import com.watabou.utils.Bundle;
import dev.spdmaker.api.meta.ActiveSkillSpec;

/** Saved per hero and skill ID, including entries for temporarily absent mods and bindings. */
public final class ActiveSkillState {
    private static final String KEY = "spd_bridge.active_skills";
    private static final String MISSING = "missing";
    private static final String NEXT = "next";
    private Bundle skills;

    public interface Holder {
        ActiveSkillState spdBridge$activeSkillState();
    }

    public void restore(Bundle parent) {
        skills = parent.contains(KEY) ? parent.getBundle(KEY) : null;
        if (skills != null && skills.isNull()) skills = null;
    }

    public void store(Bundle parent) {
        if (skills != null && !MirrorBundles.capturing()) parent.put(KEY, skills);
    }

    Status status(String id, ActiveSkillSpec spec, float now) {
        if (spec.cooldown <= 0 || skills == null || !skills.contains(id)) return new Status(spec.charges, 0);
        Bundle value = skills.getBundle(id);
        if (value.isNull()) return new Status(spec.charges, 0);
        int missing = Math.min(spec.charges, value.getInt(MISSING));
        float next = value.getFloat(NEXT);
        if (missing <= 0 || !Float.isFinite(next)) return new Status(spec.charges, 0);
        if (now >= next) {
            int restored = Math.min(missing, 1 + (int) Math.min(missing, ((double) now - next) / spec.cooldown));
            missing -= restored;
            if (missing == 0) return new Status(spec.charges, 0);
            next += restored * spec.cooldown;
        }
        return new Status(spec.charges - missing, next);
    }

    boolean spend(String id, ActiveSkillSpec spec, float now) {
        Status status = status(id, spec, now);
        if (status.charges == 0) return false;
        if (spec.cooldown > 0) {
            Bundle value = new Bundle();
            value.put(MISSING, spec.charges - status.charges + 1);
            value.put(NEXT, status.charges == spec.charges ? now + spec.cooldown : status.next);
            if (skills == null) skills = new Bundle();
            skills.put(id, value);
        }
        return true;
    }

    static final class Status {
        final int charges;
        final float next;

        Status(int charges, float next) {
            this.charges = charges;
            this.next = next;
        }
    }
}
