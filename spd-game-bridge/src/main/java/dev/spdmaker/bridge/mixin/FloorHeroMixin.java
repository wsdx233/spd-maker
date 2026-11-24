package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import dev.spdmaker.bridge.FloorRoutes;
import dev.spdmaker.bridge.FloorTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Hero.class, remap = false)
abstract class FloorHeroMixin {
    @Redirect(method = "handle(I)Z", at = @At(value = "FIELD", opcode = 178,
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/Dungeon;depth:I"))
    private int spdBridge$vanillaStairDepthLimit(int cell) {
        // Only vanilla stairs are subject to Hero.handle's depth-26 shortcut.
        return Dungeon.depth >= 26 && Dungeon.level.getTransition(cell) instanceof FloorTransition ? 25 : Dungeon.depth;
    }

    @Redirect(method = "actTransition", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/levels/Level;activateTransition(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;Lcom/shatteredpixel/shatteredpixeldungeon/levels/features/LevelTransition;)Z"))
    private boolean spdBridge$activatePortal(Level level, Hero hero, LevelTransition transition) {
        if (transition instanceof FloorTransition && transition.type != LevelTransition.Type.SURFACE) {
            return FloorRoutes.activate(level, hero, (FloorTransition) transition);
        }
        return level.activateTransition(hero, transition);
    }
}
