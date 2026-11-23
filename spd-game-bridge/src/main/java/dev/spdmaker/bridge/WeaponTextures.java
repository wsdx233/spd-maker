package dev.spdmaker.bridge;

import com.watabou.gltextures.SmartTexture;
import com.watabou.gltextures.TextureCache;

public final class WeaponTextures {
    private WeaponTextures() {}

    public static SmartTexture get(String resource) {
        return TextureCache.get(resource);
    }
}
