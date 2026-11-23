package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ExoticScroll;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfEnchantment;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.ScrollEnchantmentRoom;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ScrollOfEnchantment.class, remap = false)
abstract class AuthorityEnchantmentPromptMixin extends ExoticScroll {
    @Inject(method = "doRead", at = @At("HEAD"), cancellable = true, allow = 1)
    private void spdBridge$selectEnchantment(CallbackInfo ci) {
        if (!Authority.active()) return;
        ScrollEnchantmentRoom.read(curUser, (ScrollOfEnchantment) (Object) this);
        ci.cancel();
    }
}
