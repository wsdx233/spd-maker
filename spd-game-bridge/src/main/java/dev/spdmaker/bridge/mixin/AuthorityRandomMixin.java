package dev.spdmaker.bridge.mixin;

import com.watabou.utils.Random;
import dev.spdmaker.bridge.Authority;
import java.util.ArrayDeque;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Random.class, remap = false)
abstract class AuthorityRandomMixin {
    @Shadow private static ArrayDeque<java.util.Random> generators;

    @Inject(method = "resetGenerators()V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$swapRandom(CallbackInfo ci) {
        Authority.RandomState state = Authority.randomExchange();
        if (state == null) return;
        ArrayDeque<java.util.Random> previous = generators;
        generators = state.generators;
        state.generators = previous;
        ci.cancel();
    }
}
