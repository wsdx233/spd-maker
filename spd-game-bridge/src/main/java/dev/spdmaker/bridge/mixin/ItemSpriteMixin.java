package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.watabou.gltextures.SmartTexture;
import com.watabou.gltextures.TextureCache;
import com.watabou.noosa.MovieClip;
import com.watabou.noosa.TextureFilm;
import com.watabou.noosa.particles.Emitter;
import com.watabou.utils.RectF;
import com.watabou.utils.Callback;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.SpriteRegistry;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.ContentBundles;
import dev.spdmaker.bridge.ItemArtVisibility;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RoomItemArt;
import dev.spdmaker.bridge.RoomEffects;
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
abstract class ItemSpriteMixin extends MovieClip implements RoomItemArt.SpritePresentation {
    @Unique private static final RectF spdBridge$wholeTexture = new RectF(0, 0, 1, 1);
    @Unique private boolean spdBridge$discarded;
    @Unique private boolean spdBridge$suppressHeap;
    @Unique private Callback spdBridge$landed;
    @Shadow protected float perspectiveRaise;
    @Shadow protected Emitter emitter;
    @Shadow public Heap heap;
    @Shadow private float dropInterval;
    @Shadow private ItemSprite.Glowing glowing;
    @Shadow public abstract void drop(int from);

    @Inject(method = {"frame(I)V", "place(I)V"}, at = @At("HEAD"), cancellable = true)
    private void spdBridge$skipHeapVisuals(CallbackInfo ci) {
        if (Authority.active()) ci.cancel();
    }

    @Inject(method = "drop()V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$captureDrop(CallbackInfo ci) {
        if (!Authority.active()) return;
        if (!spdBridge$discarded && heap != null) RoomEffects.drop(heap, heap.pos);
        ci.cancel();
    }

    @Inject(method = "drop(I)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$captureDropFrom(int from, CallbackInfo ci) {
        if (!Authority.active()) return;
        if (!spdBridge$discarded) RoomEffects.drop(heap, from);
        ci.cancel();
    }

    @Override public void spdBridge$roomDiscarded() { spdBridge$discarded = true; }

    @Override public void spdBridge$roomDrop(int from, Callback landed) {
        spdBridge$landed = landed;
        drop(from);
    }

    @Override public void spdBridge$roomSuppressHeap(boolean suppress) {
        spdBridge$suppressHeap = suppress;
        ItemSprite sprite = (ItemSprite) (Object) this;
        sprite.visible = !suppress && (heap == null || heap.seen);
        if (emitter != null) emitter.visible = sprite.visible;
    }

    @Override public boolean spdBridge$roomMatchesArt(ItemSprite other) {
        return texture == other.texture
                && ((RoomItemArt.SpritePresentation) other).spdBridge$roomMatchesFrame(frame, glowing);
    }

    @Override public boolean spdBridge$roomMatchesFrame(RectF other, ItemSprite.Glowing glow) {
        return frame != null && other != null && frame.left == other.left && frame.top == other.top
                && frame.right == other.right && frame.bottom == other.bottom
                && (glowing == glow || glowing != null && glow != null && glowing.color == glow.color && glowing.period == glow.period);
    }

    @Inject(method = "update()V", at = @At("RETURN"))
    private void spdBridge$trackDrop(CallbackInfo ci) {
        if (spdBridge$suppressHeap) {
            ((ItemSprite) (Object) this).visible = false;
            if (emitter != null) emitter.visible = false;
        }
        if (spdBridge$landed != null && dropInterval <= 0) {
            Callback landed = spdBridge$landed;
            spdBridge$landed = null;
            landed.call(); // native landing sound and ripple have already fired
        }
    }

    @Inject(method = "revive()V", at = @At("HEAD"))
    private void spdBridge$resetRoomItem(CallbackInfo ci) {
        spdBridge$discarded = false;
        spdBridge$suppressHeap = false;
        spdBridge$landed = null;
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
