package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.YogDzewa;
import dev.spdmaker.bridge.PartyBalance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(value = YogDzewa.class, remap = false)
abstract class PartyBalanceYogMixin {
    @ModifyConstant(method = "damage", constant = {@Constant(intValue = 300), @Constant(intValue = 100)}, require = 3)
    private int spdBridge$scaleFistThresholds(int health) {
        return health * PartyBalance.healthScale((YogDzewa) (Object) this);
    }

    @ModifyConstant(method = "act", constant = @Constant(intValue = 400))
    private int spdBridge$scaleDamagePerBeam(int health) {
        return health * PartyBalance.healthScale((YogDzewa) (Object) this);
    }

    @ModifyConstant(method = "damage", constant = @Constant(floatValue = 10f), require = 2)
    private float spdBridge$normalizeDamageCooldown(float damagePerTurn) {
        return damagePerTurn * PartyBalance.healthScale((YogDzewa) (Object) this);
    }
}
