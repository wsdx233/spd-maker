package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Foresight;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.ArmorAbility;
import com.shatteredpixel.shatteredpixeldungeon.items.KingsCrown;
import com.shatteredpixel.shatteredpixeldungeon.items.TengusMask;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import dev.spdmaker.api.Events;
import dev.spdmaker.bridge.GameEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

@Mixin(value = Hero.class, remap = false)
abstract class EventHeroMixin {
    @Inject(method = "getCloser(I)Z", at = @At(value = "INVOKE", ordinal = 0, target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;buff(Ljava/lang/Class;)Lcom/shatteredpixel/shatteredpixeldungeon/actors/buffs/Buff;"),
            locals = LocalCapture.CAPTURE_FAILHARD, cancellable = true)
    private void spdBridge$move(int destination, CallbackInfoReturnable<Boolean> cir, int step) {
        if (!GameEvents.move((Hero) (Object) this, step)) cir.setReturnValue(false);
    }

    @Inject(method = "earnExp(ILjava/lang/Class;)V", at = @At(value = "FIELD", opcode = 181 /* PUTFIELD */,
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;defenseSkill:I", shift = At.Shift.AFTER))
    private void spdBridge$levelUp(int experience, Class<?> source, CallbackInfo ci) {
        GameEvents.levelUp((Hero) (Object) this);
    }

    @Inject(method = "upgradeTalent", at = @At("RETURN"))
    private void spdBridge$talent(Talent talent, CallbackInfo ci) {
        GameEvents.talent((Hero) (Object) this, talent);
    }

    @Inject(method = "search(Z)Z", at = @At("TAIL"))
    private void spdBridge$search(boolean intentional, CallbackInfoReturnable<Boolean> cir) {
        if (!intentional || !GameEvents.listening(Events.SearchUsed.class)) return;
        Hero hero = (Hero) (Object) this;
        GameEvents.search(hero, hero.buff(Foresight.class) != null ? Foresight.DISTANCE
                : (hero.heroClass == HeroClass.ROGUE ? 2 : 1) + (hero.hasTalent(Talent.WIDE_SEARCH) ? 1 : 0));
    }
}

@Mixin(value = TengusMask.class, remap = false)
abstract class EventSubclassMixin extends com.shatteredpixel.shatteredpixeldungeon.items.Item {
    @Inject(method = "choose", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Talent;initSubclassTalents(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;)V",
            shift = At.Shift.AFTER))
    private void spdBridge$chosen(HeroSubClass way, CallbackInfo ci) {
        GameEvents.subclass(curUser, way);
    }
}

@Mixin(value = KingsCrown.class, remap = false)
abstract class EventArmorAbilityMixin {
    @Inject(method = "upgradeArmor", at = @At("RETURN"))
    private void spdBridge$chosen(Hero hero, Armor armor, ArmorAbility ability, CallbackInfo ci) {
        GameEvents.armorAbility(hero, ability);
    }
}
