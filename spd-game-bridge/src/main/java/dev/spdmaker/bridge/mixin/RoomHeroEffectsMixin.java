package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.effects.CheckedCell;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.noosa.audio.Sample;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Hero.class, remap = false)
abstract class RoomHeroEffectsMixin {
    @Redirect(method = "move(IZ)V", at = @At(value = "INVOKE",
            target = "Lcom/watabou/noosa/audio/Sample;play(Ljava/lang/Object;FF)J"))
    private long spdBridge$heroFootstep(Sample player, Object asset, float volume, float pitch) {
        if (!Authority.active()) return player.play(asset, volume, pitch);
        RoomEffects.sample((Hero) (Object) this, asset, volume, pitch);
        return -1L;
    }

    @Redirect(method = "search(Z)Z", at = @At(value = "INVOKE",
            target = "Lcom/watabou/noosa/audio/Sample;play(Ljava/lang/Object;)J"))
    private long spdBridge$heroDiscovery(Sample player, Object asset) {
        if (!Authority.active()) return player.play(asset);
        RoomEffects.sample((Hero) (Object) this, asset, 1, 1);
        return -1L;
    }

    @Redirect(method = "search(Z)Z", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/scenes/GameScene;checkedCell(II)Lcom/shatteredpixel/shatteredpixeldungeon/effects/CheckedCell;"))
    private CheckedCell spdBridge$heroCheckedCell(int cell, int origin) {
        if (!Authority.active()) return GameScene.checkedCell(cell, origin);
        RoomEffects.checkedCell((Hero) (Object) this, cell, origin);
        return null;
    }
}
