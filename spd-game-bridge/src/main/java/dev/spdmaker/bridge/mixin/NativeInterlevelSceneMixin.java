package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.scenes.InterlevelScene;
import com.watabou.noosa.Game;
import com.watabou.noosa.Scene;
import com.watabou.utils.DeviceCompat;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Reuse vanilla loading artwork and fades, never the worker that loads or saves a solo run. */
@Mixin(value = InterlevelScene.class, remap = false)
abstract class NativeInterlevelSceneMixin {
    @Redirect(method = "create", at = @At(value = "INVOKE", target = "Ljava/lang/Thread;start()V"))
    private void spdBridge$startSoloWorker(Thread worker) {
        if (!NativePlay.interlevelActive()) worker.start();
    }

    @Redirect(method = "create", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/Dungeon;depth:I"))
    private int spdBridge$splashDepth() {
        return NativePlay.interlevelActive() ? NativePlay.interlevelDepth() : Dungeon.depth;
    }

    @Redirect(method = "create", at = @At(value = "INVOKE", target =
            "Lcom/watabou/utils/DeviceCompat;isDebug()Z", ordinal = 0))
    private boolean spdBridge$keepRoomFade() {
        return !NativePlay.interlevelActive() && DeviceCompat.isDebug();
    }

    @Inject(method = "update", at = @At("HEAD"))
    private void spdBridge$tickRoom(CallbackInfo ci) {
        if (NativePlay.interlevelActive()) NativePlay.controller().updateInterlevel();
    }

    // A story dialog in the middle of a synchronized room cannot gate resuming play.
    @Redirect(method = "create", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/Statistics;deepestFloor:I", ordinal = 1))
    private int spdBridge$skipBlockingStory() {
        return NativePlay.interlevelActive() ? NativePlay.interlevelDepth() : Statistics.deepestFloor;
    }

    @Redirect(method = "update", at = @At(value = "INVOKE", target =
            "Lcom/watabou/noosa/Game;switchScene(Ljava/lang/Class;)V"))
    private void spdBridge$openAuthoritativeFloor(Class<? extends Scene> scene) {
        if (!NativePlay.finishInterlevel()) Game.switchScene(scene);
    }
}
