package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.watabou.gltextures.SmartTexture;
import com.watabou.gltextures.TextureCache;
import com.watabou.noosa.TextureFilm;
import com.watabou.utils.RectF;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.SpriteRegistry;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.ContentBundles;
import dev.spdmaker.bridge.ItemArtVisibility;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RoomItemArt;
import dev.spdmaker.bridge.WeaponTextures;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ItemSprite.class, remap = false)
abstract class ItemSpriteMixin {
    @Unique private static final RectF spdBridge$wholeTexture = new RectF(0, 0, 1, 1);
    @Shadow protected float perspectiveRaise;
    @Shadow public Heap heap;

    @Inject(method = {"frame(I)V", "place(I)V", "drop()V", "drop(I)V"}, at = @At("HEAD"), cancellable = true)
    private void spdBridge$skipHeapVisuals(CallbackInfo ci) {
        if (Authority.active()) ci.cancel();
    }

    @Inject(method = "link(Lcom/shatteredpixel/shatteredpixeldungeon/items/Heap;)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$bindLogicalHeap(Heap heap, CallbackInfo ci) {
        if (!Authority.active()) return;
        this.heap = heap;
        ci.cancel();
    }

    @Inject(method = "view(Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;)Lcom/shatteredpixel/shatteredpixeldungeon/sprites/ItemSprite;",
            at = @At("RETURN"))
    private void spdBridge$roomItemIcon(Item item, CallbackInfoReturnable<ItemSprite> cir) {
        if (Authority.active() || item instanceof ItemArtVisibility && !((ItemArtVisibility) item).showRegisteredArt()) return;
        NativePlay.Controller room = NativePlay.controller();
        if (room == null) return;
        String id = item instanceof RoomItemArt ? ((RoomItemArt) item).textureId() : ContentBundles.id(item);
        if (id == null || id.isEmpty()) return;
        SmartTexture texture = room.weaponTexture(id);
        if (texture == null) return;
        ItemSprite sprite = cir.getReturnValue();
        sprite.texture = texture;
        sprite.frame(spdBridge$wholeTexture);
        perspectiveRaise = (5f + Math.max(0f, 8f - sprite.height)) / 16f;
    }

    @Redirect(method = "frame(I)V", remap = false, at = @At(value = "INVOKE",
            target = "Lcom/watabou/noosa/TextureFilm;get(Ljava/lang/Object;)Lcom/watabou/utils/RectF;"))
    private RectF spdBridge$selectTexture(TextureFilm film, Object index) {
        ItemSprite sprite = (ItemSprite)(Object)this;
        perspectiveRaise = 5f / 16f;
        RectF vanilla = film.get(index);
        if (vanilla == null) {
            SpriteRegistry.ItemImage art = ModRuntime.sprites().item((Integer) index);
            if (art != null) {
                SmartTexture texture = WeaponTextures.get(art.texture);
                if (texture != null) {
                    sprite.texture = texture;
                    return spdBridge$wholeTexture;
                }
            }
            vanilla = film.get(ItemSpriteSheet.SOMETHING);
        }
        // Check the actual binding, not last-frame state: copy(Image) and
        // pooled sprites can both move a mod texture onto a vanilla sprite.
        sprite.texture = TextureCache.get(Assets.Sprites.ITEMS);
        return vanilla;
    }

    @Redirect(method = "frame(I)V", remap = false, at = @At(value = "INVOKE",
            target = "Lcom/watabou/noosa/TextureFilm;height(Ljava/lang/Object;)F"))
    private float spdBridge$frameHeight(TextureFilm film, Object index) {
        // Image.frame(RectF) has already calculated this from the bound texture.
        return ((ItemSprite)(Object)this).height;
    }
}
