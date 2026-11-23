package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import dev.spdmaker.bridge.PartyBalance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Level.class, remap = false)
abstract class PartyBalanceLevelMixin {
    @Redirect(method = "create", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/levels/Level;addItemToSpawn(Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;)V"), require = 8)
    private void spdBridge$markCoreSupply(Level level, Item item) {
        // Level.create makes the native scheduling decisions and updates the native quota counters.
        level.addItemToSpawn(PartyBalance.allot(item));
    }

    @Redirect(method = "drop", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/items/Heap;drop(Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;)V"), require = 2)
    private void spdBridge$placePartyReward(Heap heap, Item item) {
        // Terminal placement only, after the locked-chest reroute (if any).
        PartyBalance.place((Level) (Object) this, heap, item);
    }
}
