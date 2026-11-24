package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import dev.spdmaker.bridge.RegisteredLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Mob.class, remap = false)
abstract class FloorMobMixin {
    @Inject(method = "die(Ljava/lang/Object;)V", at = @At("RETURN"))
    private void spdBridge$registeredBossDeath(Object cause, CallbackInfo ci) {
        if (Dungeon.level instanceof RegisteredLevel) ((RegisteredLevel) Dungeon.level).bossDied((Mob) (Object) this);
    }
}
