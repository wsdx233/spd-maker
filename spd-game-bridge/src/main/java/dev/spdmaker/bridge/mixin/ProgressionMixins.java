package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.ArmorAbility;
import com.shatteredpixel.shatteredpixeldungeon.items.KingsCrown;
import com.shatteredpixel.shatteredpixeldungeon.items.TengusMask;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClassArmor;
import com.shatteredpixel.shatteredpixeldungeon.ui.HeroIcon;
import com.watabou.noosa.Image;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.Names;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.bridge.HeroProgression;
import dev.spdmaker.bridge.RegisteredArmorAbility;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Hero.class, remap = false)
abstract class ProgressionHeroMixin implements HeroProgression.SubclassHolder {
    @Unique private String spdBridge$retainedSubclassId;

    @Override public String spdBridge$subclassId() { return spdBridge$retainedSubclassId; }
    @Override public void spdBridge$subclassId(String id) { spdBridge$retainedSubclassId = id; }

    @Redirect(method = "storeInBundle(Lcom/watabou/utils/Bundle;)V", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lcom/watabou/utils/Bundle;put(Ljava/lang/String;Ljava/lang/Enum;)V"))
    private void spdBridge$storeSubclass(Bundle bundle, String key, Enum<?> subclass) {
        if (HeroProgression.isSlot((HeroSubClass) subclass)) {
            if (spdBridge$retainedSubclassId != null) bundle.put(HeroProgression.SUBCLASS_KEY, spdBridge$retainedSubclassId);
            bundle.put(key, HeroSubClass.NONE);
        } else bundle.put(key, subclass);
    }

    @Redirect(method = "restoreFromBundle(Lcom/watabou/utils/Bundle;)V", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lcom/watabou/utils/Bundle;getEnum(Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/Enum;"))
    private Enum<?> spdBridge$restoreSubclass(Bundle bundle, String key, Class<HeroSubClass> type) {
        String id = bundle.getString(HeroProgression.SUBCLASS_KEY);
        spdBridge$retainedSubclassId = id != null && Names.isQualifiedId(id) ? id : null;
        return spdBridge$retainedSubclassId == null ? bundle.getEnum(key, type) : HeroProgression.slot();
    }

    @Inject(method = "className()Ljava/lang/String;", at = @At("HEAD"), cancellable = true)
    private void spdBridge$subclassName(CallbackInfoReturnable<String> cir) {
        String id = HeroProgression.subclassId((Hero) (Object) this);
        if (id != null) cir.setReturnValue(HeroProgression.subclassName(id));
    }

    @Inject(method = "act()Z", at = @At("HEAD"))
    private void spdBridge$subclassTurn(CallbackInfoReturnable<Boolean> cir) {
        HeroProgression.onTurn((Hero) (Object) this);
    }
}

@Mixin(value = TengusMask.class, priority = 1100, remap = false)
abstract class ProgressionMaskMixin extends com.shatteredpixel.shatteredpixeldungeon.items.Item {
    @Inject(method = "execute", at = @At(value = "NEW", target =
            "com/shatteredpixel/shatteredpixeldungeon/windows/WndChooseSubclass"), cancellable = true)
    private void spdBridge$subclassPrompt(Hero hero, String action, CallbackInfo ci) {
        if (HeroProgression.chooseSubclass((TengusMask) (Object) this, hero)) ci.cancel();
    }

    @Inject(method = "choose", at = @At("RETURN"))
    private void spdBridge$subclassChosen(HeroSubClass chosen, CallbackInfo ci) {
        if (HeroProgression.isSlot(chosen)) HeroProgression.onChoose(curUser);
        else ((HeroProgression.SubclassHolder) curUser).spdBridge$subclassId(null);
    }
}

@Mixin(value = KingsCrown.class, priority = 1100, remap = false)
abstract class ProgressionCrownMixin {
    @Inject(method = "execute", at = @At(value = "NEW", target =
            "com/shatteredpixel/shatteredpixeldungeon/windows/WndChooseAbility"), cancellable = true)
    private void spdBridge$crownPrompt(Hero hero, String action, CallbackInfo ci) {
        if (HeroProgression.chooseAbility((KingsCrown) (Object) this, hero.belongings.armor(), hero)) ci.cancel();
    }
}

@Mixin(value = ClassArmor.class, priority = 1100, remap = false)
abstract class ProgressionClassArmorMixin {
    @Inject(method = "execute", at = @At(value = "NEW", target =
            "com/shatteredpixel/shatteredpixeldungeon/windows/WndChooseAbility"), cancellable = true)
    private void spdBridge$armorPrompt(Hero hero, String action, CallbackInfo ci) {
        if (HeroProgression.chooseAbility(null, (ClassArmor) (Object) this, hero)) ci.cancel();
    }

    @Redirect(method = "upgrade", at = @At(value = "FIELD",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;heroClass:Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroClass;"))
    private static HeroClass spdBridge$classArmorBase(Hero hero) { return HeroArchetypes.base(hero); }
}

@Mixin(value = HeroIcon.class, remap = false)
abstract class ProgressionHeroIconMixin {
    @Inject(method = "<init>(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/abilities/ArmorAbility;)V", at = @At("RETURN"))
    private void spdBridge$abilityIcon(ArmorAbility ability, CallbackInfo ci) {
        if (!(ability instanceof RegisteredArmorAbility)) return;
        Image art = ((RegisteredArmorAbility) ability).artwork();
        if (art != null) {
            HeroIcon icon = (HeroIcon) (Object) this;
            icon.copy(art);
            icon.scale.set(art.scale);
        }
    }
}
