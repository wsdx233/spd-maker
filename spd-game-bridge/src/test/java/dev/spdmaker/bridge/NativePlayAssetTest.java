package dev.spdmaker.bridge;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class NativePlayAssetTest {
    @Test public void acceptsOnlyOwnerQualifiedPngPaths() {
        assertTrue(NativePlay.isAssetPath("room_mod:tiles/stone.png"));
        assertTrue(NativePlay.isAssetPath("room-mod:icon.png"));
        for (String invalid : new String[]{null, "item.png", "owner:item", "owner:/tiles.png", "owner:../tiles.png",
                "owner:tiles//stone.png", "owner:tiles\\stone.png", "owner:other:tiles.png", "Owner:icon.png",
                "owner:" + "a".repeat(237) + ".png"}) {
            assertFalse(invalid, NativePlay.isAssetPath(invalid));
        }
    }

    @Test public void inactiveRoomDoesNotResolveArtFromLocalResources() {
        assertNull(NativePlay.assetTexture("room_mod:tiles/stone.png"));
    }
}
