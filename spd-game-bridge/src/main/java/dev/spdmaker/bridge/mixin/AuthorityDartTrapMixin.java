package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.ShadowParticle;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.DisintegrationTrap;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.GrimTrap;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.PoisonDartTrap;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.Trap;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.WornDartTrap;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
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
        if (Authority.active() && cause instanceof Trap) {
            Trap trap = (Trap) cause;
            RoomEffects.trapShot(trap, target);
            target.damage(damage, cause);
            if (trap instanceof GrimTrap) {
                RoomAudio.captureAt(target.pos, target instanceof Hero ? Assets.Sounds.CURSED : Assets.Sounds.BURNING,
                        1f, 1f, 1f, 0f);
                if (target instanceof Hero && !target.isAlive()) {
                    GLog.n(Messages.get(GrimTrap.class, "ondeath"));
                }
                if (target.sprite != null) target.sprite.emitter().burst(ShadowParticle.UP, 10);
            } else {
                RoomAudio.captureAt(target.pos, Assets.Sounds.HIT, 1f, 1f, 1f, 0f);
                if (target instanceof Hero && !target.isAlive()) {
                    GLog.n(Messages.get(trap instanceof PoisonDartTrap ? PoisonDartTrap.class : WornDartTrap.class, "ondeath"));
                }
                if (target.sprite != null) {
                    target.sprite.bloodBurstA(target.sprite.center(), damage);
                    target.sprite.flash();
                }
            }
            return;
        }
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
