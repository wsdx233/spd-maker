package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = GameScene.class, remap = false)
abstract class NativeRoomSelectorMixin implements NativePlay.SelectorAccess {
    @Shadow private static CellSelector cellSelector;

    @Override public boolean roomSelectorIs(CellSelector.Listener listener) {
        return cellSelector != null && cellSelector.listener == listener;
    }

    @Redirect(method = "getObjectsAtCell(I)Ljava/util/ArrayList;", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/Actor;findChar(I)Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;"))
    private static Char spdBridge$useRoomTeammateExamination(int cell) {
        Char ch = Actor.findChar(cell);
        // Teammates have their own Room examine entries, not a second native Hero entry.
        return NativePlay.roomRender() && ch instanceof Hero && ch != Dungeon.hero ? null : ch;
    }
}
