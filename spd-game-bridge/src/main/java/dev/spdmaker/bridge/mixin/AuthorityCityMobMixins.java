package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.DwarfKing;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

@Mixin(value = DwarfKing.class, remap = false)
abstract class AuthorityDwarfKingMixin {
    @Inject(method = "lifeLinkSubject", at = @At(value = "FIELD", ordinal = 0, target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/DwarfKing;sprite:Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;"),
            locals = LocalCapture.CAPTURE_FAILHARD, cancellable = true)
    private void spdBridge$captureLifeLink(CallbackInfoReturnable<Boolean> cir, Mob subject) {
        if (!Authority.active()) return;
        // Both LifeLink buffs have already been attached; only the beam and sound remain.
        DwarfKing king = (DwarfKing) (Object) this;
        RoomEffects.wandBeam(king, king.pos, subject.pos, RoomEffects.BeamStyle.HEALTH);
        RoomEffects.sample(king, Assets.Sounds.RAY, 1f, 1f);
        cir.setReturnValue(true);
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Golem$Hunting", remap = false)
abstract class AuthorityGolemHuntingMixin {
    @Redirect(method = "act(ZZ)Z", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;visible:Z"), require = 4, allow = 4)
    private boolean spdBridge$teleportWithoutZapCallback(CharSprite sprite) {
        return !Authority.active() && sprite.visible;
    }
}
