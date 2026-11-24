package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import dev.spdmaker.bridge.MobLoot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mob.class)
public abstract class MobLootMixin {
    @Inject(method = "die", at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/Mob;rollToDropLoot()V", shift = At.Shift.AFTER))
    private void spdBridge$dropAdditionalMobLoot(Object cause, CallbackInfo ci) {
        MobLoot.vanilla((Mob) (Object) this);
    }
}
