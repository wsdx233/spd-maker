package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.CrystalWisp;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.DM100;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Elemental;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.GnollTrickster;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Scorpio;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Shaman;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Tengu;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Warlock;
import com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.ParalyticDart;
import com.shatteredpixel.shatteredpixeldungeon.sprites.TenguSprite;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomAudio;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Mob.class, remap = false)
abstract class RoomMobEffectsMixin {
    @Inject(method = "doAttack(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)Z", at = @At("HEAD"))
    private void spdBridge$directMobAttack(Char target, CallbackInfoReturnable<Boolean> cir) {
        if (!Authority.active()) return;
        Mob mob = (Mob) (Object) this;
        // Base Mob calls attack directly instead of asking the sprite in this branch.
        if (target != null && (mob.sprite == null || !mob.sprite.visible && target.sprite != null && !target.sprite.visible)) {
            boolean ranged = Dungeon.level != null && !Dungeon.level.adjacent(mob.pos, target.pos);
            if (ranged && mob instanceof GnollTrickster) {
                RoomEffects.attack(mob, target.pos);
                RoomEffects.projectile(mob, target.pos, target, new ParalyticDart());
            } else if (ranged && mob instanceof Scorpio) {
                RoomEffects.zap(mob, target.pos);
                RoomEffects.scorpioShot(mob, target.pos, target);
            } else if (ranged && mob instanceof Tengu) {
                RoomEffects.zap(mob, target.pos);
                RoomEffects.projectile(mob, target.pos, target, new TenguSprite.TenguShuriken());
            } else {
                RoomEffects.attack(mob, target.pos);
            }
        }
    }
}

@Mixin(value = DM100.class, remap = false)
abstract class AuthorityDM100EffectsMixin {
    @Inject(method = "doAttack(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)Z",
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/DM100;spend(F)V"))
    private void spdBridge$dm100Zap(Char enemy, CallbackInfoReturnable<Boolean> cir) {
        if (!Authority.active() || enemy == null) return;
        DM100 mob = (DM100) (Object) this;
        RoomEffects.zap(mob, enemy.pos);
        RoomEffects.lightningStrike(mob, enemy);
        RoomEffects.flash(mob);
        RoomAudio.capture(mob, Assets.Sounds.LIGHTNING, 1f, 1f, 1f, 0f);
    }

    @Inject(method = "doAttack(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)Z",
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;damage(ILjava/lang/Object;)V",
                    shift = At.Shift.AFTER))
    private void spdBridge$dm100HitFx(Char enemy, CallbackInfoReturnable<Boolean> cir) {
        if (!Authority.active() || enemy == null) return;
        RoomEffects.lightningSparks(enemy, enemy.pos, 3);
        RoomEffects.flash(enemy);
    }
}

@Mixin(value = Shaman.class, remap = false)
abstract class AuthorityShamanEffectsMixin {
    @Inject(method = "doAttack(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)Z",
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/Shaman;zap()V"))
    private void spdBridge$shamanZap(Char enemy, CallbackInfoReturnable<Boolean> cir) {
        if (!Authority.active() || enemy == null) return;
        Shaman mob = (Shaman) (Object) this;
        int style = mob instanceof Shaman.RedShaman ? MagicMissile.SHAMAN_RED
                : mob instanceof Shaman.BlueShaman ? MagicMissile.SHAMAN_BLUE
                : mob instanceof Shaman.PurpleShaman ? MagicMissile.SHAMAN_PURPLE
                : MagicMissile.SHAMAN_ELMO;
        RoomEffects.zap(mob, enemy.pos);
        RoomEffects.wandMissile(mob, mob.pos, enemy.pos, style);
        RoomAudio.capture(mob, Assets.Sounds.ZAP, 1f, 1f, 1f, 0f);
    }
}

@Mixin(value = Warlock.class, remap = false)
abstract class AuthorityWarlockEffectsMixin {
    @Inject(method = "doAttack(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)Z",
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/Warlock;zap()V"))
    private void spdBridge$warlockZap(Char enemy, CallbackInfoReturnable<Boolean> cir) {
        if (!Authority.active() || enemy == null) return;
        Warlock mob = (Warlock) (Object) this;
        RoomEffects.zap(mob, enemy.pos);
        RoomEffects.wandMissile(mob, mob.pos, enemy.pos, MagicMissile.SHADOW);
        RoomAudio.capture(mob, Assets.Sounds.ZAP, 1f, 1f, 1f, 0f);
    }
}

@Mixin(value = Elemental.class, remap = false)
abstract class AuthorityElementalEffectsMixin {
    @Inject(method = "doAttack(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)Z",
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/Elemental;zap()V"))
    private void spdBridge$elementalZap(Char enemy, CallbackInfoReturnable<Boolean> cir) {
        if (!Authority.active() || enemy == null) return;
        Elemental mob = (Elemental) (Object) this;
        RoomEffects.zap(mob, enemy.pos);
        if (mob instanceof Elemental.ShockElemental) {
            RoomEffects.wandBeam(mob, mob.pos, enemy.pos, RoomEffects.BeamStyle.LIGHT);
            RoomAudio.capture(mob, Assets.Sounds.RAY, 1f, 1f, 1f, 0f);
        } else if (!(mob instanceof Elemental.ChaosElemental)) {
            int style = mob instanceof Elemental.FrostElemental ? MagicMissile.FROST
                    : mob instanceof Elemental.NewbornFireElemental ? MagicMissile.ELMO
                    : MagicMissile.FIRE;
            RoomEffects.wandMissile(mob, mob.pos, enemy.pos, style);
            RoomAudio.capture(mob, Assets.Sounds.ZAP, 1f, 1f, 1f, 0f);
        }
    }
}

@Mixin(value = CrystalWisp.class, remap = false)
abstract class AuthorityCrystalWispEffectsMixin {
    @Inject(method = "doAttack(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)Z",
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/CrystalWisp;zap()V"))
    private void spdBridge$crystalWispZap(Char enemy, CallbackInfoReturnable<Boolean> cir) {
        if (!Authority.active() || enemy == null) return;
        CrystalWisp mob = (CrystalWisp) (Object) this;
        RoomEffects.zap(mob, enemy.pos);
        RoomEffects.wandBeam(mob, mob.pos, enemy.pos, RoomEffects.BeamStyle.LIGHT);
        RoomAudio.capture(mob, Assets.Sounds.RAY, 1f, 1f, 1f, 0f);
    }
}
