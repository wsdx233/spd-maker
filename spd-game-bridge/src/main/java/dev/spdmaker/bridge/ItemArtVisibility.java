package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.items.Item;

/** Hides registered textures on unidentified items without changing their saved or network identity. */
public interface ItemArtVisibility {
    boolean showRegisteredArt();
}
