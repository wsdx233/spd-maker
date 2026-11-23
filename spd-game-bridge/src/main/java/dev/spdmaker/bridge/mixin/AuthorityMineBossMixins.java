package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.CrystalSpire;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.GnollGeomancer;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CrystalSpireSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.MissileSprite;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Group;
import com.watabou.utils.Callback;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.actors.mobs.CrystalSpire$1", remap = false)
abstract class AuthorityCrystalSpireImpactMixin {
    // The third sprite read supplies a visual-only cast. Damage and the preceding impact cues are unchanged.
    @Redirect(method = "call", at = @At(value = "FIELD", ordinal = 2, target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/CrystalSpire;sprite:Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;"), require = 1, allow = 1)
    private CharSprite spdBridge$skipCrystalIdleSprite(CrystalSpire spire) {
        return Authority.active() ? null : spire.sprite;
    }

    @Redirect(method = "call", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CrystalSpireSprite;updateIdle()V"), require = 1, allow = 1)
    private void spdBridge$updateCrystalIdle(CrystalSpireSprite sprite) {
        if (!Authority.active()) sprite.updateIdle();
    }
}

@Mixin(value = GnollGeomancer.class, remap = false)
abstract class AuthorityGnollRockProjectileMixin {
    @Redirect(method = "doRockThrowAttack", at = @At(value = "INVOKE", target =
            "Lcom/watabou/noosa/Group;recycle(Ljava/lang/Class;)Lcom/watabou/noosa/Gizmo;"), require = 1, allow = 1)
    private static Gizmo spdBridge$projectileSprite(Group parent, Class<? extends Gizmo> type) {
        return Authority.active() ? null : parent.recycle(type);
    }

    @Redirect(method = "doRockThrowAttack", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/MissileSprite;reset(IILcom/shatteredpixel/shatteredpixeldungeon/items/Item;Lcom/watabou/utils/Callback;)V"), require = 1, allow = 1)
    private static void spdBridge$rockImpact(MissileSprite missile, int from, int to, Item item, Callback impact,
                                           Char source, int launchCell, int aimCell) {
        if (!Authority.active()) {
            missile.reset(from, to, item, impact);
            return;
        }
        RoomEffects.projectile(source, from, to, Actor.findChar(to), item);
        // Bookkeeping counts the entire volley before the first impact and clears knockback state after the last.
        Authority.afterActorLaunch(impact);
    }
}
