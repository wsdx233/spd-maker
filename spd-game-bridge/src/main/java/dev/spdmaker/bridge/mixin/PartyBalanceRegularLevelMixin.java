package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.levels.RegularLevel;
import dev.spdmaker.bridge.PartyBalance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = RegularLevel.class, remap = false)
abstract class PartyBalanceRegularLevelMixin {
    @Redirect(method = "createItems", at = @At(value = "INVOKE", ordinal = 0, target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/items/Generator;random()Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;"))
    private Item spdBridge$markOrdinaryGroundLoot() {
        // Share the native roll without needing more spawn cells, keys, or mimics on cramped floors.
        return PartyBalance.allot(Generator.random());
    }
}
