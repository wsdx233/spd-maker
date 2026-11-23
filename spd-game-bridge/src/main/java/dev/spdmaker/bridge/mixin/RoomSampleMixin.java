package dev.spdmaker.bridge.mixin;

import com.badlogic.gdx.audio.Sound;
import com.watabou.noosa.audio.Sample;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomAudio;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashMap;

@Mixin(value = Sample.class, remap = false)
abstract class RoomSampleMixin implements RoomAudio.Playback {
    @Shadow protected HashMap<Object, Sound> ids;

    @Inject(method = "play(Ljava/lang/Object;FFF)J", at = @At("HEAD"), cancellable = true)
    private void spdBridge$captureSample(Object asset, float left, float right, float pitch, CallbackInfoReturnable<Long> cir) {
        if (!Authority.active()) return;
        RoomAudio.capture(asset, left, right, pitch, 0f);
        cir.setReturnValue(-1L);
    }

    @Inject(method = "playDelayed(Ljava/lang/Object;FFFF)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$captureDelayedSample(Object asset, float delay, float left, float right, float pitch, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomAudio.capture(asset, left, right, pitch, delay);
        ci.cancel();
    }

    @Override public synchronized void spdBridge$playRoomSample(String asset, float left, float right, float pitch, boolean load) {
        // The game already queues all vanilla samples at startup.
        if (load && !ids.containsKey(asset)) Sample.INSTANCE.load(asset);
        Sample.INSTANCE.play(asset, left, right, pitch);
    }
}
