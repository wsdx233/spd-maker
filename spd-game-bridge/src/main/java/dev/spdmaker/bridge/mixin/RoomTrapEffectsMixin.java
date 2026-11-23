package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.FlashingTrap;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.Trap;
import com.watabou.noosa.audio.Sample;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomAudio;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Trap.class, remap = false)
abstract class RoomTrapEffectsMixin {
    @Inject(method = "trigger()V", at = @At("HEAD"))
    private void spdBridge$captureTrigger(CallbackInfo ci) {
        RoomEffects.trap((Trap) (Object) this);
    }

    @Redirect(method = "trigger()V", at = @At(value = "INVOKE", target =
            "Lcom/watabou/noosa/audio/Sample;play(Ljava/lang/Object;)J"))
    private long spdBridge$playLocalTrap(Sample sample, Object asset) {
        // The authority has already routed this cue from the trap cell, not the pressing actor.
        return Authority.active() ? -1L : sample.play(asset);
    }
}

@Mixin(value = FlashingTrap.class, remap = false)
abstract class RoomFlashingTrapEffectsMixin {
    @Inject(method = "activate()V", at = @At("HEAD"))
    private void spdBridge$captureBlast(CallbackInfo ci) {
        if (Authority.active()) {
            FlashingTrap trap = (FlashingTrap) (Object) this;
            RoomAudio.captureAt(trap.pos, Assets.Sounds.BLAST, 1f, 1f, 1f, 0f);
        }
    }

    @Redirect(method = "activate()V", at = @At(value = "INVOKE", target =
            "Lcom/watabou/noosa/audio/Sample;play(Ljava/lang/Object;)J"))
    private long spdBridge$playLocalBlast(Sample sample, Object asset) {
        return Authority.active() ? -1L : sample.play(asset);
    }
}
