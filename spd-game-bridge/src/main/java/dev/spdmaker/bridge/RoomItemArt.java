package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite.Glowing;

/** Render-only cue art, with no registered item definition or script bindings. */
public final class RoomItemArt extends Item {
    private final String textureId;
    private final Glowing glow;

    public RoomItemArt(RoomEffects.Event event) {
        image = event.value;
        textureId = event.itemId();
        glow = event.kind == RoomEffects.Kind.PROJECTILE && event.second > 0
                ? new Glowing((int) event.first, event.second) : null;
    }

    public String textureId() { return textureId; }

    @Override public Glowing glowing() { return glow; }
}
