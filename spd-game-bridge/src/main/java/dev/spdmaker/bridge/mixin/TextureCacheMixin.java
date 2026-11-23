package dev.spdmaker.bridge.mixin;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.watabou.gltextures.SmartTexture;
import com.watabou.gltextures.TextureCache;
import dev.spdmaker.bridge.AssetTextures;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.io.IOException;
import java.util.HashMap;

@Mixin(value = TextureCache.class, remap = false)
abstract class TextureCacheMixin {
    @Shadow private static HashMap<Object, SmartTexture> all;

    @Redirect(method = "getBitmap(Ljava/lang/Object;)Lcom/badlogic/gdx/graphics/Pixmap;", at = @At(value = "NEW",
            target = "(Lcom/badlogic/gdx/files/FileHandle;)Lcom/badlogic/gdx/graphics/Pixmap;"))
    private static Pixmap spdBridge$bitmap(FileHandle vanilla, Object src) throws IOException {
        return AssetTextures.bitmap((String) src, vanilla, all);
    }
}
