package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.levels.HallsLevel;
import dev.spdmaker.bridge.PartyBalance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = HallsLevel.class, remap = false)
abstract class PartyBalanceHallsMixin {
    @Redirect(method = "create", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/levels/HallsLevel;addItemToSpawn(Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;)V"), require = 2)
    private void spdBridge$markTorchSupply(HallsLevel level, Item torch) {
        level.addItemToSpawn(PartyBalance.allot(torch));
    }
}
