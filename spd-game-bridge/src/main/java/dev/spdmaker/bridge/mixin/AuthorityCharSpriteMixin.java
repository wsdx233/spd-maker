package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.watabou.noosa.particles.Emitter;
import com.watabou.utils.PointF;
import com.watabou.utils.Callback;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CharSprite.class, remap = false)
abstract class AuthorityCharSpriteMixin {
    @Shadow public Char ch;

    @Inject(method = {"idle", "die", "place",
            "add", "remove", "aura", "clearAura"},
            at = @At("HEAD"), cancellable = true)
    private void spdBridge$ignoreVisuals(CallbackInfo ci) {
        if (Authority.active()) ci.cancel();
    }

    @Inject(method = "emitter()Lcom/watabou/noosa/particles/Emitter;", at = @At("HEAD"), cancellable = true)
    private void spdBridge$captureFullEmitter(CallbackInfoReturnable<Emitter> cir) {
        if (Authority.active()) cir.setReturnValue(RoomEffects.emitter(ch, -1, RoomEffects.ParticleOrigin.SPRITE));
    }

    @Inject(method = "centerEmitter()Lcom/watabou/noosa/particles/Emitter;", at = @At("HEAD"), cancellable = true)
    private void spdBridge$captureCenterEmitter(CallbackInfoReturnable<Emitter> cir) {
        if (Authority.active()) cir.setReturnValue(RoomEffects.emitter(ch, -1, RoomEffects.ParticleOrigin.SPRITE_CENTER));
    }

    @Inject(method = "bottomEmitter()Lcom/watabou/noosa/particles/Emitter;", at = @At("HEAD"), cancellable = true)
    private void spdBridge$captureBottomEmitter(CallbackInfoReturnable<Emitter> cir) {
        if (Authority.active()) cir.setReturnValue(RoomEffects.emitter(ch, -1, RoomEffects.ParticleOrigin.SPRITE_BOTTOM));
    }

    @Inject(method = "burst(II)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$captureBurst(int color, int count, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomEffects.splash(ch, color, count);
        ci.cancel();
    }

    @Inject(method = "bloodBurstA(Lcom/watabou/utils/PointF;I)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$captureBlood(PointF from, int damage, CallbackInfo ci) {
        if (!Authority.active()) return;
        if (ch != null && damage > 0 && ch.HT > 0) {
            int count = (int) Math.min(9 * Math.sqrt((double) damage / ch.HT), 9);
            RoomEffects.splash(ch, ((CharSprite) (Object) this).blood(), count);
        }
        ci.cancel();
    }

    @Inject(method = "flash()V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$captureFlash(CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomEffects.flash(ch);
        ci.cancel();
    }

    @Inject(method = "showStatusWithIcon", at = @At("HEAD"), cancellable = true)
    private void spdBridge$captureStatus(int color, String text, int icon, Object[] args, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomEffects.status(ch, color, text, icon, args);
        ci.cancel();
    }

    @Inject(method = "move(II)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$finishMove(int from, int to, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomEffects.move(ch, from, to);
        if (ch != null) ch.onMotionComplete();
        ci.cancel();
    }

    @Inject(method = "attack(ILcom/watabou/utils/Callback;)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$finishAttack(int cell, Callback callback, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomEffects.attack(ch, cell);
        if (callback != null) callback.call();
        else if (ch != null) ch.onAttackComplete();
        ci.cancel();
    }

    @Inject(method = "operate(ILcom/watabou/utils/Callback;)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$finishOperation(int cell, Callback callback, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomEffects.operate(ch, cell);
        if (callback != null) callback.call();
        else if (ch != null) ch.onOperateComplete();
        ci.cancel();
    }

    @Inject(method = "zap(ILcom/watabou/utils/Callback;)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$finishZap(int cell, Callback callback, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomEffects.zap(ch, cell);
        if (callback != null) callback.call();
        ci.cancel();
    }

    @Inject(method = "jump(IIFFLcom/watabou/utils/Callback;)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$finishJump(int from, int to, float height, float duration, Callback callback, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomEffects.jump(ch, from, to, height, duration);
        if (callback != null) callback.call();
        ci.cancel();
    }
}
