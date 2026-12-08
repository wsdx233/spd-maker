package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.KindOfWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClassArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.*;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import dev.spdmaker.api.item.RingSpec.Stat;
import dev.spdmaker.bridge.EquipmentHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = RingOfAccuracy.class, remap = false)
abstract class EquipmentRingAccuracyMixin {
    @Inject(method = "accuracyMultiplier(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)F", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustMultiplier(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.ringMultiplier(target, Stat.ACCURACY));
    }
}

@Mixin(value = RingOfArcana.class, remap = false)
abstract class EquipmentRingArcanaMixin {
    @Inject(method = "enchantPowerMultiplier(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)F", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustMultiplier(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.ringMultiplier(target, Stat.ARCANA));
    }
}

@Mixin(value = RingOfEvasion.class, remap = false)
abstract class EquipmentRingEvasionMixin {
    @Inject(method = "evasionMultiplier(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)F", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustMultiplier(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.ringMultiplier(target, Stat.EVASION));
    }
}

@Mixin(value = RingOfFuror.class, remap = false)
abstract class EquipmentRingFurorMixin {
    @Inject(method = "attackSpeedMultiplier(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)F", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustMultiplier(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.ringMultiplier(target, Stat.ATTACK_SPEED));
    }
}

@Mixin(value = RingOfHaste.class, remap = false)
abstract class EquipmentRingHasteMixin {
    @Inject(method = "speedMultiplier(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)F", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustMultiplier(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.ringMultiplier(target, Stat.SPEED));
    }
}

@Mixin(value = RingOfMight.class, remap = false)
abstract class EquipmentRingMightMixin {
    @Inject(method = "HTMultiplier(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)F", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustMultiplier(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.ringMultiplier(target, Stat.MAX_HEALTH));
    }
    @Inject(method = "strengthBonus(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)I", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustBonus(Char target, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(cir.getReturnValue() + Math.round(EquipmentHooks.ringBonus(target, Stat.STRENGTH, false)));
    }
}

@Mixin(value = RingOfSharpshooting.class, remap = false)
abstract class EquipmentRingSharpshootingMixin {
    @Inject(method = "durabilityMultiplier(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)F", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustMultiplier(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.ringMultiplier(target, Stat.MISSILE_DURABILITY));
    }
    @Inject(method = "levelDamageBonus(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)I", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustBonus(Char target, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(cir.getReturnValue() + Math.round(EquipmentHooks.ringBonus(target, Stat.MISSILE_LEVEL, true)));
    }
}

@Mixin(value = RingOfTenacity.class, remap = false)
abstract class EquipmentRingTenacityMixin {
    @Inject(method = "effectiveDamageMultiplier(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)F", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustMultiplier(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.ringMultiplier(target, Stat.DAMAGE_TAKEN));
    }
}

@Mixin(value = RingOfWealth.class, remap = false)
abstract class EquipmentRingWealthMixin {
    @Inject(method = "dropChanceMultiplier(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)F", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustMultiplier(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.ringMultiplier(target, Stat.LOOT));
    }
}

@Mixin(value = RingOfForce.class, remap = false)
abstract class EquipmentRingForceMixin {
    @Inject(method = "armedDamageBonus(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;Lcom/shatteredpixel/shatteredpixeldungeon/items/KindOfWeapon;)I", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$adjustBonus(Char target, KindOfWeapon wep, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(cir.getReturnValue() + Math.round(EquipmentHooks.ringBonus(target, Stat.MELEE_DAMAGE, true)));
    }
    @Inject(method = "damageRoll(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;)I", at = @At("RETURN"), cancellable = true)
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

@Mixin(value = Artifact.class, remap = false)
abstract class EquipmentArtifactChargeMixin {
    @Inject(method = "rechargeSpeedMultiplier(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)F", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$artifactRecharge(Char target, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(cir.getReturnValue() * EquipmentHooks.chargeMultiplier(target, Stat.ARTIFACT_CHARGE));
    }
}

@Mixin(value = Wand.Charger.class, remap = false)
abstract class EquipmentWandChargeMixin {
    @Redirect(method = "recharge()V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/items/rings/RingOfEnergy;rechargeSpeedMultiplier(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)F"))
    private float spdBridge$wandRecharge(Char target) {
        return RingOfEnergy.rechargeSpeedMultiplier(target) * EquipmentHooks.chargeMultiplier(target, Stat.WAND_CHARGE);
    }
}

@Mixin(value = ClassArmor.Charger.class, remap = false)
abstract class EquipmentArmorChargeMixin {
    @Redirect(method = "act()Z", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/items/rings/RingOfEnergy;rechargeSpeedMultiplier(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)F"))
    private float spdBridge$armorRecharge(Char target) {
        return RingOfEnergy.rechargeSpeedMultiplier(target) * EquipmentHooks.chargeMultiplier(target, Stat.ARMOR_CHARGE);
    }
}
