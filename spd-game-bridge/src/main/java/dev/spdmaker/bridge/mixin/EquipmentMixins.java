package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Belongings;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.KindofMisc;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.trinkets.Trinket;
import com.shatteredpixel.shatteredpixeldungeon.items.trinkets.TrinketCatalyst;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.CursedWand;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.watabou.utils.Callback;
import com.watabou.utils.Reflection;
import dev.spdmaker.bridge.EquipmentHooks;
import dev.spdmaker.bridge.RegisteredArtifact;
import dev.spdmaker.bridge.RegisteredTrinket;
import dev.spdmaker.bridge.RegisteredWand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Objects;

@Mixin(value = Artifact.class, remap = false)
abstract class EquipmentArtifactMixin {
    @Redirect(method = "doEquip", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Belongings;artifact:Lcom/shatteredpixel/shatteredpixeldungeon/items/artifacts/Artifact;"))
    private Artifact spdBridge$artifactIdentity(Belongings belongings) {
        return sameTypeCandidate(belongings.artifact) ? belongings.artifact : null;
    }

    @Redirect(method = "doEquip", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Belongings;misc:Lcom/shatteredpixel/shatteredpixeldungeon/items/KindofMisc;"))
    private KindofMisc spdBridge$miscIdentity(Belongings belongings) {
        return sameTypeCandidate(belongings.misc) ? belongings.misc : null;
    }

    private boolean sameTypeCandidate(KindofMisc equipped) {
        Object self = this;
        return !(self instanceof RegisteredArtifact && equipped instanceof RegisteredArtifact)
                || Objects.equals(((RegisteredArtifact) self).contentId(), ((RegisteredArtifact) equipped).contentId());
    }
}

@Mixin(value = Hero.class, remap = false)
abstract class EquipmentHeroMixin {
    @Inject(method = "act", at = @At("HEAD"))
    private void spdBridge$equipmentTurn(CallbackInfoReturnable<Boolean> cir) {
        Hero hero = (Hero) (Object) this;
        if (!hero.ready) EquipmentHooks.turn(hero);
    }

    @Inject(method = "attackProc", at = @At("RETURN"), cancellable = true)
    private void spdBridge$equipmentMelee(Char target, int amount, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(EquipmentHooks.melee((Hero) (Object) this, target, cir.getReturnValue()));
    }

    @Inject(method = "defenseProc", at = @At("RETURN"), cancellable = true)
    private void spdBridge$weaponDefense(Char attacker, int amount, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(EquipmentHooks.defense((Hero) (Object) this, attacker, cir.getReturnValue()));
    }

    @ModifyVariable(method = "damage", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int spdBridge$equipmentDamage(int damage, int original, Object source) {
        return EquipmentHooks.damaged((Hero) (Object) this, source, damage);
    }
}

@Mixin(value = Char.class, remap = false)
abstract class EquipmentCharMixin {
    @Inject(method = "stealth", at = @At("RETURN"), cancellable = true)
    private void spdBridge$armorStealth(CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(EquipmentHooks.stealth((Char) (Object) this, cir.getReturnValue()));
    }
}

@Mixin(value = Mob.class, remap = false)
abstract class EquipmentMobMixin {
    @Inject(method = "die", at = @At("HEAD"))
    private void spdBridge$artifactKillCharge(Object cause, CallbackInfo ci) {
        Mob mob = (Mob) (Object) this;
        if (mob.alignment == Char.Alignment.ENEMY) EquipmentHooks.kill(Dungeon.hero);
    }
}

@Mixin(value = CursedWand.class, remap = false)
abstract class EquipmentCursedWandMixin {
    @Inject(method = "cursedZap", at = @At("HEAD"))
    private static void spdBridge$cursedWand(Item origin, Char user, Ballistica bolt, Callback afterZap, CallbackInfo ci) {
        if (origin instanceof RegisteredWand) ((RegisteredWand) origin).onCursedZap(user, bolt.collisionPos);
    }
}

@Mixin(value = TrinketCatalyst.WndTrinket.class, remap = false)
abstract class EquipmentTrinketCatalystMixin {
    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Ljava/util/ArrayList;add(Ljava/lang/Object;)Z"))
    private boolean spdBridge$distinctRegisteredOptions(ArrayList<Object> options, Object option) {
        boolean registered = option instanceof RegisteredTrinket;
        boolean duplicate = false;
        for (Object existing : options) {
            registered |= existing instanceof RegisteredTrinket;
            if (option instanceof RegisteredTrinket && existing instanceof RegisteredTrinket) {
                duplicate |= Objects.equals(((RegisteredTrinket) option).contentId(), ((RegisteredTrinket) existing).contentId());
            } else if (existing != null && option != null) {
                duplicate |= existing.getClass() == option.getClass();
            }
        }
        if (registered && duplicate) {
            // Avoid consuming extra native RNG when a replacement repeats an existing option.
            for (Class<?> type : Generator.Category.TRINKET.classes) {
                boolean used = false;
                for (Object choice : options) if (choice != null && choice.getClass() == type) { used = true; break; }
                if (!used) return options.add(Reflection.newInstance(type));
            }
        }
        return options.add(option);
    }
}

@Mixin(value = Trinket.UpgradeTrinket.class, remap = false)
abstract class EquipmentTrinketUpgradeMixin {
    @Inject(method = "testIngredients", at = @At("HEAD"), cancellable = true)
    private void spdBridge$trinketUpgradeCap(ArrayList<Item> ingredients, CallbackInfoReturnable<Boolean> cir) {
        if (ingredients.size() == 1 && ingredients.get(0) instanceof RegisteredTrinket) {
            cir.setReturnValue(((RegisteredTrinket) ingredients.get(0)).canUpgrade());
        }
    }
}
