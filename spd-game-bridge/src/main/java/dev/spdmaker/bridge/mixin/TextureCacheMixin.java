package dev.spdmaker.bridge.mixin;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.watabou.gltextures.SmartTexture;
import com.watabou.gltextures.TextureCache;
import dev.spdmaker.bridge.AssetTextures;
import dev.spdmaker.bridge.MirrorMapArt;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.IOException;
import java.util.HashMap;

@Mixin(value = TextureCache.class, remap = false)
abstract class TextureCacheMixin {
    @Shadow private static HashMap<Object, SmartTexture> all;

    @Inject(method = "get(Ljava/lang/Object;)Lcom/watabou/gltextures/SmartTexture;", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$getModPng(Object src, CallbackInfoReturnable<SmartTexture> cir) {
        if (!(src instanceof String)) return;
        String path = (String) src;
        if (path.startsWith(MirrorMapArt.TEXTURE_PREFIX)) {
            cir.setReturnValue(NativePlay.assetTexture(path.substring(MirrorMapArt.TEXTURE_PREFIX.length())));
            return;
        }
        if (path.indexOf(':') <= 0 || !path.endsWith(".png")) return;

        // TextureCache.get holds the cache lock. Keep the String key for live VFS refresh.
        SmartTexture texture = all.get(path);
        if (texture == null) {
            Pixmap bitmap = TextureCache.getBitmap(path);
            // Vanilla reports failures in getBitmap; callers select their own placeholder.
            if (bitmap != null) {
                texture = new SmartTexture(bitmap);
                all.put(path, texture);
            }
        }
        cir.setReturnValue(texture);
    }

    @Redirect(method = "getBitmap(Ljava/lang/Object;)Lcom/badlogic/gdx/graphics/Pixmap;", at = @At(value = "NEW",
            target = "(Lcom/badlogic/gdx/files/FileHandle;)Lcom/badlogic/gdx/graphics/Pixmap;"))
    private static Pixmap spdBridge$bitmap(FileHandle vanilla, Object src) throws IOException {
        return AssetTextures.bitmap((String) src, vanilla, all);
    }
}
