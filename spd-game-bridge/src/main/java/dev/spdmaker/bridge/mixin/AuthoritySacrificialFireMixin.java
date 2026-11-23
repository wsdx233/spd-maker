package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.SacrificialFire;
import com.shatteredpixel.shatteredpixeldungeon.effects.BlobEmitter;
import com.watabou.noosa.particles.Emitter;
import dev.spdmaker.bridge.Authority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = SacrificialFire.class, remap = false)
abstract class AuthoritySacrificialFireMixin {
    @Redirect(method = "evolve", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/effects/BlobEmitter;pour(Lcom/watabou/noosa/particles/Emitter$Factory;F)V"))
    private void spdBridge$updateParticles(BlobEmitter emitter, Emitter.Factory factory, float interval) {
        // The authority never attaches a BlobEmitter. Keep the fire's simulation independent of it.
        if (!Authority.active()) emitter.pour(factory, interval);
    }
}
