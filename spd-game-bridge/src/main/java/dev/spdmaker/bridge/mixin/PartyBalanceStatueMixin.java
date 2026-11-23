package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Statue;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import dev.spdmaker.bridge.PartyBalance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Statue.class, remap = false)
abstract class PartyBalanceStatueMixin {
    @Redirect(method = "die", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/levels/Level;drop(Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;I)Lcom/shatteredpixel/shatteredpixeldungeon/items/Heap;"))
    private Heap spdBridge$shareWeapon(Level level, Item weapon, int cell) {
        return ((Statue) (Object) this).landmark() == null ? level.drop(weapon, cell) : PartyBalance.dropReward(level, weapon, cell);
    }
}
