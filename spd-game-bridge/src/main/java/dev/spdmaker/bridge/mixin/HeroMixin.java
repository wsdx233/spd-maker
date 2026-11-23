package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.watabou.utils.Bundle;
import dev.spdmaker.bridge.HeroArchetypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Hero.class, remap = false)
abstract class HeroMixin {
    @Unique private String spdBridge$retainedHeroId;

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
