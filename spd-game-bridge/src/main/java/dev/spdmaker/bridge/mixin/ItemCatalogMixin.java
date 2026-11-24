package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import dev.spdmaker.bridge.ModJournal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Item.class, remap = false)
abstract class ItemCatalogMixin {
    @Inject(method = "collect(Lcom/shatteredpixel/shatteredpixeldungeon/items/bags/Bag;)Z", at = @At("RETURN"))
    private void spdBridge$discoverCollected(Bag container, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue()) ModJournal.observe((Item) (Object) this);
    }

    @Inject(method = "identify(Z)Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;", at = @At("RETURN"))
    private void spdBridge$discoverIdentified(boolean byHero, CallbackInfoReturnable<Item> cir) {
        if (byHero) ModJournal.observe((Item) (Object) this);
    }
}
