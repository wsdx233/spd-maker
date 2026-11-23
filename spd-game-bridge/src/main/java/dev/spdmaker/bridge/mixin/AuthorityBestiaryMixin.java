package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.journal.Bestiary;
import dev.spdmaker.bridge.Authority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Bestiary.class, remap = false)
abstract class AuthorityBestiaryMixin {
    @Inject(method = {"setSeen", "countEncounters"}, at = @At("HEAD"), cancellable = true)
    private static void spdBridge$skipBestiary(CallbackInfo ci) {
        if (Authority.active()) ci.cancel();
    }
}
