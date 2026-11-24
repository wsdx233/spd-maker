package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Belongings;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.watabou.utils.Bundle;
import dev.spdmaker.bridge.ActiveSkillState;
import dev.spdmaker.bridge.MirrorBundles;
import dev.spdmaker.bridge.ModDataComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Hero.class, remap = false)
abstract class HeroDataMixin implements ModDataComponent.Holder, ActiveSkillState.Holder {
    @Unique private ModDataComponent spdBridge$data;
    @Unique private ActiveSkillState spdBridge$skills;

    @Override public ActiveSkillState spdBridge$activeSkillState() {
        if (spdBridge$skills == null) spdBridge$skills = new ActiveSkillState();
        return spdBridge$skills;
    }

    @Override public ModDataComponent spdBridge$modData() {
        if (spdBridge$data == null) spdBridge$data = new ModDataComponent();
        return spdBridge$data;
    }

    @Redirect(method = "storeInBundle(Lcom/watabou/utils/Bundle;)V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Belongings;storeInBundle(Lcom/watabou/utils/Bundle;)V"))
    private void spdBridge$storeData(Belongings belongings, Bundle bundle) {
        // The room publishes the same vanilla belongings fields in their own segment.
        if (!MirrorBundles.capturing()) belongings.storeInBundle(bundle);
        if (spdBridge$data != null) spdBridge$data.store(bundle);
        if (spdBridge$skills != null) spdBridge$skills.store(bundle);
    }

    @Redirect(method = "restoreFromBundle(Lcom/watabou/utils/Bundle;)V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Belongings;restoreFromBundle(Lcom/watabou/utils/Bundle;)V"))
    private void spdBridge$restoreData(Belongings belongings, Bundle bundle) {
        belongings.restoreFromBundle(bundle);
        spdBridge$modData().restore(bundle);
        spdBridge$activeSkillState().restore(bundle);
    }
}
