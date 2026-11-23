package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfUpgrade;

import java.util.function.IntConsumer;

/** Routes the original WndUpgrade controls to a room-owned continuation. */
public interface NativeUpgradePrompt {
    /** Bind once before showing the window, on the render thread. Wire targets: 1 upgrade, 2 Back, 0 dismiss. */
    void roomUpgradeAnswer(IntConsumer answer);

    /** Button hook: true means vanilla must not handle the action, even after the answer was sent. */
    boolean roomUpgradeChoose(int target);

    /** Display-only stand-in for the one scroll the authority already detached on identification. */
    static ScrollOfUpgrade detachedScrollPreview(int sprite) {
        ScrollOfUpgrade scroll = new ScrollOfUpgrade();
        scroll.image = sprite;
        return scroll;
    }
}
