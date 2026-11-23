package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.ui.QuickSlotButton;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.ui.Toolbar$1$1", remap = false)
abstract class NativeQuickSlotRadialMixin {
    @Redirect(method = "onSelect(IZ)V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;execute(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;)V"))
    private void spdBridge$openRoomSlot(Item item, Hero hero, int slot, boolean alt) {
        if (NativePlay.active()) NativePlay.quickslot(slot);
        else item.execute(hero);
    }

    @Redirect(method = "onSelect(IZ)V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/ui/QuickSlotButton;useTargeting(I)V"))
    private void spdBridge$waitForRoomPrompt(int slot) {
        if (!NativePlay.active()) QuickSlotButton.useTargeting(slot);
    }
}
