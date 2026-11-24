package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.Trap;
import com.shatteredpixel.shatteredpixeldungeon.plants.Plant;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import dev.spdmaker.bridge.GameEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Level.class, remap = false)
abstract class EventLevelTransitionMixin {
    @Shadow public boolean locked;

    @ModifyVariable(method = "activateTransition", at = @At("HEAD"), argsOnly = true)
    private LevelTransition spdBridge$destination(LevelTransition stairs, Hero hero) {
        return locked ? stairs : GameEvents.transition(hero, (Level) (Object) this, stairs);
    }

    @Inject(method = "activateTransition", cancellable = true,
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/levels/Level;beforeTransition()V"))
    private void spdBridge$cancelTravel(Hero hero, LevelTransition stairs, CallbackInfoReturnable<Boolean> cir) {
        if (stairs == null) cir.setReturnValue(false);
    }
}

@Mixin(value = Trap.class, remap = false)
abstract class EventTrapMixin {
    @Shadow public boolean active;
    @Shadow public int pos;

    @Inject(method = "trigger", at = @At("HEAD"), cancellable = true)
    private void spdBridge$trigger(CallbackInfo ci) {
        if (active && !GameEvents.trap((Trap) (Object) this, pos)) ci.cancel();
    }
}

@Mixin(value = Plant.class, remap = false)
abstract class EventPlantMixin {
    @Shadow public int pos;

    @Inject(method = "trigger", at = @At("HEAD"), cancellable = true)
    private void spdBridge$trigger(CallbackInfo ci) {
        if (!GameEvents.plant((Plant) (Object) this, pos)) ci.cancel();
    }
}

@Mixin(value = GameScene.class, remap = false)
abstract class EventSpawnMixin {
    @Inject(method = "add(Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/Mob;F)V", at = @At("RETURN"))
    private static void spdBridge$spawned(Mob mob, float delay, CallbackInfo ci) {
        GameEvents.spawned(mob);
    }
}
