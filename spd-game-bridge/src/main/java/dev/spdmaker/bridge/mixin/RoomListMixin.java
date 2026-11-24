package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.levels.RegularLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.Room;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.secret.SecretRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.standard.StandardRoom;
import dev.spdmaker.bridge.FloorRoutes;
import dev.spdmaker.bridge.RoomGeneration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

@Mixin(value = RegularLevel.class, remap = false)
abstract class RoomListMixin implements RoomGeneration.RoomList {
    @Shadow protected ArrayList<Room> rooms;
    @Shadow protected abstract ArrayList<Room> initRooms();

    @Override public List<Room> spdBridge$generatedRooms() { return rooms; }

    @Redirect(method = "build()Z", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/levels/RegularLevel;initRooms()Ljava/util/ArrayList;"))
    private ArrayList<Room> spdBridge$selectRooms(RegularLevel ignored) {
        ArrayList<Room> result = RoomGeneration.selectRooms(this::initRooms);
        FloorRoutes.addEntryRooms(result);
        return result;
    }

    @Redirect(method = "initRooms()Ljava/util/ArrayList;", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/levels/rooms/standard/StandardRoom;createRoom()Lcom/shatteredpixel/shatteredpixeldungeon/levels/rooms/standard/StandardRoom;"))
    private StandardRoom spdBridge$standardRoom() {
        return RoomGeneration.standard(StandardRoom::createRoom);
    }

    @Redirect(method = "initRooms()Ljava/util/ArrayList;", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/levels/rooms/secret/SecretRoom;createRoom()Lcom/shatteredpixel/shatteredpixeldungeon/levels/rooms/secret/SecretRoom;"))
    private SecretRoom spdBridge$secretRoom() {
        return RoomGeneration.secret(SecretRoom::createRoom);
    }

    @Inject(method = "build()Z", at = @At("RETURN"))
    private void spdBridge$paintCustomRooms(CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue()) RoomGeneration.paintSelected((RegularLevel) (Object) this, rooms);
    }
}
