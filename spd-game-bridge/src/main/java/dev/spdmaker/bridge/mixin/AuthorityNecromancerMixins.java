package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Adrenaline;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Necromancer;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.SpectralNecromancer;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.TormentedSpirit;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Wraith;
import com.shatteredpixel.shatteredpixeldungeon.effects.FloatingText;
import com.shatteredpixel.shatteredpixeldungeon.effects.Speck;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.ChallengeParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.ShadowParticle;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.SpectralNecromancerSprite;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomAudio;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

@Mixin(value = Necromancer.class, remap = false)
abstract class AuthorityNecromancerMixin {
    @Shadow private Necromancer.NecroSkeleton mySkeleton;

    @Inject(method = "summonMinion", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/Necromancer;sprite:Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;"), cancellable = true)
    private void spdBridge$finishWithoutSprite(CallbackInfo ci) {
        if (!Authority.active()) return;
        int cell = ((Necromancer) (Object) this).summoningPos;
        RoomAudio.captureAt(cell, Assets.Sounds.BONES, 1f, 1f, 1f, 0f);
        RoomEffects.emitter(null, cell, RoomEffects.ParticleOrigin.CELL).burst(Speck.factory(Speck.RATTLE), 5);
        ci.cancel(); // Native spawning, occupancy and inherited buffs have already run.
    }

    @Inject(method = "onZapComplete", at = @At("HEAD"))
    private void spdBridge$captureSkeletonRay(CallbackInfo ci) {
        if (!Authority.active() || mySkeleton == null || mySkeleton.sprite == null || !mySkeleton.isAlive()
                || mySkeleton.HP >= mySkeleton.HT && mySkeleton.buff(Adrenaline.class) != null) return;
        Necromancer caster = (Necromancer) (Object) this;
        RoomEffects.zap(caster, mySkeleton.pos);
        RoomEffects.wandBeam(caster, caster.pos, mySkeleton.pos, RoomEffects.BeamStyle.HEALTH);
        RoomEffects.sample(caster, Assets.Sounds.RAY, 1f, 1f);
    }

    @Redirect(method = "onZapComplete", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;visible:Z"), require = 5, allow = 5)
    private boolean spdBridge$skipDetachedRay(CharSprite sprite) {
        return !Authority.active() && sprite.visible;
    }

    @Inject(method = "onZapComplete", at = @At(value = "FIELD", ordinal = 2, target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;visible:Z"))
    private void spdBridge$captureSkeletonHealing(CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomEffects.health(mySkeleton);
        RoomEffects.status(mySkeleton, CharSprite.POSITIVE, Integer.toString(mySkeleton.HT / 5), FloatingText.HEALING);
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Necromancer$Hunting", remap = false)
abstract class AuthorityNecromancerHuntingMixin {
    @Redirect(method = "act(ZZ)Z", at = @At(value = "FIELD", ordinal = 0, target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;visible:Z"))
    private boolean spdBridge$allowSummonRelocation(CharSprite sprite) {
        // This visibility check gates the actual relocation, not just its animation.
        return Authority.active() || sprite.visible;
    }

    @Redirect(method = "act(ZZ)Z", at = @At(value = "FIELD", ordinal = 1, target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;visible:Z"))
    private boolean spdBridge$resolveSupportNow(CharSprite sprite) {
        return !Authority.active() && sprite.visible; // Take the existing direct onZapComplete branch.
    }

    @Redirect(method = "act(ZZ)Z", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;zap(I)V"), require = 3, allow = 3)
    private void spdBridge$captureSummonCharge(CharSprite sprite, int cell) {
        sprite.zap(cell); // The base room sprite already captures ZAP without an animation callback.
        if (!Authority.active()) return;
        boolean spectral = sprite.ch instanceof SpectralNecromancer;
        RoomAudio.captureAt(cell, Assets.Sounds.CHARGEUP, 1f, 1f, .8f, 0f);
        RoomEffects.emitter(null, cell, RoomEffects.ParticleOrigin.CELL).burst(
                spectral ? ShadowParticle.CURSE : Speck.factory(Speck.RATTLE), 2);
    }
}

@Mixin(value = SpectralNecromancer.class, remap = false)
abstract class AuthoritySpectralNecromancerMixin {
    // Null bypasses CHECKCAST. Do not return from the method: it still has to track the wraith.
    @Redirect(method = "summonMinion", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/SpectralNecromancer;sprite:Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;"))
    private CharSprite spdBridge$skipSpectralSpriteCast(SpectralNecromancer caster) {
        return Authority.active() ? null : caster.sprite;
    }

    @Redirect(method = "summonMinion", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/SpectralNecromancerSprite;finishSummoning()V"))
    private void spdBridge$finishSpectralSummon(SpectralNecromancerSprite sprite) {
        if (!Authority.active()) {
            sprite.finishSummoning();
            return;
        }
        int cell = ((SpectralNecromancer) (Object) this).summoningPos;
        RoomAudio.captureAt(cell, Assets.Sounds.CURSED, 1f, 1f, 1f, 0f);
        RoomEffects.emitter(null, cell, RoomEffects.ParticleOrigin.CELL).burst(ShadowParticle.CURSE, 5);
    }
}

@Mixin(value = Wraith.class, remap = false)
abstract class AuthorityWraithMixin {
    @Inject(method = "spawnAt(ILjava/lang/Class;Z)Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/Wraith;",
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;alpha(F)V"),
            locals = LocalCapture.CAPTURE_FAILHARD, cancellable = true)
    private static void spdBridge$skipSpawnTween(int cell, Class<? extends Wraith> type, boolean allowAdjacent,
                                                 CallbackInfoReturnable<Wraith> cir, Wraith wraith) {
        if (!Authority.active()) return;
        if (wraith instanceof TormentedSpirit) wraith.sprite.emitter().burst(ChallengeParticle.FACTORY, 10);
        else wraith.sprite.emitter().burst(ShadowParticle.CURSE, 5);
        cir.setReturnValue(wraith); // Registered and occupying the destination; only presentation remains.
    }
}
