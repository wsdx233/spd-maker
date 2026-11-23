package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.watabou.utils.Callback;

/** Maintains Wand$1's curse-identification order when room authority resolves an impact immediately. */
public final class WandImpact {
    private static final ThreadLocal<Wand> SELECTED = new ThreadLocal<>();

    private WandImpact() { }

    public static Wand bind(Wand wand) {
        Wand previous = SELECTED.get();
        if (wand == null) SELECTED.remove();
        else SELECTED.set(wand);
        return previous;
    }

    public static void finishMissile(Callback impact) {
        // Native beams and other synchronous effects run before the listener marks the curse known;
        // a native flying missile arrives after it. Neither needs to leave the mounted room scope.
        Wand wand = SELECTED.get();
        if (wand != null) wand.cursedKnown = true;
        impact.call();
    }
}
