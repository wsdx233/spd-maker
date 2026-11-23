package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.YogDzewa;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Group;
import dev.spdmaker.bridge.Authority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = YogDzewa.class, remap = false)
abstract class AuthorityYogMixin {
    @Redirect(method = "act", at = @At(value = "INVOKE",
            target = "Lcom/watabou/noosa/Group;add(Lcom/watabou/noosa/Gizmo;)Lcom/watabou/noosa/Gizmo;"))
    private Gizmo spdBridge$skipBeamSprite(Group parent, Gizmo beam) {
        // Ballistics, terrain changes and damage still run in the native actor.
        return Authority.active() ? beam : parent.add(beam);
    }
}
