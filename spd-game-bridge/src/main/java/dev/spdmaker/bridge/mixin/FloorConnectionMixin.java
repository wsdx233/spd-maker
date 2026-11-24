package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.connection.ConnectionRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.connection.TunnelRoom;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ConnectionRoom.class, remap = false)
abstract class FloorConnectionMixin {
    @Inject(method = "createRoom", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$extendedDepthTunnel(CallbackInfoReturnable<ConnectionRoom> cir) {
        // The native depth-indexed palette ends at 26. Do not index it for extension floors.
        if (Dungeon.depth > 26) cir.setReturnValue(new TunnelRoom());
    }
}
