package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import dev.spdmaker.bridge.GameEvents;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Dispatch before virtual Item.execute so subclass overrides cannot run on the mirror. */
@Mixin(targets = {"com.shatteredpixel.shatteredpixeldungeon.windows.WndUseItem$1",
        "com.shatteredpixel.shatteredpixeldungeon.ui.RightClickMenu$3"}, remap = false)
abstract class NativeItemButtonMixin {
    @Redirect(method = "onClick()V", at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;execute(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;Ljava/lang/String;)V"))
    private void spdBridge$sendAction(Item item, Hero hero, String action) {
        if (!NativePlay.useItem(item, hero, action) && GameEvents.use(item, hero, action)) item.execute(hero, action);
    }
}
