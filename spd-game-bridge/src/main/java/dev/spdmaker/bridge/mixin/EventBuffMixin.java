package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.FlavourBuff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Healing;
import dev.spdmaker.api.Events;
import dev.spdmaker.bridge.GameEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Buff.class, remap = false)
abstract class EventBuffMixin extends Actor implements GameEvents.TimedAccess {
    @Override public void spdBridge$delay(float delay, boolean postpone) {
        if (postpone) postpone(delay);
        else spend(delay);
    }

    @Inject(method = "attachTo", at = @At("HEAD"), cancellable = true)
    private void spdBridge$attach(Char target, CallbackInfoReturnable<Boolean> cir) {
        if (!GameEvents.applying((Buff) (Object) this, target)) cir.setReturnValue(false);
    }

    @Inject(method = "append(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;Ljava/lang/Class;F)Lcom/shatteredpixel/shatteredpixeldungeon/actors/buffs/FlavourBuff;",
            at = @At("HEAD"), cancellable = true)
    private static <T extends FlavourBuff> void spdBridge$append(Char target, Class<T> type, float duration, CallbackInfoReturnable<T> cir) {
        if (GameEvents.listening(Events.BuffApplied.class)) cir.setReturnValue(GameEvents.timedBuff(target, type, duration, true, false));
    }

    @Inject(method = "affect(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;Ljava/lang/Class;F)Lcom/shatteredpixel/shatteredpixeldungeon/actors/buffs/FlavourBuff;",
            at = @At("HEAD"), cancellable = true)
    private static <T extends FlavourBuff> void spdBridge$affect(Char target, Class<T> type, float duration, CallbackInfoReturnable<T> cir) {
        if (GameEvents.listening(Events.BuffApplied.class)) cir.setReturnValue(GameEvents.timedBuff(target, type, duration, false, false));
    }

    @Inject(method = "prolong(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;Ljava/lang/Class;F)Lcom/shatteredpixel/shatteredpixeldungeon/actors/buffs/FlavourBuff;",
            at = @At("HEAD"), cancellable = true)
    private static <T extends FlavourBuff> void spdBridge$prolong(Char target, Class<T> type, float duration, CallbackInfoReturnable<T> cir) {
        if (GameEvents.listening(Events.BuffApplied.class)) cir.setReturnValue(GameEvents.timedBuff(target, type, duration, false, true));
    }
}

@Mixin(value = Char.class, remap = false)
abstract class EventBuffRemovedMixin {
    @Inject(method = "remove(Lcom/shatteredpixel/shatteredpixeldungeon/actors/buffs/Buff;)Z", at = @At("RETURN"))
    private void spdBridge$removed(Buff buff, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) GameEvents.removed(buff, (Char) (Object) this);
    }
}

@Mixin(value = Healing.class, remap = false)
abstract class EventHealingMixin {
    @Redirect(method = "act()Z", at = @At(value = "INVOKE", target = "Ljava/lang/Math;min(II)I"))
    private int spdBridge$heal(int maximum, int proposed) {
        Char actor = ((Healing) (Object) this).target;
        int vanillaHealth = Math.min(maximum, proposed);
        int healed = GameEvents.heal(actor, vanillaHealth - actor.HP);
        return actor.HP + Math.min(maximum - actor.HP, healed);
    }
}
