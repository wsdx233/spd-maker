package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Tengu;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.MissileSprite;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Group;
import com.watabou.noosa.Visual;
import com.watabou.utils.Callback;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Tengu.class, remap = false)
abstract class AuthorityTenguMixin {
    @Redirect(method = {"throwBomb", "throwShocker"}, at = @At(value = "INVOKE",
            target = "Lcom/watabou/noosa/Group;recycle(Ljava/lang/Class;)Lcom/watabou/noosa/Gizmo;"))
    private static Gizmo spdBridge$projectileSprite(Group parent, Class<? extends Gizmo> type) {
        return Authority.active() ? null : parent.recycle(type);
    }

    @Redirect(method = {"throwBomb", "throwShocker"}, at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/MissileSprite;reset(Lcom/watabou/noosa/Visual;ILcom/shatteredpixel/shatteredpixeldungeon/items/Item;Lcom/watabou/utils/Callback;)V"))
    private static void spdBridge$resolveProjectile(MissileSprite missile, Visual from, int to, Item item, Callback impact) {
        if (Authority.active()) {
            if (from instanceof CharSprite && ((CharSprite) from).ch != null) {
                RoomEffects.projectile(((CharSprite) from).ch, to, Actor.findChar(to), item);
            }
            impact.call();
        } else missile.reset(from, to, item, impact);
    }
}
