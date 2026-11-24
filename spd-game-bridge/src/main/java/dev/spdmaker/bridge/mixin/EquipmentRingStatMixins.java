package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.*;
import dev.spdmaker.api.item.RingSpec.Stat;
import dev.spdmaker.bridge.EquipmentHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = RingOfAccuracy.class, remap = false)
abstract class EquipmentRingAccuracyMixin {
    @Inject(method = "accuracyMultiplier", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustMultiplier(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.ringMultiplier(target, Stat.ACCURACY));
    }
}

@Mixin(value = RingOfArcana.class, remap = false)
abstract class EquipmentRingArcanaMixin {
    @Inject(method = "enchantPowerMultiplier", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustMultiplier(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.ringMultiplier(target, Stat.ARCANA));
    }
}

@Mixin(value = RingOfEvasion.class, remap = false)
abstract class EquipmentRingEvasionMixin {
    @Inject(method = "evasionMultiplier", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustMultiplier(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.ringMultiplier(target, Stat.EVASION));
    }
}

@Mixin(value = RingOfFuror.class, remap = false)
abstract class EquipmentRingFurorMixin {
    @Inject(method = "attackSpeedMultiplier", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustMultiplier(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.ringMultiplier(target, Stat.ATTACK_SPEED));
    }
}

@Mixin(value = RingOfHaste.class, remap = false)
abstract class EquipmentRingHasteMixin {
    @Inject(method = "speedMultiplier", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustMultiplier(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.ringMultiplier(target, Stat.SPEED));
    }
}

@Mixin(value = RingOfMight.class, remap = false)
abstract class EquipmentRingMightMixin {
    @Inject(method = "HTMultiplier", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustMultiplier(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.ringMultiplier(target, Stat.MAX_HEALTH));
    }
    @Inject(method = "strengthBonus", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustBonus(Char target, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(cir.getReturnValue() + Math.round(EquipmentHooks.ringBonus(target, Stat.STRENGTH, false)));
    }
}

@Mixin(value = RingOfSharpshooting.class, remap = false)
abstract class EquipmentRingSharpshootingMixin {
    @Inject(method = "durabilityMultiplier", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustMultiplier(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.ringMultiplier(target, Stat.MISSILE_DURABILITY));
    }
    @Inject(method = "levelDamageBonus", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustBonus(Char target, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(cir.getReturnValue() + Math.round(EquipmentHooks.ringBonus(target, Stat.MISSILE_LEVEL, true)));
    }
}

@Mixin(value = RingOfTenacity.class, remap = false)
abstract class EquipmentRingTenacityMixin {
    @Inject(method = "damageMultiplier", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustMultiplier(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.ringMultiplier(target, Stat.DAMAGE_TAKEN));
    }
}

@Mixin(value = RingOfWealth.class, remap = false)
abstract class EquipmentRingWealthMixin {
    @Inject(method = "dropChanceMultiplier", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustMultiplier(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.ringMultiplier(target, Stat.LOOT));
    }
}

@Mixin(value = RingOfForce.class, remap = false)
abstract class EquipmentRingForceMixin {
    @Inject(method = "armedDamageBonus", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustBonus(Char target, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(cir.getReturnValue() + Math.round(EquipmentHooks.ringBonus(target, Stat.MELEE_DAMAGE, true)));
    }
    @Inject(method = "damageRoll", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$unarmedBonus(Hero target, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(cir.getReturnValue() + Math.round(EquipmentHooks.ringBonus(target, Stat.MELEE_DAMAGE, true)));
    }
}

@Mixin(value = RingOfElements.class, remap = false)
abstract class EquipmentRingElementsMixin {
    @Inject(method = "resist", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustResistance(Char target, Class<?> effect, CallbackInfoReturnable<Float> cir) {
        float resistance = EquipmentHooks.ringBonus(target, Stat.ELEMENTAL_RESISTANCE, true);
        if (resistance == 0 || effect == null) return;
        for (Class<?> resisted : RingOfElements.RESISTS) {
            if (resisted.isAssignableFrom(effect)) {
                cir.setReturnValue(cir.getReturnValue() * Math.max(0.01f, 1f - resistance));
                return;
            }
        }
    }
}

@Mixin(value = RingOfEnergy.class, remap = false)
abstract class EquipmentRingEnergyMixin {
    @Inject(method = "wandChargeMultiplier", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$wandRecharge(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.chargeMultiplier(target, Stat.WAND_CHARGE));
    }
    @Inject(method = "artifactChargeMultiplier", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$artifactRecharge(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.chargeMultiplier(target, Stat.ARTIFACT_CHARGE));
    }
    @Inject(method = "armorChargeMultiplier", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$armorRecharge(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.chargeMultiplier(target, Stat.ARMOR_CHARGE));
    }
}
