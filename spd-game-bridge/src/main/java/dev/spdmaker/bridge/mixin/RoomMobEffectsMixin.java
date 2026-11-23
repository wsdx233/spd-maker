package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Mob.class, remap = false)
abstract class RoomMobEffectsMixin {
    @Inject(method = "doAttack(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)Z", at = @At("HEAD"))
    private void spdBridge$directMobAttack(Char target, CallbackInfoReturnable<Boolean> cir) {
        if (!Authority.active()) return;
        Mob mob = (Mob) (Object) this;
        // Base Mob calls attack directly instead of asking the sprite in this branch.
        if (target != null && (mob.sprite == null || !mob.sprite.visible && target.sprite != null && !target.sprite.visible)) {
            RoomEffects.attack(mob, target.pos);
        }
    }
}
