package dev.spdmaker.demo.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = Hero.class, remap = false)
abstract class HeroMixin {
    @ModifyReturnValue(method = "STR()I", at = @At("RETURN"), remap = false)
    private int spdDemo$bonusStrength(int strength) {
        return strength + 1;
    }
}
