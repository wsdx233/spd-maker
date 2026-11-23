package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.VaultLaser;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.VaultSentry;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.quest.vault.VaultBossElemental;
import com.shatteredpixel.shatteredpixeldungeon.effects.CellEmitter;
import com.shatteredpixel.shatteredpixeldungeon.effects.Lightning;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.VaultBossElementalSprite;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Group;
import com.watabou.noosa.particles.Emitter;
import com.watabou.utils.Callback;
import com.watabou.utils.PointF;
import com.watabou.utils.PathFinder;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RoomAudio;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collections;
import java.util.List;

@Mixin(value = VaultBossElemental.class, remap = false)
abstract class AuthorityVaultBossElementalMixin {
    @Shadow protected int spTargetCell;
    @Shadow private int lightningOfs;
    @Unique private static Lightning spdBridge$detachedRetaliation;

    @Inject(method = "sprite", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/Mob;sprite()Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;"),
            cancellable = true, require = 1, allow = 1)
    private void spdBridge$useBoundSprite(CallbackInfoReturnable<CharSprite> cir) {
        if (!Authority.active()) return;
        VaultBossElemental boss = (VaultBossElemental) (Object) this;
        Authority.bind(boss);
        cir.setReturnValue(boss.sprite);
    }

    @Inject(method = "setElementalForm", at = @At("HEAD"))
    private void spdBridge$bindBeforeFormChange(CallbackInfo ci) {
        if (Authority.active()) Authority.bind((VaultBossElemental) (Object) this);
    }

    @Redirect(method = "setElementalForm", at = @At(value = "FIELD", ordinal = 1, target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/quest/vault/VaultBossElemental;sprite:Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;"),
            require = 1, allow = 1)
    private CharSprite spdBridge$skipFormSpriteCast(VaultBossElemental boss) {
        // Only the receiver of updateForm; null passes the native CHECKCAST.
        return Authority.active() ? null : boss.sprite;
    }

    @Redirect(method = "setElementalForm", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/VaultBossElementalSprite;updateForm()V"),
            require = 1, allow = 1)
    private void spdBridge$updateGuiForm(VaultBossElementalSprite sprite) {
        if (!Authority.active()) sprite.updateForm();
    }

    @Redirect(method = "act", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;visible:Z"), require = 2, allow = 2)
    private boolean spdBridge$useSynchronousZap(CharSprite sprite) {
        // Native act() already has a synchronous branch; don't wait for onZapComplete on an unlinked sprite.
        return !Authority.active() && sprite.visible;
    }

    @Inject(method = "zap", at = @At("HEAD"))
    private void spdBridge$captureZap(CallbackInfo ci) {
        if (Authority.active()) RoomEffects.zap((VaultBossElemental) (Object) this, spTargetCell);
    }

    @Redirect(method = "doLightningBolt", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/mechanics/Ballistica;subPath(II)Ljava/util/List;"),
            require = 1, allow = 1)
    private List<Integer> spdBridge$captureLightningBolt(Ballistica bolt, int start, int end, int cell) {
        if (Authority.active()) {
            RoomEffects.lightningBolt((VaultBossElemental) (Object) this, bolt.collisionPos);
            // The native cross is centered on the aimed cell, not the bolt's collision cell.
            RoomEffects.lightningCross(cell + PathFinder.CIRCLE8[lightningOfs], cell + PathFinder.CIRCLE8[lightningOfs + 4]);
            RoomEffects.lightningCross(cell + PathFinder.CIRCLE8[lightningOfs + 2], cell + PathFinder.CIRCLE8[lightningOfs + 6]);
        }
        return bolt.subPath(start, end);
    }

    @Redirect(method = "doLightningBolt", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/effects/CellEmitter;get(I)Lcom/watabou/noosa/particles/Emitter;"),
            require = 2, allow = 2)
    private Emitter spdBridge$captureLightningCellSparks(int cell) {
        if (!Authority.active()) return CellEmitter.get(cell);
        RoomEffects.lightningSparks(null, cell, 5);
        return Authority.emitter();
    }

    @Redirect(method = {"doLightningBolt", "defenseProc"}, at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;centerEmitter()Lcom/watabou/noosa/particles/Emitter;"),
            require = 2, allow = 2)
    private Emitter spdBridge$captureLightningImpactSparks(CharSprite sprite) {
        if (!Authority.active()) return sprite.centerEmitter();
        if (sprite.ch != null) RoomEffects.lightningSparks(sprite.ch, sprite.ch.pos, 3);
        return Authority.emitter();
    }

    @Inject(method = "doLightningBolt", at = @At(value = "FIELD", ordinal = 0, target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;parent:Lcom/watabou/noosa/Group;"),
            cancellable = true, require = 1, allow = 1)
    private void spdBridge$skipLightningBoltArcs(CallbackInfo ci) {
        // The authority has already captured the cross and run the native damage above.
        if (Authority.active()) ci.cancel();
    }

    @Redirect(method = "defenseProc", at = @At(value = "NEW", target =
            "(Lcom/watabou/utils/PointF;Lcom/watabou/utils/PointF;Lcom/watabou/utils/Callback;)Lcom/shatteredpixel/shatteredpixeldungeon/effects/Lightning;"),
            require = 1, allow = 1)
    private Lightning spdBridge$createRetaliationArc(PointF from, PointF to, Callback callback, Char enemy, int damage) {
        if (!Authority.active()) return new Lightning(from, to, callback);
        RoomEffects.lightningStrike((VaultBossElemental) (Object) this, enemy);
        // NEW redirects must return non-null. Use one detached, texture-free instance; it is never updated or drawn.
        if (spdBridge$detachedRetaliation == null) {
            spdBridge$detachedRetaliation = new Lightning(Collections.emptyList(), null);
        }
        return spdBridge$detachedRetaliation;
    }

    @Redirect(method = "defenseProc", at = @At(value = "INVOKE", target =
            "Lcom/watabou/noosa/Group;addToFront(Lcom/watabou/noosa/Gizmo;)Lcom/watabou/noosa/Gizmo;"),
            require = 1, allow = 1)
    private Gizmo spdBridge$attachGuiRetaliation(Group parent, Gizmo effect) {
        return Authority.active() ? effect : parent.addToFront(effect);
    }
}

@Mixin(value = VaultLaser.class, remap = false)
abstract class AuthorityVaultLaserMixin {
    @Redirect(method = "act", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/tiles/DungeonTilemap;raisedTileCenterToWorld(I)Lcom/watabou/utils/PointF;"),
            require = 1, allow = 1)
    private PointF spdBridge$captureVisibleLaser(int cell) {
        if (Authority.active()) {
            VaultLaser laser = (VaultLaser) (Object) this;
            RoomEffects.wandBeam(laser, laser.pos, cell, RoomEffects.BeamStyle.DEATH);
        }
        return DungeonTilemap.raisedTileCenterToWorld(cell);
    }

    @Redirect(method = "act", at = @At(value = "INVOKE", target =
            "Lcom/watabou/noosa/Group;add(Lcom/watabou/noosa/Gizmo;)Lcom/watabou/noosa/Gizmo;"), require = 1, allow = 1)
    private Gizmo spdBridge$attachGuiLaser(Group parent, Gizmo beam) {
        // Beam's shared authority texture redirect keeps construction headless; don't attach to the absent scene.
        return Authority.active() ? beam : parent.add(beam);
    }
}

@Mixin(value = VaultSentry.class, remap = false)
abstract class AuthorityVaultSentryMixin {
    @Redirect(method = "act", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;damage(ILjava/lang/Object;)V"), require = 2, allow = 2)
    private void spdBridge$captureSentryStrike(Char target, int damage, Object cause) {
        boolean authority = Authority.active();
        if (authority) {
            VaultSentry sentry = (VaultSentry) (Object) this;
            RoomEffects.lightningStrike(sentry, target);
            RoomAudio.capture(sentry, Assets.Sounds.LIGHTNING, 1f, 1f, 1f, 0f);
        }
        target.damage(damage, cause);
        if (authority) {
            RoomEffects.lightningSparks(target, target.pos, 3);
            RoomEffects.flash(target);
        }
    }

    @Redirect(method = "act", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;visible:Z"), require = 3, allow = 3)
    private boolean spdBridge$skipSentrySpriteEffects(CharSprite sprite) {
        // Sprite visibility only gates render work; the native scan's FOV gate and damage are independent.
        return !Authority.active() && sprite.visible;
    }
}

@Mixin(value = VaultBossElementalSprite.class, remap = false)
abstract class NativeVaultBossSpriteMixin {
    @Inject(method = "createDoorEmitters", at = @At("HEAD"), cancellable = true)
    private void spdBridge$omitUnmirroredDoorEmitters(CallbackInfoReturnable<Emitter[]> cir) {
        // The room client owns these emitters from per-seat lock state, independent of the boss sprite.
        if (NativePlay.active()) cir.setReturnValue(null);
    }
}
