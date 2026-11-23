package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import dev.spdmaker.bridge.PartyBalance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Actor.class, remap = false)
abstract class PartyBalanceActorMixin {
    @Inject(method = "add(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Actor;F)V",
            at = @At(value = "INVOKE", shift = At.Shift.AFTER,
                    target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/Actor;onAdd()V"))
    private static void spdBridge$scaleRegisteredMob(Actor actor, float time, CallbackInfo ci) {
        if (actor instanceof Mob) PartyBalance.register((Mob) actor);
    }
}
