package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import org.spongepowered.asm.mixin.injection.Redirect;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.bridge.NativeHeroSelect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.scenes.HeroSelectScene$HeroBtn", remap = false)
abstract class NativeHeroSelectButtonMixin {
    @Redirect(method = {"update()V", "onClick()V"}, at = @At(value = "FIELD", opcode = 178, target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/GamesInProgress;selectedClass:Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroClass;"))
    private HeroClass spdBridge$roomSelection() {
        return NativeHeroSelect.selectedClass();
    }

    @Redirect(method = {"update()V", "onClick()V"}, at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroClass;isUnlocked()Z"))
    private boolean spdBridge$roomClassAvailable(HeroClass heroClass) {
        return NativeHeroSelect.active() ? HeroArchetypes.roomSlot(heroClass) >= 0 : heroClass.isUnlocked();
    }
}
