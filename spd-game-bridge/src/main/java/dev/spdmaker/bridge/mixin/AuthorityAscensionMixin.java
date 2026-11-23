package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.AscensionChallenge;
import dev.spdmaker.bridge.RoomAscension;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = AscensionChallenge.class, remap = false)
abstract class AuthorityAscensionMixin implements RoomAscension.Access {
    @Shadow public abstract void onLevelSwitch();
    @Unique private boolean spdBridge$skipSharedReset;

    @Override public void authorityOnLevelSwitch(boolean prepareFloor) {
        spdBridge$skipSharedReset = !prepareFloor;
        try {
            onLevelSwitch();
        } finally {
            spdBridge$skipSharedReset = false;
        }
    }

    // Vanilla has already applied the hero's curse stacks. Do not reset doors, mobs or
    // shopkeepers again when another hero reaches the same prepared floor.
    @Inject(method = "onLevelSwitch", at = @At(value = "FIELD", ordinal = 0, target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/Dungeon;level:Lcom/shatteredpixel/shatteredpixeldungeon/levels/Level;"),
            cancellable = true, require = 1, allow = 1)
    private void spdBridge$prepareOnlyOnce(CallbackInfo ci) {
        if (spdBridge$skipSharedReset) ci.cancel();
    }
}
