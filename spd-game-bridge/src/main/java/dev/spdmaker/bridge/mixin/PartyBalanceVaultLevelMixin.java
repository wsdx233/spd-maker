package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.levels.VaultLevel;
import dev.spdmaker.bridge.PartyBalance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = VaultLevel.class, remap = false)
abstract class PartyBalanceVaultLevelMixin {
    @Inject(method = {"createEquipment", "createConsumabe"}, at = @At("RETURN"))
    private void spdBridge$allotVaultEquipment(int tier, CallbackInfoReturnable<Item> cir) {
        // Explicitly generated prizes, not solver items, tokens, or the final export choice.
        PartyBalance.allot(cir.getReturnValue());
    }
}
