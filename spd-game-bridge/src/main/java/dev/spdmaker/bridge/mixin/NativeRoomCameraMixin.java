package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Visual;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RoomStepTweener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Camera.class, remap = false)
abstract class NativeRoomCameraMixin {
    @Shadow private Visual followTarget;
    @Shadow private float panIntensity;
    @Unique private float spdBridge$followAlpha;

    @Redirect(method = "update()V", at = @At(value = "INVOKE", target = "Ljava/lang/Math;min(FF)F", ordinal = 0),
            require = 1, allow = 1)
    private float spdBridge$roomFollowX(float max, float vanilla) {
        spdBridge$followAlpha = Camera.main == (Object) this && NativePlay.active() && Dungeon.hero != null
                && followTarget != null && followTarget == Dungeon.hero.sprite
                ? RoomStepTweener.cameraFollowAlpha(panIntensity) : Math.min(max, vanilla);
        return spdBridge$followAlpha;
    }

    @Redirect(method = "update()V", at = @At(value = "INVOKE", target = "Ljava/lang/Math;min(FF)F", ordinal = 1),
            require = 1, allow = 1)
    private float spdBridge$roomFollowY(float max, float vanilla) { return spdBridge$followAlpha; }
}
