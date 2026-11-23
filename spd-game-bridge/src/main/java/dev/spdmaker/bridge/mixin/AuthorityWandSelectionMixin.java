package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.CursedWand;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.watabou.utils.Callback;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.WandImpact;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand$1", remap = false)
abstract class AuthorityWandSelectionMixin {
    @Redirect(method = "onSelect", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/items/wands/Wand;fx(Lcom/shatteredpixel/shatteredpixeldungeon/mechanics/Ballistica;Lcom/watabou/utils/Callback;)V"))
    private void spdBridge$nativeWandFx(Wand wand, Ballistica bolt, Callback impact) {
        if (!Authority.active()) {
            wand.fx(bolt, impact);
            return;
        }
        Wand previous = WandImpact.bind(wand);
        try {
            wand.fx(bolt, impact);
        } finally {
            WandImpact.bind(previous);
        }
    }

    @Redirect(method = "onSelect", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/items/wands/CursedWand;cursedZap(Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;Lcom/shatteredpixel/shatteredpixeldungeon/mechanics/Ballistica;Lcom/watabou/utils/Callback;)V"))
    private void spdBridge$nativeCursedWandFx(Item origin, Char user, Ballistica bolt, Callback impact) {
        if (!Authority.active()) {
            CursedWand.cursedZap(origin, user, bolt, impact);
            return;
        }
        Wand previous = WandImpact.bind((Wand) origin);
        try {
            CursedWand.cursedZap(origin, user, bolt, impact);
        } finally {
            WandImpact.bind(previous);
        }
    }
}
