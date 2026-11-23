package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.RatKing;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Sheep;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.SideNpcRoomInteractions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Sheep.class, remap = false)
abstract class AuthoritySheepInteractionMixin {
    @Inject(method = "interact", at = @At("HEAD"), cancellable = true)
    private void spdBridge$validateInteraction(Char customer, CallbackInfoReturnable<Boolean> cir) {
        // Valid interactions use vanilla's turn cost, bestiary entry, bleat and woolly-bomb expiry.
        if (Authority.active() && !SideNpcRoomInteractions.inReach(Dungeon.level, (Sheep) (Object) this, customer)) {
            cir.setReturnValue(false);
        }
    }
}

@Mixin(value = RatKing.class, remap = false)
abstract class AuthorityRatKingInteractionMixin {
    @Inject(method = "interact", at = @At("HEAD"), cancellable = true)
    private void spdBridge$interact(Char customer, CallbackInfoReturnable<Boolean> cir) {
        if (Authority.active()) {
            cir.setReturnValue(SideNpcRoomInteractions.ratKing((RatKing) (Object) this, customer));
        }
    }
}
