package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Heap.class, remap = false)
abstract class AuthorityHeapMixin {
    @Unique private boolean spdBridge$residentBeforePickup;

    @Inject(method = "pickUp", at = @At("HEAD"))
    private void spdBridge$checkHeapPickup(CallbackInfoReturnable<Item> cir) {
        Heap heap = (Heap) (Object) this;
        spdBridge$residentBeforePickup = Authority.active() && Dungeon.level != null && Dungeon.level.heaps.get(heap.pos) == heap;
    }

    @Inject(method = "pickUp", at = @At("RETURN"))
    private void spdBridge$heapPickup(CallbackInfoReturnable<Item> cir) {
        if (!spdBridge$residentBeforePickup) return;
        spdBridge$residentBeforePickup = false;
        RoomEffects.heapPickup((Heap) (Object) this, cir.getReturnValue());
    }
}
