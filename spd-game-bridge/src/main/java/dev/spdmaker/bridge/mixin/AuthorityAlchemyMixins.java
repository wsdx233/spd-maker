package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroAction;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.AlchemistsToolkit;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.trinkets.Trinket;
import com.shatteredpixel.shatteredpixeldungeon.items.trinkets.TrinketCatalyst;
import com.watabou.noosa.Scene;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomAlchemy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;

@Mixin(value = Hero.class, remap = false)
abstract class AuthorityAlchemyPotMixin {
    // Preserve native movement, ready(), and the cursed-toolkit check before opening the prompt.
    @Inject(method = "actAlchemy", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/scenes/AlchemyScene;clearToolkit()V"), cancellable = true)
    private void spdBridge$openPot(HeroAction.Alchemy action, CallbackInfoReturnable<Boolean> cir) {
        if (!Authority.active()) return;
        RoomAlchemy.openPot((Hero) (Object) this, action.dst);
        cir.setReturnValue(false);
    }
}

@Mixin(value = AlchemistsToolkit.class, remap = false)
abstract class AuthorityAlchemyToolkitMixin extends Artifact {
    @Inject(method = "execute", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/scenes/AlchemyScene;assignToolkit(Lcom/shatteredpixel/shatteredpixeldungeon/items/artifacts/AlchemistsToolkit;)V"), cancellable = true)
    private void spdBridge$openToolkit(Hero hero, String action, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomAlchemy.openToolkit(hero, (AlchemistsToolkit) (Object) this);
        ci.cancel();
    }

    @Inject(method = "execute", at = @At("HEAD"), cancellable = true)
    private void spdBridge$upgradeToolkit(Hero hero, String action, CallbackInfo ci) {
        if (!Authority.active() || !AlchemistsToolkit.AC_ENERGIZE.equals(action)) return;
        RoomAlchemy.upgradeToolkit(hero, (AlchemistsToolkit) (Object) this, levelCap);
        ci.cancel();
    }
}

@Mixin(value = TrinketCatalyst.class, remap = false)
abstract class AuthorityAlchemyCatalystMixin implements RoomAlchemy.CatalystAccess {
    @Shadow private ArrayList<Trinket> rolledTrinkets;

    @Override public ArrayList<Trinket> authorityTrinkets() { return rolledTrinkets; }
}

@Mixin(value = Scroll.ScrollToStone.class, remap = false)
abstract class AuthorityAlchemyScrollMixin {
    // Conversion identifies a scroll directly when no solo AlchemyScene is present.
    @Redirect(method = "brew", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/ShatteredPixelDungeon;scene()Lcom/watabou/noosa/Scene;"))
    private Scene spdBridge$excludeSoloScene() {
        return Authority.active() ? null : ShatteredPixelDungeon.scene();
    }
}
