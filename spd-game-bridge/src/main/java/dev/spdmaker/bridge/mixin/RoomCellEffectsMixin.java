package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.effects.CellEmitter;
import com.watabou.noosa.particles.Emitter;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.bridge.RoomEffects.ParticleOrigin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CellEmitter.class, remap = false)
abstract class RoomCellEffectsMixin {
    @Inject(method = "get", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$cell(int cell, CallbackInfoReturnable<Emitter> cir) {
        if (Authority.active()) cir.setReturnValue(RoomEffects.emitter(null, cell, ParticleOrigin.CELL));
    }

    @Inject(method = "center", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$center(int cell, CallbackInfoReturnable<Emitter> cir) {
        if (Authority.active()) cir.setReturnValue(RoomEffects.emitter(null, cell, ParticleOrigin.CELL_CENTER));
    }

    @Inject(method = "bottom", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$bottom(int cell, CallbackInfoReturnable<Emitter> cir) {
        if (Authority.active()) cir.setReturnValue(RoomEffects.emitter(null, cell, ParticleOrigin.CELL_BOTTOM));
    }

    @Inject(method = "floor", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$floor(int cell, CallbackInfoReturnable<Emitter> cir) {
        if (Authority.active()) cir.setReturnValue(RoomEffects.emitter(null, cell, ParticleOrigin.FLOOR));
    }
}
