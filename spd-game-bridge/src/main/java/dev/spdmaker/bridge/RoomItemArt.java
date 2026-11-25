package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite.Glowing;
import com.watabou.utils.Callback;
import com.watabou.utils.RectF;

/** Render-only cue art, with no registered item definition or script bindings. */
public final class RoomItemArt extends Item {
    private final String textureId;
    private final Glowing glow;

    public RoomItemArt(RoomEffects.Event event) {
        this(event.value, event.itemId(), (int) event.first, event.second);
    }

    public RoomItemArt(RoomEffects.ItemAppearance appearance) {
        this(appearance.image, appearance.id, appearance.color, appearance.period);
    }

    private RoomItemArt(int frame, String id, int color, float period) {
        image = frame;
        textureId = id;
        glow = period > 0 ? new Glowing(color, period) : null;
    }

    public String textureId() { return textureId; }

    @Override public Glowing glowing() { return glow; }

    public interface SpritePresentation {
        void spdBridge$roomDiscarded();
        void spdBridge$roomDrop(int from, Callback landed);
        void spdBridge$roomSuppressHeap(boolean suppress);
        boolean spdBridge$roomMatchesArt(ItemSprite other);
        boolean spdBridge$roomMatchesFrame(RectF other, Glowing glow);
    }
}
