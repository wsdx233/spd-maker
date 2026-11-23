package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import dev.spdmaker.bridge.MirrorBundles;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Bag.class, remap = false)
abstract class NativeBagRestoreMixin {
    @Redirect(method = "restoreFromBundle", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;collect(Lcom/shatteredpixel/shatteredpixeldungeon/items/bags/Bag;)Z"), allow = 1)
    private boolean spdBridge$restoreWithoutPickup(Item item, Bag bag) {
        // Use vanilla's direct-insert branch: the authority already sorted the bag and
        // applied pickup effects. The mirror must not stack items or trigger badges or talents.
        return MirrorBundles.active() == null && item.collect(bag);
    }
}
