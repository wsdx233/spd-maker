package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.shatteredpixel.shatteredpixeldungeon.scenes.InterlevelScene;
import dev.spdmaker.bridge.FloorRoutes;
import dev.spdmaker.bridge.RegisteredLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = InterlevelScene.class, remap = false)
abstract class FloorInterlevelMixin {
    @Redirect(method = {"descend()V", "ascend()V"}, at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/levels/Level;getTransition(Lcom/shatteredpixel/shatteredpixeldungeon/levels/features/LevelTransition$Type;)Lcom/shatteredpixel/shatteredpixeldungeon/levels/features/LevelTransition;"))
    private LevelTransition spdBridge$arrival(Level destination, LevelTransition.Type type) {
        return FloorRoutes.arrival(destination, type, InterlevelScene.curTransition);
    }

    @Inject(method = {"descend()V", "ascend()V", "fall()V", "returnTo()V"}, at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/Dungeon;saveAll()V"))
    private void spdBridge$exitRegisteredFloor(CallbackInfo ci) {
        if (Dungeon.level instanceof RegisteredLevel) ((RegisteredLevel) Dungeon.level).exited(Dungeon.hero);
    }

    @Redirect(method = "fall()V", at = @At(value = "FIELD", opcode = 179, // PUTSTATIC
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/Dungeon;depth:I"))
    private void spdBridge$fallDepth(int nativeDestination) {
        Dungeon.depth = FloorRoutes.fallDepth(nativeDestination - 1, Dungeon.branch);
    }
}
