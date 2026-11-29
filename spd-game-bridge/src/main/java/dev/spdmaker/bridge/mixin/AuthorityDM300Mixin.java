package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.DM300;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = DM300.class, remap = false)
abstract class AuthorityDM300Mixin {
    // The attack branches already have a synchronous path with the same native timing and sound.
    @Redirect(method = "act()Z", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;visible:Z"), require = 8, allow = 8)
    private boolean spdBridge$resolveAbilitiesWithoutSprites(CharSprite sprite) {
        return !Authority.active() && sprite.visible;
    }

    @Inject(method = "ventGas", at = @At("HEAD"))
    private void spdBridge$captureGas(Char target, CallbackInfo ci) {
        if (Authority.active()) RoomEffects.zap((DM300) (Object) this, target.pos);
    }

    @Inject(method = "dropRocks", at = @At("HEAD"))
    private void spdBridge$captureSlam(Char target, CallbackInfo ci) {
        if (Authority.active()) RoomEffects.attack((DM300) (Object) this, target.pos);
    }
}
