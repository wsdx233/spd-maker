package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.CrystalGuardian;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CrystalGuardianSprite;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.PartyBalance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = CrystalGuardian.class, remap = false)
abstract class PartyBalanceCrystalGuardianMixin {
    @ModifyConstant(method = "act", constant = @Constant(intValue = 5))
    private int spdBridge$scaleRecovery(int heal) {
        return heal * PartyBalance.healthScale((CrystalGuardian) (Object) this);
    }

    @ModifyConstant(method = "act", constant = @Constant(stringValue = "5"))
    private String spdBridge$showScaledRecovery(String heal) {
        int scale = PartyBalance.healthScale((CrystalGuardian) (Object) this);
        return scale == 1 ? heal : Integer.toString(5 * scale);
    }

    @Redirect(method = "isAlive", at = @At(value = "FIELD", ordinal = 1, target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/CrystalGuardian;sprite:Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;"))
    private CharSprite spdBridge$skipCrumpleCast(CrystalGuardian guardian) {
        return Authority.active() ? null : guardian.sprite;
    }

    @Redirect(method = "isAlive", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CrystalGuardianSprite;crumple()V"))
    private void spdBridge$playCrumple(CrystalGuardianSprite sprite) {
        if (!Authority.active()) sprite.crumple();
    }
}
