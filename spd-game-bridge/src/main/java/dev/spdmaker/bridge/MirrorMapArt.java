package dev.spdmaker.bridge;

import com.watabou.gltextures.SmartTexture;
import com.watabou.gltextures.TextureCache;
import dev.spdmaker.api.Names;

/** Passive texture references. A room reference never goes through the local VFS. */
public final class MirrorMapArt {
    public static final String TILES = "spd_bridge.room_tiles";
    public static final String WATER = "spd_bridge.room_water";
    public static final String THEME = "spd_bridge.room_theme";
    public static final String FEATURE = "spd_bridge.room_feature";
    public static final String FRAME = "spd_bridge.room_frame";
    public static final String SHAPE = "spd_bridge.room_shape";
    public static final String TEXTURE_PREFIX = "@room-map:";

    private MirrorMapArt() { }

    public static String reference(String owner, String path) {
        if (path == null || !Names.isQualifiedId(owner)) return null;
        String key = owner.substring(0, owner.indexOf(':') + 1) + path;
        return validReference(key, owner) ? key : null;
    }

    public static boolean validReference(String key, String owner) {
        if (!NativePlay.isAssetPath(key)) return false;
        int separator = key.indexOf(':');
        return owner == null || separator == owner.indexOf(':') && key.regionMatches(0, owner, 0, separator);
    }

    static String textureKey(String reference, String fallback, boolean atlas) {
        if (reference == null) return fallback;
        SmartTexture texture = NativePlay.assetTexture(reference);
        if (texture == null) return fallback;
        if (atlas) {
            SmartTexture vanilla = TextureCache.get(fallback);
            if (texture.width != vanilla.width || texture.height != vanilla.height) return fallback;
        }
        return TEXTURE_PREFIX + reference;
    }
}
