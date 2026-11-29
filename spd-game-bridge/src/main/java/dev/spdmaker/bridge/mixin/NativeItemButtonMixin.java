package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.ui.InventorySlot;
import dev.spdmaker.bridge.GameEvents;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Dispatch before virtual Item.execute so subclass overrides cannot run on the mirror. */
@Mixin(targets = {"com.shatteredpixel.shatteredpixeldungeon.windows.WndUseItem$1",
        "com.shatteredpixel.shatteredpixeldungeon.ui.RightClickMenu$3"}, remap = false)
abstract class NativeItemButtonMixin {
    @Redirect(method = "onClick()V", at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;execute(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;Ljava/lang/String;)V"))
    private void spdBridge$sendAction(Item item, Hero hero, String action) {
        if (!NativePlay.useItem(item, hero, action) && GameEvents.use(item, hero, action)) item.execute(hero, action);
    }
}

/** A repeat click in the desktop pane must not send a cell to an old (or the default move) listener. */
@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.ui.InventoryPane$InventoryPaneSlot", remap = false)
abstract class NativeInventoryAimMixin {
    @Inject(method = "onClick()V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/ui/QuickSlotButton;autoAim(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;)I"), cancellable = true)
    private void spdBridge$repeatGrantedAim(CallbackInfo ci) {
        if (!NativePlay.roomRender()) return;
        Item item = ((InventorySlot) (Object) this).item();
        if (item != null && NativePlay.opensItemAim(item, item.defaultAction())) {
            NativePlay.useItem(item, Dungeon.hero, item.defaultAction());
            ci.cancel();
        }
    }
}
