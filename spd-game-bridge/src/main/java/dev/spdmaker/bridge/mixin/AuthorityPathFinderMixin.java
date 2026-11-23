package dev.spdmaker.bridge.mixin;

import com.watabou.utils.PathFinder;
import dev.spdmaker.bridge.Authority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PathFinder.class, remap = false)
abstract class AuthorityPathFinderMixin {
    @Shadow private static int width;
    @Shadow private static int size;
    @Shadow public static int[] distance;
    @Shadow private static int[] maxVal;
    @Shadow private static int[] queue;
    @Shadow private static boolean[] goals;
    @Shadow private static boolean[] queued;
    @Shadow private static int[] dir;
    @Shadow private static int[] dirLR;
    @Shadow public static int[] NEIGHBOURS4;
    @Shadow public static int[] NEIGHBOURS8;
    @Shadow public static int[] NEIGHBOURS9;
    @Shadow public static int[] CIRCLE4;
    @Shadow public static int[] CIRCLE8;

    @Inject(method = "setMapSize(II)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$swapPathfinder(int w, int h, CallbackInfo ci) {
        Authority.PathState state = Authority.pathExchange();
        if (state == null) return;
        int oldWidth = width, oldSize = size;
        int[] oldDistance = distance, oldMaxVal = maxVal, oldQueue = queue;
        boolean[] oldGoals = goals, oldQueued = queued;
        int[] oldDir = dir, oldDirLR = dirLR;
        int[] oldN4 = NEIGHBOURS4, oldN8 = NEIGHBOURS8, oldN9 = NEIGHBOURS9;
        int[] oldC4 = CIRCLE4, oldC8 = CIRCLE8;
        width = state.width;
        size = state.size;
        distance = state.distance;
        maxVal = state.maxVal;
        queue = state.queue;
        goals = state.goals;
        queued = state.queued;
        dir = state.dir;
        dirLR = state.dirLR;
        NEIGHBOURS4 = state.neighbours4;
        NEIGHBOURS8 = state.neighbours8;
        NEIGHBOURS9 = state.neighbours9;
        CIRCLE4 = state.circle4;
        CIRCLE8 = state.circle8;
        state.width = oldWidth;
        state.size = oldSize;
        state.distance = oldDistance;
        state.maxVal = oldMaxVal;
        state.queue = oldQueue;
        state.goals = oldGoals;
        state.queued = oldQueued;
        state.dir = oldDir;
        state.dirLR = oldDirLR;
        state.neighbours4 = oldN4;
        state.neighbours8 = oldN8;
        state.neighbours9 = oldN9;
        state.circle4 = oldC4;
        state.circle8 = oldC8;
        ci.cancel();
    }
}
