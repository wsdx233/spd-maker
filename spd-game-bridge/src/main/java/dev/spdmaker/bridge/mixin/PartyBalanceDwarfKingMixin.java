package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.DwarfKing;
import dev.spdmaker.bridge.PartyBalance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(value = DwarfKing.class, remap = false)
abstract class PartyBalanceDwarfKingMixin {
    @ModifyConstant(method = "damage", constant = {@Constant(intValue = 50), @Constant(intValue = 100), @Constant(intValue = 20)}, require = 6)
    private int spdBridge$scalePhaseHealth(int threshold) {
        return threshold * PartyBalance.healthScale((DwarfKing) (Object) this);
    }

    // The barrier starts at scaled HT and each slain subject removes a fraction of HT.
    @ModifyConstant(method = "act", constant = {@Constant(intValue = 100), @Constant(intValue = 150),
            @Constant(intValue = 200), @Constant(intValue = 300)}, require = 4, allow = 4)
    private int spdBridge$scaleWaveShield(int threshold) {
        return threshold * PartyBalance.healthScale((DwarfKing) (Object) this);
    }

    @ModifyConstant(method = "damage", constant = @Constant(floatValue = 8f), require = 2)
    private float spdBridge$normalizeDamageCooldown(float damagePerTurn) {
        return damagePerTurn * PartyBalance.healthScale((DwarfKing) (Object) this);
    }
}
