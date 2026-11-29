package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Guard;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Guard.class, remap = false)
abstract class AuthorityGuardMixin {
    @Inject(method = "pullEnemy", at = @At("HEAD"))
    private void spdBridge$capturePull(Char enemy, int destination, CallbackInfo ci) {
        if (!Authority.active()) return;
        Guard guard = (Guard) (Object) this;
        guard.yell(Messages.get(guard, "scorpion"));
        RoomEffects.sample(guard, Assets.Sounds.MISS, .6f, 1.5f);
        RoomEffects.sample(guard, Assets.Sounds.CHAINS, 1f, 1f);
        RoomEffects.move(enemy, enemy.pos, destination);
    }

    @Redirect(method = "chain(I)Z", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;visible:Z"), require = 2, allow = 2)
    private boolean spdBridge$useSynchronousPull(CharSprite sprite) {
        return !Authority.active() && sprite.visible;
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Guard$Hunting", remap = false)
abstract class AuthorityGuardHuntingMixin {
    // The chain already completed; don't wait for a nonexistent animation callback.
    @Redirect(method = "act(ZZ)Z", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;visible:Z"), require = 2, allow = 2)
    private boolean spdBridge$useSynchronousPull(CharSprite sprite) {
        return !Authority.active() && sprite.visible;
    }
}
