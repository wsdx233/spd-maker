package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.DisintegrationTrap;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.Trap;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomAudio;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Choose the existing immediate-damage path instead of scheduling a visual missile. */
@Mixin(targets = {
        "com.shatteredpixel.shatteredpixeldungeon.levels.traps.GrimTrap$1",
        "com.shatteredpixel.shatteredpixeldungeon.levels.traps.WornDartTrap$1",
        "com.shatteredpixel.shatteredpixeldungeon.levels.traps.PoisonDartTrap$1"
}, remap = false)
abstract class AuthorityDartTrapMixin {
    @Redirect(method = "act()Z", at = @At(value = "FIELD", opcode = 180,
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/levels/Level;heroFOV:[Z"))
    private boolean[] spdBridge$projectileVisibility(Level level) {
        return Authority.active() ? Authority.noVisualFov(level.length()) : level.heroFOV;
    }

    @Redirect(method = "act()Z", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;damage(ILjava/lang/Object;)V"), require = 1, allow = 1)
    private void spdBridge$showImmediateShot(Char target, int damage, Object cause) {
        // The animation callback lives in a separate class. This hook observes only the immediate path.
        if (Authority.active() && cause instanceof Trap) RoomEffects.trapShot((Trap) cause, target);
        target.damage(damage, cause);
    }
}

@Mixin(value = DisintegrationTrap.class, remap = false)
abstract class AuthorityDisintegrationTrapFxMixin {
    @Redirect(method = "activate", at = @At(value = "FIELD", opcode = 180,
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/levels/Level;heroFOV:[Z"))
    private boolean[] spdBridge$beamVisibility(Level level) {
        return Authority.active() ? Authority.noVisualFov(level.length()) : level.heroFOV;
    }

    @Redirect(method = "activate", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;damage(ILjava/lang/Object;)V"), require = 1, allow = 1)
    private void spdBridge$showImmediateBeam(Char target, int damage, Object cause) {
        if (Authority.active()) {
            Trap trap = (Trap) (Object) this;
            RoomEffects.trapShot(trap, target);
            RoomAudio.captureAt(trap.pos, Assets.Sounds.RAY, 1f, 1f, 1f, 0f);
        }
        target.damage(damage, cause);
    }
}
