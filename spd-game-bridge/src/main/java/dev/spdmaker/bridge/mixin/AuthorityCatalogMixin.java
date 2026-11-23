package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.journal.Catalog;
import dev.spdmaker.bridge.Authority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Catalog.class, remap = false)
abstract class AuthorityCatalogMixin {
    @Inject(method = {"setSeen", "countUses"}, at = @At("HEAD"), cancellable = true)
    private static void spdBridge$skipCatalog(CallbackInfo ci) {
        if (Authority.active()) ci.cancel();
    }
}
