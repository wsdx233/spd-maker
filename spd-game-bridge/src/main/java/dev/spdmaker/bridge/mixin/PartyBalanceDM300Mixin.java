package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.DM300;
import dev.spdmaker.bridge.PartyBalance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(value = DM300.class, remap = false)
abstract class PartyBalanceDM300Mixin {
    @ModifyConstant(method = "move", constant = @Constant(intValue = 30), require = 2)
    private int spdBridge$scaleShieldBase(int base) {
        // The missing-HP term and pylon thresholds already use actual HT/HP.
        return base * PartyBalance.healthScale((DM300) (Object) this);
    }
}
