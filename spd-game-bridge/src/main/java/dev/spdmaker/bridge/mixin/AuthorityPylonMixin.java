package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Pylon;
import dev.spdmaker.bridge.Authority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Pylon.class, remap = false)
abstract class AuthorityPylonMixin {
    @Inject(method = "activate()V", at = @At(value = "FIELD",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/Pylon;sprite:Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;"), cancellable = true)
    private void spdBridge$skipPylonAnimation(CallbackInfo ci) {
        // The pylon is already an enemy in the hunting state at this point.
        if (Authority.active()) ci.cancel();
    }
}
