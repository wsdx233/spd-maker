package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import dev.spdmaker.bridge.FloorRoutes;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RegisteredLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Dungeon.class, remap = false)
abstract class FloorDungeonMixin {
    @Inject(method = "newLevel()Lcom/shatteredpixel/shatteredpixeldungeon/levels/Level;", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$newRegisteredFloor(CallbackInfoReturnable<Level> cir) {
        var floor = FloorRoutes.at(Dungeon.depth, Dungeon.branch);
        if (floor != null) cir.setReturnValue(FloorRoutes.generate(floor));
    }

    @Inject(method = "newLevel()Lcom/shatteredpixel/shatteredpixeldungeon/levels/Level;", at = @At("RETURN"))
    private static void spdBridge$decorateNewFloor(CallbackInfoReturnable<Level> cir) {
        FloorRoutes.decorate(cir.getReturnValue());
    }

    @Inject(method = "loadLevel(I)Lcom/shatteredpixel/shatteredpixeldungeon/levels/Level;", at = @At("RETURN"))
    private static void spdBridge$decorateRestoredFloor(int slot, CallbackInfoReturnable<Level> cir) {
        FloorRoutes.decorate(cir.getReturnValue());
    }

    @Inject(method = "bossLevel(I)Z", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$registeredBoss(int depth, CallbackInfoReturnable<Boolean> cir) {
        if (depth == Dungeon.depth && Dungeon.level instanceof RegisteredLevel) {
            cir.setReturnValue(((RegisteredLevel) Dungeon.level).registeredBossFloor());
            return;
        }
        var floor = FloorRoutes.at(depth, Dungeon.branch);
        if (floor != null) cir.setReturnValue(FloorRoutes.isBoss(floor.getValue(), depth));
        else if (Dungeon.branch >= 2) cir.setReturnValue(false);
    }

    @Inject(method = "seedForDepth(II)J", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$customDepthSeed(int depth, int branch, CallbackInfoReturnable<Long> cir) {
        if (branch >= 2 || depth > 30) cir.setReturnValue(FloorRoutes.customSeed(Dungeon.seed, depth, branch));
    }

    @Inject(method = "switchLevel(Lcom/shatteredpixel/shatteredpixeldungeon/levels/Level;I)V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/Dungeon;observe()V"))
    private static void spdBridge$enterRegisteredFloor(Level level, int pos, CallbackInfo ci) {
        if (level instanceof RegisteredLevel && !NativePlay.active()) ((RegisteredLevel) level).entered(Dungeon.hero);
    }
}
