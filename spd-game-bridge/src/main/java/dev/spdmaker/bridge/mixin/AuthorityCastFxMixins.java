package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.DwarfKing;
import com.shatteredpixel.shatteredpixeldungeon.effects.Lightning;
import com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.TargetedSpell;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.TelekineticGrab;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.*;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.watabou.utils.BArray;
import com.watabou.utils.Callback;
import com.watabou.utils.PathFinder;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomAudio;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.bridge.RoomEffects.BeamStyle;
import dev.spdmaker.bridge.WandImpact;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

// These FX methods only present the cast. WildEnergy is not included: its FX performs a cursed zap.
@Mixin(value = {Wand.class, WandOfBlastWave.class, WandOfCorrosion.class, WandOfCorruption.class,
        WandOfFrost.class, WandOfLivingEarth.class, WandOfWarding.class, TargetedSpell.class,
        TelekineticGrab.class}, remap = false)
abstract class AuthorityCastFxMixin extends Item {
    @Inject(method = "fx", at = @At("HEAD"), cancellable = true)
    private void spdBridge$captureAndFinishMissile(Ballistica bolt, Callback callback, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomAudio.capture(curUser, Assets.Sounds.ZAP, 1f, 1f, 1f, 0f);
        Object item = this;
        if (item instanceof Wand) {
            int style = MagicMissile.MAGIC_MISSILE;
            if (item instanceof WandOfBlastWave) style = MagicMissile.FORCE;
            else if (item instanceof WandOfCorrosion) style = MagicMissile.CORROSION;
            else if (item instanceof WandOfCorruption) style = MagicMissile.SHADOW;
            else if (item instanceof WandOfFrost) style = MagicMissile.FROST;
            else if (item instanceof WandOfLivingEarth) style = MagicMissile.EARTH;
            else if (item instanceof WandOfWarding) style = MagicMissile.WARD;
            RoomEffects.wandMissile(curUser, bolt.sourcePos, bolt.collisionPos, style);
        }
        WandImpact.finishMissile(callback);
        ci.cancel();
    }
}

@Mixin(value = {WandOfPrismaticLight.class, WandOfTransfusion.class}, remap = false)
abstract class AuthorityCastBeamMixin extends Item {
    @Inject(method = "fx", at = @At("HEAD"), cancellable = true)
    private void spdBridge$captureAndFinishBeam(Ballistica bolt, Callback callback, CallbackInfo ci) {
        if (!Authority.active()) return;
        BeamStyle style = (Object) this instanceof WandOfPrismaticLight ? BeamStyle.LIGHT : BeamStyle.HEALTH;
        RoomEffects.wandBeam(curUser, bolt.sourcePos, bolt.collisionPos, style);
        RoomAudio.capture(curUser, Assets.Sounds.RAY, 1f, 1f, 1f, 0f);
        callback.call();
        ci.cancel();
    }
}

@Mixin(value = WandOfDisintegration.class, remap = false)
abstract class AuthorityDisintegrationWandFxMixin extends Item {
    @Inject(method = "fx", at = @At("HEAD"), cancellable = true)
    private void spdBridge$finishDisintegration(Ballistica beam, Callback callback, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomAudio.capture(curUser, Assets.Sounds.RAY, 1f, 1f, 1f, 0f);
        callback.call();
        ci.cancel();
    }

    // The native impact already computed min(distance(), beam.dist). Reuse that value
    // before terrain/target changes instead of rolling buffedLvl() again for Wild Magic.
    @Redirect(method = "onZap", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/mechanics/Ballistica;subPath(II)Ljava/util/List;"))
    private List<Integer> spdBridge$captureDeathRay(Ballistica beam, int start, int end) {
        if (Authority.active() && end >= start && end < beam.path.size()) {
            RoomEffects.wandBeam(curUser, beam.sourcePos, beam.path.get(end), BeamStyle.DEATH);
        }
        return beam.subPath(start, end);
    }
}

@Mixin(value = {WandOfFireblast.class, WandOfRegrowth.class}, remap = false)
abstract class AuthorityWandConeFxMixin extends Item {
    // The cone has already been assigned; onZap reads it to apply the actual effect.
    @Inject(method = "fx", at = @At(value = "FIELD", ordinal = 0,
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/mechanics/ConeAOE;outerRays:Ljava/util/ArrayList;"), cancellable = true)
    private void spdBridge$finishPreparedCone(Ballistica bolt, Callback callback, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomAudio.capture(curUser, Assets.Sounds.ZAP, 1f, 1f, 1f, 0f);
        if ((Object) this instanceof WandOfFireblast) RoomAudio.capture(curUser, Assets.Sounds.BURNING, 1f, 1f, 1f, 0f);
        WandImpact.finishMissile(callback);
        ci.cancel();
    }
}

@Mixin(value = WandOfLightning.class, remap = false)
abstract class AuthorityLightningWandFxMixin extends Item {
    @Shadow private ArrayList<Char> affected;
    @Shadow private ArrayList<Lightning.Arc> arcs;

    @Inject(method = "fx", at = @At("HEAD"), cancellable = true)
    private void spdBridge$prepareLightning(Ballistica bolt, Callback callback, CallbackInfo ci) {
        if (!Authority.active()) return;
        affected.clear();
        arcs.clear();
        Char first = Actor.findChar(bolt.collisionPos);
        if (first != null) {
            if (first instanceof DwarfKing) Statistics.qualifiedForBossChallengeBadge = false;
            affected.add(first);
            spdBridge$collectArcs(first, curUser);
        }
        RoomAudio.capture(curUser, Assets.Sounds.LIGHTNING, 1f, 1f, 1f, 0f);
        callback.call();
        ci.cancel();
    }

    // Same depth-first chain as WandOfLightning.arc, without constructing textured Lightning.Arcs.
    private void spdBridge$collectArcs(Char source, Hero user) {
        int range = Dungeon.level.water[source.pos] ? 2 : 1;
        if (user.buff(WandOfLightning.LightningCharge.class) != null) range++;
        PathFinder.buildDistanceMap(source.pos, BArray.not(Dungeon.level.solid, null), range);
        int firstNew = affected.size();
        for (int cell = 0; cell < PathFinder.distance.length; cell++) {
            if (PathFinder.distance[cell] == Integer.MAX_VALUE) continue;
            Char target = Actor.findChar(cell);
            if (target != null && (target != Dungeon.hero || PathFinder.distance[cell] <= 1)
                    && !affected.contains(target)) {
                affected.add(target);
            }
        }
        int end = affected.size();
        for (int i = firstNew; i < end; i++) spdBridge$collectArcs(affected.get(i), user);
    }
}

@Mixin(value = WandOfBlastWave.BlastWave.class, remap = false)
abstract class AuthorityBlastWaveFxMixin {
    @Inject(method = "blast(IFI)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$skipBlastVisual(int pos, float radius, int color, CallbackInfo ci) {
        if (Authority.active()) ci.cancel();
    }
}
