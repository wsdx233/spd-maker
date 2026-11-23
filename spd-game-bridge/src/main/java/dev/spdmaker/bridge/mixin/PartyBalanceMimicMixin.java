package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mimic;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import dev.spdmaker.bridge.PartyBalance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Mimic.class, remap = false)
abstract class PartyBalanceMimicMixin {
    @Inject(method = "spawnAt(ILjava/lang/Class;Z[Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;)Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/Mimic;",
            at = @At("RETURN"))
    private static void spdBridge$stockPartyMimic(int pos, Class<?> type, boolean useDecks, Item[] contents,
                                                  CallbackInfoReturnable<Mimic> cir) {
        PartyBalance.stockMimic(cir.getReturnValue());
    }
}
