package dev.spdmaker.bridge;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.utils.StreamUtils;
import com.watabou.gltextures.SmartTexture;
import com.watabou.gltextures.TextureCache;
import com.watabou.noosa.Game;
import dev.spdmaker.api.Vfs;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

/** PNG decoding and explicit refresh for textures owned by Noosa's cache. */
public final class AssetTextures {
    // Only accessed while synchronized on TextureCache.class, just like TextureCache.all.
    private static Map<Object, SmartTexture> live;
    private static final java.util.Set<String> modKeys = new java.util.HashSet<>();

    private AssetTextures() { }

    public static Pixmap bitmap(String path, FileHandle vanilla, Map<Object, SmartTexture> cache) throws IOException {
        Vfs.Resource resource = png(path);
        if (resource == null) return new Pixmap(vanilla);
        Pixmap result = decode(resource);
        synchronized (TextureCache.class) {
            live = cache;
            modKeys.add(path);
        }
        return result;
    }

    /** Queues a reread of live mod PNGs on the render thread. Bad or resized images leave the old texture in place. */
    public static void refresh() {
        Application app = Gdx.app;
        if (app == null) throw new IllegalStateException("No GDX application");
        app.postRunnable(AssetTextures::refreshLive);
    }

    /** Called after the old menu was destroyed; the new scene will rebuild UVs. */
    static void invalidateModTextures() {
        synchronized (TextureCache.class) {
            if (live == null) return;
            java.util.Iterator<Object> keys = live.keySet().iterator();
            java.util.List<Object> invalidate = new java.util.ArrayList<>();
            while (keys.hasNext()) {
                Object key = keys.next();
                if (!(key instanceof String)) continue;
                try {
                    if (modKeys.contains(key) || png((String) key) != null) invalidate.add(key);
                } catch (IOException missing) {
                    if (((String) key).indexOf(':') >= 0) invalidate.add(key);
                }
            }
            invalidate.forEach(TextureCache::remove);
            modKeys.clear();
        }
    }

    static void refreshLive() {
        synchronized (TextureCache.class) {
            if (live == null) return;
            for (Map.Entry<Object, SmartTexture> entry : live.entrySet()) {
                if (!(entry.getKey() instanceof String)) continue;
                String path = (String) entry.getKey();
                SmartTexture texture = entry.getValue();
                try {
                    Vfs.Resource resource = png(path);
                    if (resource != null && texture.bitmap != null) replace(texture, resource);
                } catch (IOException | RuntimeException e) {
                    Game.reportException(new IllegalStateException("Cannot refresh " + path, e));
                }
            }
        }
    }

    private static void replace(SmartTexture texture, Vfs.Resource resource) throws IOException {
        Pixmap previous = texture.bitmap;
        Pixmap next = decode(resource);
        try {
            if (next.getWidth() != texture.width || next.getHeight() != texture.height) {
                throw new IOException("Texture dimensions changed: " + resource.id());
            }
            if (texture.id == -1) {
                // Not bound yet. The first generate() will upload the new pixels.
                texture.bitmap = next;
            } else {
                boolean premultiplied = texture.premultiplied;
                texture.bitmap(next); // Upload into the existing GL name; keeps filtering, wrapping, and UVs.
                texture.premultiplied = premultiplied;
            }
        } finally {
            if (texture.bitmap == next) previous.dispose();
            else next.dispose();
        }
    }

    private static Vfs.Resource png(String path) throws IOException {
        if (path.endsWith(".png")) return Vfs.resolve(path);
        if (path.indexOf(':') >= 0) throw new IOException("Mod texture must be a PNG: " + path);
        return null;
    }

    private static Pixmap decode(Vfs.Resource resource) throws IOException {
        byte[] bytes;
        try (InputStream in = resource.open()) {
            bytes = StreamUtils.copyStreamToByteArray(in);
        }
        return new Pixmap(bytes, 0, bytes.length);
    }
}
