package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.ui.StyledButton;
import com.watabou.noosa.Image;
import dev.spdmaker.bridge.HeroArchetypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.scenes.HeroSelectScene$HeroBtn", remap = false)
abstract class HeroSelectButtonMixin extends StyledButton {
    @Shadow private HeroClass cl;

    protected HeroSelectButtonMixin(Chrome.Type type, String label) {
        super(type, label);
    }

    @Redirect(method = "<init>", at = @At(value = "NEW", target = "(Ljava/lang/Object;IIII)Lcom/watabou/noosa/Image;"))
    private Image spdBridge$starterIcon(Object texture, int x, int y, int width, int height) {
        return HeroArchetypes.isSlot(cl) ? HeroArchetypes.starterIcon() : new Image(texture, x, y, width, height);
    }

    @Override
    protected String hoverText() {
        return HeroArchetypes.isSlot(cl) ? Messages.titleCase(cl.title()) : super.hoverText();
    }
}
