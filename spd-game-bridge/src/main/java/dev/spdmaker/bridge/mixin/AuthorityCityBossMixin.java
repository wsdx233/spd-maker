package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.levels.CityBossLevel;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Group;
import dev.spdmaker.bridge.Authority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = CityBossLevel.class, remap = false)
abstract class AuthorityCityBossMixin {
    @Redirect(method = "seal", at = @At(value = "INVOKE",
            target = "Lcom/watabou/noosa/Group;add(Lcom/watabou/noosa/Gizmo;)Lcom/watabou/noosa/Gizmo;"))
    private Gizmo spdBridge$skipBossTween(Group parent, Gizmo tween) {
        return Authority.active() ? tween : parent.add(tween);
    }
}
