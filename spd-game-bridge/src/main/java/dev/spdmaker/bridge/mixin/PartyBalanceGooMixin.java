package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Goo;
import dev.spdmaker.bridge.PartyBalance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(value = Goo.class, remap = false)
abstract class PartyBalanceGooMixin {
    @Shadow private int healInc;

    @Redirect(method = "act", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/Goo;healInc:I"),
            slice = @Slice(to = @At(value = "INVOKE", target =
                    "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;showStatusWithIcon(ILjava/lang/String;I[Ljava/lang/Object;)V")),
            require = 4)
    private int spdBridge$scaleWaterHeal(Goo goo) {
        // Leave the challenge's 1-to-3 ramp and reset alone; scale only the heal and its feedback.
        return healInc * PartyBalance.healthScale(goo);
    }
}
