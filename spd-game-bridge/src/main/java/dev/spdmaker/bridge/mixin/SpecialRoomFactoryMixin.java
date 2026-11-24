package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.SpecialRoom;
import dev.spdmaker.bridge.RoomGeneration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SpecialRoom.class, remap = false)
abstract class SpecialRoomFactoryMixin {
    // Only the ordinary branch reaches this call. Required PitRoom and LaboratoryRoom still win.
    @Inject(method = "createRoom()Lcom/shatteredpixel/shatteredpixeldungeon/levels/rooms/special/SpecialRoom;",
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/Dungeon;bossLevel(I)Z"),
            cancellable = true)
    private static void spdBridge$ordinarySpecial(CallbackInfoReturnable<SpecialRoom> cir) {
        SpecialRoom room = RoomGeneration.customSpecial();
        if (room != null) cir.setReturnValue(room);
    }
}
