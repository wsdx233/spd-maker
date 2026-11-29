package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import dev.spdmaker.bridge.Authority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.actors.mobs.RipperDemon$Hunting", remap = false)
abstract class AuthorityRipperHuntingMixin {
    @Inject(method = "act(ZZ)Z", slice = @Slice(from = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/scenes/GameScene;targetedCell(IF)Lcom/shatteredpixel/shatteredpixeldungeon/effects/TargetedCell;")),
            at = @At(value = "FIELD", ordinal = 0, target =
                    "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/RipperDemon;sprite:Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;"),
            cancellable = true)
    private void spdBridge$skipLeapPrepSprite(boolean enemyInFov, boolean justAlerted, CallbackInfoReturnable<Boolean> cir) {
        if (!Authority.active()) return;
        // The warning and leap delay are already set. Preserve the interrupt, not the sprite cast.
        Dungeon.hero.interrupt();
        cir.setReturnValue(true);
    }
}
