package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.effects.FloatingText;
import dev.spdmaker.api.Events;
import dev.spdmaker.bridge.GameEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

@Mixin(value = Char.class, remap = false)
abstract class EventCombatMixin {
    @Shadow private static int hitMissIcon;
    @Unique private static final ThreadLocal<Events.AttackRoll> spdBridge$roll = new ThreadLocal<>();
    // Immediately before the first comparison against infinite evasion (after surprise and Focus).
    @Unique private static final String ROLL = "hit(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;FZ)Z";
    @Unique private static final String INFINITE = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;INFINITE_EVASION:I";
    @Unique private static final String BUFF = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;buff(Ljava/lang/Class;)Lcom/shatteredpixel/shatteredpixeldungeon/actors/buffs/Buff;";
    @Unique private static final String PARALYSIS = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/buffs/Paralysis;processDamage(I)V";

    @Inject(method = ROLL, at = @At(value = "FIELD", target = INFINITE, ordinal = 1, shift = At.Shift.BY, by = -1),
            locals = LocalCapture.CAPTURE_FAILHARD, cancellable = true, order = 900)
    private static void spdBridge$roll(Char attacker, Char defender, float multiplier, boolean magic,
                                       CallbackInfoReturnable<Boolean> cir, float accuracy, float evasion) {
        if (!GameEvents.listening(Events.AttackRoll.class)) return;
        Events.AttackRoll event = GameEvents.attackRoll(attacker, defender, accuracy, evasion);
        if (event.hit() != null) {
            hitMissIcon = event.hit() ? FloatingText.getHitReasonIcon(attacker, event.accuracy(), defender, event.evasion())
                    : FloatingText.getMissReasonIcon(attacker, event.accuracy(), defender, event.evasion());
            cir.setReturnValue(event.hit());
        } else {
            spdBridge$roll.set(event);
        }
    }

    @ModifyVariable(method = ROLL, at = @At(value = "FIELD", target = INFINITE, ordinal = 1, shift = At.Shift.BY, by = -1), index = 4, order = 1000)
    private static float spdBridge$accuracy(float accuracy) {
        if (!GameEvents.listening(Events.AttackRoll.class)) return accuracy;
        Events.AttackRoll event = spdBridge$roll.get();
        return event == null ? accuracy : event.accuracy();
    }

    @ModifyVariable(method = ROLL, at = @At(value = "FIELD", target = INFINITE, ordinal = 1, shift = At.Shift.BY, by = -1), index = 5, order = 1100)
    private static float spdBridge$evasion(float evasion) {
        if (!GameEvents.listening(Events.AttackRoll.class)) return evasion;
        Events.AttackRoll event = spdBridge$roll.get();
        spdBridge$roll.remove();
        return event == null ? evasion : event.evasion();
    }

    @ModifyVariable(method = "damage(ILjava/lang/Object;)V", at = @At("HEAD"), argsOnly = true, index = 1)
    private int spdBridge$magicDamage(int current, int damage, Object source) {
        return GameEvents.magicDamage((Char) (Object) this, current, source);
    }

    @ModifyVariable(method = "damage(ILjava/lang/Object;)V", index = 1,
            slice = @Slice(from = @At(value = "INVOKE", target = PARALYSIS)),
            at = @At(value = "INVOKE", target = BUFF, ordinal = 0))
    private int spdBridge$damageTaken(int current, int damage, Object source) {
        return GameEvents.damageTaken((Char) (Object) this, current, source);
    }

    @Inject(method = "damage(ILjava/lang/Object;)V", cancellable = true,
            slice = @Slice(from = @At(value = "INVOKE", target = PARALYSIS)),
            at = @At(value = "INVOKE", target = BUFF, ordinal = 0, shift = At.Shift.AFTER))
    private void spdBridge$cancelDamage(int damage, Object source, CallbackInfo ci) {
        if (damage < 0) ci.cancel();
    }

    @Redirect(method = "damage(ILjava/lang/Object;)V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;die(Ljava/lang/Object;)V"))
    private void spdBridge$lethal(Char victim, Object source) {
        GameEvents.lethal(victim, source);
    }

    @Inject(method = "die(Ljava/lang/Object;)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$death(Object source, CallbackInfo ci) {
        Char victim = (Char) (Object) this;
        if (!(victim instanceof Hero) && !(victim instanceof Mob) && !GameEvents.death(victim, source)) ci.cancel();
    }
}

@Mixin(value = {Hero.class, Mob.class}, remap = false)
abstract class EventHeroMobDeathMixin {
    @Inject(method = "die(Ljava/lang/Object;)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$death(Object source, CallbackInfo ci) {
        if (!GameEvents.death((Char) (Object) this, source)) ci.cancel();
    }
}
