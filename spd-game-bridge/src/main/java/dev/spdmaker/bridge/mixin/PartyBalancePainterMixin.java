package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.painters.RegularPainter;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.Room;
import dev.spdmaker.bridge.PartyBalance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = RegularPainter.class, remap = false)
abstract class PartyBalancePainterMixin {
    @Redirect(method = "paint", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/levels/rooms/Room;paint(Lcom/shatteredpixel/shatteredpixeldungeon/levels/Level;)V"))
    private void spdBridge$paintPartyPrizes(Room room, Level level) {
        PartyBalance.paint(room, level);
    }
}
