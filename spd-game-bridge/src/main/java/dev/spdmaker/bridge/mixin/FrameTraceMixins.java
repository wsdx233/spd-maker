package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.tiles.FogOfWar;
import com.watabou.glwrap.Vertexbuffer;
import dev.spdmaker.bridge.FrameTrace;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = FogOfWar.class, remap = false)
abstract class FrameTraceFogMixin {
    @Inject(method = "updateTexture([Z[Z[Z)V", at = @At("HEAD"))
    private void spdBridge$fogUpdateStart(CallbackInfo ci) {
        FrameTrace.add(FrameTrace.Value.FOG_UPDATES, 1);
        FrameTrace.open(FrameTrace.Phase.FOG_TEXTURE);
    }

    @Inject(method = "updateTexture([Z[Z[Z)V", at = @At("RETURN"))
    private void spdBridge$fogUpdateEnd(CallbackInfo ci) { FrameTrace.close(FrameTrace.Phase.FOG_TEXTURE); }
}

@Mixin(value = Vertexbuffer.class, remap = false)
abstract class FrameTraceVboMixin {
    @Shadow private int updateStart, updateEnd;

    // Only enter after the no-dirty-data early return. Count buffer uploads, not draws.
    @Inject(method = "updateGLData()V", at = @At(value = "INVOKE", target = "Lcom/watabou/glwrap/Vertexbuffer;bind()V"))
    private void spdBridge$vboUploadStart(CallbackInfo ci) {
        if (!FrameTrace.sampling()) return;
        FrameTrace.add(FrameTrace.Value.VBO_UPLOADS, 1);
        FrameTrace.add(FrameTrace.Value.VBO_BYTES, (updateEnd - updateStart) * Float.BYTES);
        FrameTrace.open(FrameTrace.Phase.VBO_UPLOAD);
    }

    @Inject(method = "updateGLData()V", at = @At("TAIL"))
    private void spdBridge$vboUploadEnd(CallbackInfo ci) { FrameTrace.close(FrameTrace.Phase.VBO_UPLOAD); }
}
