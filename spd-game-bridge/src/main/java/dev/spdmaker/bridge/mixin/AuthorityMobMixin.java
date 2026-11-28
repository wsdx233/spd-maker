package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Amok;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Dread;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Terror;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mimic;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfAggression;
import dev.spdmaker.bridge.Authority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Mob.class, remap = false)
abstract class AuthorityMobMixin implements Authority.MobAccess {
    @Shadow protected boolean enemySeen;
    @Shadow protected Char enemy;
    @Shadow protected abstract boolean canAttack(Char enemy);

    @Override public boolean authorityEnemySeen() { return enemySeen; }
    @Override public Char authorityEnemy() { return enemy; }
    @Override public boolean authorityCanAttack(Char enemy) { return canAttack(enemy); }
    @Override public void authorityForgetEnemy(Char character) {
        if (enemy == character) {
            enemy = null;
            enemySeen = false;
        }
    }

    @Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
    private void spdBridge$finishMimicAmbush(Char victim, CallbackInfoReturnable<Boolean> cir) {
        Mob mob = (Mob) (Object) this;
        if (!Authority.active() || !(mob instanceof Mimic) || mob.alignment != Char.Alignment.NEUTRAL) return;
        // The simulation sprite is invisible, but Mimic.onAttackComplete must reveal it and spend the hero's turn.
        enemy = victim;
        mob.sprite.attack(victim.pos);
        cir.setReturnValue(false);
    }

    @Inject(method = "chooseEnemy", at = @At("RETURN"), cancellable = true)
    private void spdBridge$selectMember(CallbackInfoReturnable<Char> cir) {
        if (!Authority.active()) return;
        Mob mob = (Mob) (Object) this;
        Char chosen = cir.getReturnValue();
        if (mob.alignment != Char.Alignment.ENEMY || mob.state == mob.PASSIVE
                || mob.buff(Amok.class) != null || mob.buff(Terror.class) != null || mob.buff(Dread.class) != null
                || (chosen != null && (!(chosen instanceof Hero) || chosen.buff(StoneOfAggression.Aggression.class) != null))) return;
        Hero nearest = Authority.nearest(mob, true);
        if (nearest != null) cir.setReturnValue(nearest);
    }
}
