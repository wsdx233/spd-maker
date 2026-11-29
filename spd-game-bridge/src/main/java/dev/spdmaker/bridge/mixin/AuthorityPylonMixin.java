package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Pylon;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

import java.util.ArrayList;

@Mixin(value = Pylon.class, remap = false)
abstract class AuthorityPylonMixin {
    @Inject(method = "activate()V", at = @At(value = "FIELD",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/Pylon;sprite:Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;"), cancellable = true)
    private void spdBridge$skipPylonAnimation(CallbackInfo ci) {
        // The pylon is already an enemy in the hunting state at this point.
        if (Authority.active()) ci.cancel();
    }

    @Inject(method = "act()Z", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;flash()V"), locals = LocalCapture.CAPTURE_FAILHARD)
    private void spdBridge$capturePylonArc(CallbackInfoReturnable<Boolean> cir, ArrayList<Integer> shockCells) {
        if (!Authority.active()) return;
        Pylon pylon = (Pylon) (Object) this;
        for (int cell : shockCells) {
            RoomEffects.lightningBolt(pylon, cell);
            RoomEffects.lightningSparks(null, cell, 3);
        }
        RoomEffects.sample(pylon, Assets.Sounds.LIGHTNING, 1f, 1f);
    }

    // These two reads only gate the detached sprite's Group.add and local sound.
    @Redirect(method = "act()Z", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/levels/Level;heroFOV:[Z"), require = 2, allow = 2)
    private boolean[] spdBridge$skipLocalArcs(Level level) {
        return Authority.active() ? Authority.noVisualFov(level.length()) : level.heroFOV;
    }
}
