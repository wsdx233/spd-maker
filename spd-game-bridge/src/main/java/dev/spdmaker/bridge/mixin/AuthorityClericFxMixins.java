package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.BeamingRay;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.GuidingLight;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.HolyIntuition;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.HolyLance;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.LifeLinkSpell;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.Stasis;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.Sunray;
import com.shatteredpixel.shatteredpixeldungeon.effects.Beam;
import com.shatteredpixel.shatteredpixeldungeon.effects.Effects;
import com.shatteredpixel.shatteredpixeldungeon.effects.Identification;
import com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.MissileSprite;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Group;
import com.watabou.noosa.Image;
import com.watabou.noosa.Visual;
import com.watabou.utils.Callback;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.ClericRoomPrompts;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = {GuidingLight.class, Stasis.class}, remap = false)
abstract class AuthorityClericMagicMissileMixin {
    @Redirect(method = {"onTargetSelected", "onCast"}, at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/effects/MagicMissile;boltFromChar(Lcom/watabou/noosa/Group;ILcom/watabou/noosa/Visual;ILcom/watabou/utils/Callback;)Lcom/shatteredpixel/shatteredpixeldungeon/effects/MagicMissile;"))
    private MagicMissile spdBridge$resolveClericMissile(Group group, int style, Visual source, int to, Callback impact) {
        if (!Authority.active()) return MagicMissile.boltFromChar(group, style, source, to, impact);
        if (source instanceof CharSprite) {
            Char caster = ((CharSprite) source).ch;
            if (caster != null) RoomEffects.wandMissile(caster, caster.pos, to, style);
        }
        if (impact != null) impact.call();
        return null; // The native call sites discard the visual.
    }
}

@Mixin(value = HolyLance.class, remap = false)
abstract class AuthorityHolyLanceMissileMixin {
    @Redirect(method = "onTargetSelected", at = @At(value = "INVOKE", target =
            "Lcom/watabou/noosa/Group;recycle(Ljava/lang/Class;)Lcom/watabou/noosa/Gizmo;"))
    private Gizmo spdBridge$skipLanceSprite(Group group, Class<? extends Gizmo> klass) {
        return Authority.active() ? null : group.recycle(klass);
    }

    @Redirect(method = "onTargetSelected", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/MissileSprite;reset(Lcom/watabou/noosa/Visual;Lcom/watabou/noosa/Visual;Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;Lcom/watabou/utils/Callback;)V"))
    private void spdBridge$resolveLanceOnCharacter(MissileSprite sprite, Visual source, Visual target, Item item, Callback impact) {
        if (!Authority.active()) {
            sprite.reset(source, target, item, impact);
            return;
        }
        Char victim = ((CharSprite) target).ch;
        RoomEffects.projectile(((CharSprite) source).ch, victim.pos, victim, item);
        impact.call();
    }

    @Redirect(method = "onTargetSelected", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/MissileSprite;reset(Lcom/watabou/noosa/Visual;ILcom/shatteredpixel/shatteredpixeldungeon/items/Item;Lcom/watabou/utils/Callback;)V"))
    private void spdBridge$resolveLanceOnCell(MissileSprite sprite, Visual source, int to, Item item, Callback impact) {
        if (!Authority.active()) {
            sprite.reset(source, to, item, impact);
            return;
        }
        RoomEffects.projectile(((CharSprite) source).ch, to, null, item);
        impact.call();
    }
}

@Mixin(value = {Sunray.class, BeamingRay.class, LifeLinkSpell.class, HolyIntuition.class}, remap = false)
abstract class AuthorityClericDetachedVisualMixin {
    @Redirect(method = {"onTargetSelected", "onCast", "onItemSelected"}, at = @At(value = "INVOKE", target =
            "Lcom/watabou/noosa/Group;add(Lcom/watabou/noosa/Gizmo;)Lcom/watabou/noosa/Gizmo;"))
    private Gizmo spdBridge$skipDetachedClericVisual(Group group, Gizmo effect) {
        return Authority.active() ? effect : group.add(effect);
    }
}

@Mixin(value = Beam.class, remap = false)
abstract class AuthorityClericBeamMixin {
    @Redirect(method = "<init>", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/effects/Effects;get(Lcom/shatteredpixel/shatteredpixeldungeon/effects/Effects$Type;)Lcom/watabou/noosa/Image;"))
    private static Image spdBridge$skipBeamTexture(Effects.Type style) {
        return Authority.active() ? ClericRoomPrompts.untexturedBeam() : Effects.get(style);
    }
}

@Mixin(value = Identification.class, remap = false)
abstract class AuthorityClericIdentificationMixin {
    @Unique private static final int[] spdBridge$NO_PARTICLES = new int[0];
    @Shadow private static int[] DOTS;

    @Redirect(method = "<init>", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/effects/Identification;DOTS:[I", ordinal = 0))
    private static int[] spdBridge$skipIdentificationParticles() {
        return Authority.active() ? spdBridge$NO_PARTICLES : DOTS;
    }
}
