package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.GamesInProgress;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import dev.spdmaker.api.hero.HeroSpec;
import com.watabou.utils.Bundle;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.bridge.HeroActions;
import dev.spdmaker.bridge.HeroProgression;
import dev.spdmaker.api.Names;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Hero.class, remap = false)
abstract class HeroMixin implements HeroArchetypes.Identity, HeroArchetypes.StartingStats, HeroActions.Initializable {
    @Shadow private int attackSkill;
    @Shadow private int defenseSkill;
    @Shadow public HeroClass heroClass;
    @Shadow public HeroSubClass subClass;
    @Unique private String spdBridge$retainedHeroId;
    @Unique private boolean spdBridge$initPending;

    @Override public void spdBridge$markInit() { spdBridge$initPending = true; }
    @Override public boolean spdBridge$takeInit() {
        boolean pending = spdBridge$initPending;
        spdBridge$initPending = false;
        return pending;
    }

    @Override public String spdBridge$heroId() { return spdBridge$retainedHeroId; }
    @Override public void spdBridge$heroId(String id) { spdBridge$retainedHeroId = id; }

    @Override public void spdBridge$startingSkills(HeroSpec.Stats stats) {
        attackSkill = stats.attackSkill;
        defenseSkill = stats.defenseSkill;
    }

    @ModifyConstant(method = "updateHT", constant = @Constant(intValue = 20))
    private int spdBridge$baseHp(int vanilla) {
        HeroSpec spec = HeroArchetypes.spec((Hero) (Object) this);
        return spec == null ? vanilla : spec.stats.baseHp;
    }

    @ModifyConstant(method = "updateHT", constant = @Constant(intValue = 5))
    private int spdBridge$healthGrowth(int vanilla) {
        HeroSpec spec = HeroArchetypes.spec((Hero) (Object) this);
        return spec == null ? vanilla : spec.stats.hpPerLevel;
    }

    @Inject(method = "speed()F", at = @At("RETURN"), cancellable = true)
    private void spdBridge$customSpeed(CallbackInfoReturnable<Float> cir) {
        HeroSpec spec = HeroArchetypes.spec((Hero) (Object) this);
        if (spec != null && spec.stats.speed != 1) cir.setReturnValue(cir.getReturnValueF() * spec.stats.speed);
    }

    @Inject(method = "className", at = @At("HEAD"), cancellable = true)
    private void spdBridge$boundClassName(CallbackInfoReturnable<String> cir) {
        if (HeroArchetypes.isSlot(heroClass) && spdBridge$retainedHeroId != null
                && (subClass == null || subClass == HeroSubClass.NONE)) {
            cir.setReturnValue(HeroArchetypes.name(spdBridge$retainedHeroId));
        }
    }

    @Inject(method = "preview", at = @At("HEAD"))
    private static void spdBridge$previewId(GamesInProgress.Info info, Bundle bundle, CallbackInfo ci) {
        ((HeroArchetypes.Identity) info).spdBridge$heroId(HeroArchetypes.savedId(bundle));
        String subclass = bundle.getString(HeroProgression.SUBCLASS_KEY);
        ((HeroProgression.SubclassHolder) (Object) info).spdBridge$subclassId(Names.isQualifiedId(subclass) ? subclass : null);
    }

    @Redirect(method = "storeInBundle(Lcom/watabou/utils/Bundle;)V",
            at = @At(value = "INVOKE", target = "Lcom/watabou/utils/Bundle;put(Ljava/lang/String;Ljava/lang/Enum;)V", ordinal = 0))
    private void spdBridge$storeClass(Bundle bundle, String key, Enum<?> heroClass) {
        HeroArchetypes.storeClass(bundle, key, (HeroClass) heroClass, spdBridge$retainedHeroId);
    }

    @Redirect(method = "restoreFromBundle(Lcom/watabou/utils/Bundle;)V",
            at = @At(value = "INVOKE", target = "Lcom/watabou/utils/Bundle;getEnum(Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/Enum;", ordinal = 0))
    private Enum<?> spdBridge$restoreClass(Bundle bundle, String key, Class<HeroClass> type) {
        spdBridge$retainedHeroId = HeroArchetypes.savedId(bundle);
        return HeroArchetypes.restoreClass(bundle.getEnum(key, type), spdBridge$retainedHeroId);
    }

    @Redirect(method = "preview(Lcom/shatteredpixel/shatteredpixeldungeon/GamesInProgress$Info;Lcom/watabou/utils/Bundle;)V",
            at = @At(value = "INVOKE", target = "Lcom/watabou/utils/Bundle;getEnum(Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/Enum;", ordinal = 0))
    private static Enum<?> spdBridge$previewClass(Bundle bundle, String key, Class<HeroClass> type) {
        return HeroArchetypes.restoreClass(bundle.getEnum(key, type), HeroArchetypes.savedId(bundle));
    }
}

@Mixin(value = GamesInProgress.Info.class, remap = false)
abstract class HeroSaveInfoMixin implements HeroArchetypes.Identity, HeroProgression.SubclassHolder {
    @Unique private String spdBridge$heroId;
    @Unique private String spdBridge$subclassId;

    @Override public String spdBridge$heroId() { return spdBridge$heroId; }
    @Override public void spdBridge$heroId(String id) { spdBridge$heroId = id; }
    @Override public String spdBridge$subclassId() { return spdBridge$subclassId; }
    @Override public void spdBridge$subclassId(String id) { spdBridge$subclassId = id; }
}
