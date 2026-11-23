package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Tengu;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Group;
import dev.spdmaker.bridge.Authority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Tengu.ShockerAbility.class, remap = false)
abstract class AuthorityTenguShockerMixin {

    @Redirect(method = "act", at = @At(value = "INVOKE",
            target = "Lcom/watabou/noosa/Group;add(Lcom/watabou/noosa/Gizmo;)Lcom/watabou/noosa/Gizmo;"))
    private Gizmo spdBridge$skipShockerVisual(Group parent, Gizmo visual) {
        return Authority.active() ? visual : parent.add(visual);
    }
}
