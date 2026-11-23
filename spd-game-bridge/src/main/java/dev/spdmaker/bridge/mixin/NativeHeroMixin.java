package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroAction;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Hero.class, remap = false)
abstract class NativeHeroMixin {
    @Shadow private void ready() { }

    @Inject(method = "actAttack", at = @At("HEAD"), cancellable = true)
    private void spdBridge$dropRemovedAttackTarget(HeroAction.Attack action, CallbackInfoReturnable<Boolean> ci) {
        Char target = action.target;
        if (!target.isAlive() || Actor.findById(target.id()) != target) {
            ready();
            ci.setReturnValue(false);
        }
    }

    @Inject(method = "handle(I)Z", at = @At("HEAD"), cancellable = true)
    private void spdBridge$sendCell(int cell, CallbackInfoReturnable<Boolean> ci) {
        NativePlay.Controller nativePlay = NativePlay.controller();
        if (nativePlay != null && (Object) this == Dungeon.hero) {
            if (cell >= 0) nativePlay.cell(cell);
            ci.setReturnValue(false);
        }
    }

    @Inject(method = "rest(Z)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$sendRest(boolean untilHealthy, CallbackInfo ci) {
        NativePlay.Controller nativePlay = NativePlay.controller();
        if (nativePlay != null && (Object) this == Dungeon.hero) {
            nativePlay.rest(untilHealthy);
            ci.cancel();
        }
    }

    @Inject(method = "search(Z)Z", at = @At("HEAD"), cancellable = true)
    private void spdBridge$sendSearch(boolean intentional, CallbackInfoReturnable<Boolean> ci) {
        NativePlay.Controller nativePlay = NativePlay.controller();
        if (nativePlay != null) {
            if (intentional && (Object) this == Dungeon.hero) nativePlay.search();
            ci.setReturnValue(false);
        }
    }

    @Inject(method = "upgradeTalent", at = @At("HEAD"), cancellable = true)
    private void spdBridge$sendTalent(Talent talent, CallbackInfo ci) {
        NativePlay.Controller connected = NativePlay.controller();
        if (connected != null && (Object) this == Dungeon.hero) {
            connected.talent(talent.name());
            ci.cancel();
        }
    }

    @Inject(method = {"onMotionComplete()V", "onAttackComplete()V", "onOperateComplete()V"}, at = @At("HEAD"), cancellable = true)
    private void spdBridge$visualCallbackOnly(CallbackInfo ci) {
        if (NativePlay.active()) ci.cancel();
    }
}
