package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.SkeletonKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Arrays;

@Mixin(value = SkeletonKey.KeyReplacementTracker.class, remap = false)
abstract class FloorKeyTrackerMixin {
    @Shadow public int[] ironKeysNeeded;
    @Shadow public int[] goldenKeysNeeded;
    @Shadow public int[] crystalKeysNeeded;

    @Inject(method = {"setupKeysForDepth", "clearDepth", "processIronLockOpened", "processGoldLockOpened",
            "processCrystalLockOpened", "processExcessKeys"}, at = @At("HEAD"))
    private void spdBridge$ensureDepthCapacity(CallbackInfo ci) {
        int required = Dungeon.depth + 1;
        if (required <= 0) return;
        ironKeysNeeded = spdBridge$grow(ironKeysNeeded, required);
        goldenKeysNeeded = spdBridge$grow(goldenKeysNeeded, required);
        crystalKeysNeeded = spdBridge$grow(crystalKeysNeeded, required);
    }

    @Unique private static int[] spdBridge$grow(int[] counts, int length) {
        if (counts.length >= length) return counts;
        int[] expanded = Arrays.copyOf(counts, length);
        Arrays.fill(expanded, counts.length, length, -1);
        return expanded;
    }
}
