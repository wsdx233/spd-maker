package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Bones;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import dev.spdmaker.bridge.Authority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;

@Mixin(value = Bones.class, remap = false)
abstract class AuthorityBonesMixin {
    @Inject(method = "get", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$noSoloRemains(CallbackInfoReturnable<ArrayList<Item>> cir) {
        if (Authority.active()) cir.setReturnValue(null);
    }

    @Inject(method = "leave", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$noAuthorityRemains(CallbackInfo ci) {
        if (Authority.active()) ci.cancel();
    }
}
