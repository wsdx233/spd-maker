package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Levitation;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Roots;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.ShieldBuff;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIcon;
import com.watabou.noosa.Image;
import dev.spdmaker.bridge.BuffHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Char.class, remap = false)
abstract class BuffStatsMixin {
    @Inject(method = "speed", at = @At("RETURN"), cancellable = true)
    private void spdBridge$buffSpeed(CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(BuffHooks.speed((Char) (Object) this, cir.getReturnValue()));
    }

    @Inject(method = "shielding", at = @At("RETURN"), cancellable = true)
    private void spdBridge$buffShield(CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(BuffHooks.shielding((Char) (Object) this, cir.getReturnValue()));
    }

    @Redirect(method = "hit(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;FZ)Z",
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;attackSkill(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)I"))
    private static int spdBridge$buffAttack(Char attacker, Char defender) {
        return BuffHooks.attack(attacker, attacker.attackSkill(defender));
    }

    @Redirect(method = "hit(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;FZ)Z",
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;defenseSkill(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)I"))
    private static int spdBridge$buffDefense(Char defender, Char attacker) {
        return BuffHooks.defense(defender, defender.defenseSkill(attacker));
    }
}

@Mixin(value = Level.class, remap = false)
abstract class BuffSightMixin {
    @Redirect(method = "updateFieldOfView", at = @At(value = "FIELD", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;viewDistance:I"))
    private int spdBridge$buffView(Char target) { return BuffHooks.view(target); }
}

@Mixin(value = ShieldBuff.class, remap = false)
abstract class BuffShieldMixin {
    @Inject(method = "processDamage", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$absorb(Char target, int damage, Object source, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(BuffHooks.absorb(target, cir.getReturnValue(), source));
    }
}

@Mixin(value = {Roots.class, Levitation.class}, remap = false)
abstract class BuffStatusMixin {
    @Inject(method = "detach", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/buffs/FlavourBuff;detach()V", shift = At.Shift.AFTER))
    private void spdBridge$preserveCustomFlags(CallbackInfo ci) {
        BuffHooks.preserveFlags(((Buff) (Object) this).target);
    }
}

@Mixin(value = BuffIcon.class, remap = false)
abstract class BuffIconStyleMixin extends Image {
    @Shadow @Final private boolean large;

    @Inject(method = "refresh(I)V", at = @At("HEAD"))
    private void spdBridge$resetStyle(int icon, CallbackInfo ci) {
        texture(large ? Assets.Interfaces.BUFFS_LARGE : Assets.Interfaces.BUFFS_SMALL);
        resetColor();
    }

    @Inject(method = "refresh(Lcom/shatteredpixel/shatteredpixeldungeon/actors/buffs/Buff;)V", at = @At("RETURN"))
    private void spdBridge$resizeIcon(Buff buff, CallbackInfo ci) {
        if (buff instanceof dev.spdmaker.bridge.RegisteredBuff) updateVertices();
    }
}
