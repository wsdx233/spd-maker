package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import dev.spdmaker.bridge.GameEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(value = Char.class, remap = false)
abstract class CharMixin {
    @Redirect(method = "attack(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;FFF)Z",
            slice = @Slice(from = @At(value = "INVOKE",
                    target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;attackProc(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;I)I"),
                    to = @At(value = "INVOKE",
                    target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/buffs/FireImbue;proc(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)V")),
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;damage(ILjava/lang/Object;)V"))
    private void spdBridge$beforeMeleeDamage(Char defender, int damage, Object attacker) {
        GameEvents.meleeDamage((Char) attacker, defender, damage);
    }
}
