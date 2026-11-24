package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Eye;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.NPC;
import com.shatteredpixel.shatteredpixeldungeon.effects.Pushing;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.WandOfWarding;
import com.shatteredpixel.shatteredpixeldungeon.journal.Bestiary;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.SentryRoom;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.standard.EmptyRoom;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Visual;
import com.watabou.utils.Callback;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomAudio;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Pushing.class, remap = false)
abstract class AuthorityCastPushingMixin {
    @Shadow private int from;
    @Shadow private int to;
    @Shadow private Char ch;
    @Shadow private Callback callback;

    @Redirect(method = "<init>(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;II)V",
            at = @At(value = "INVOKE", target = "Lcom/watabou/noosa/Camera;panFollow(Lcom/watabou/noosa/Visual;F)V"))
    private void spdBridge$skipPushCamera(Camera camera, Visual target, float speed) {
        if (!Authority.active()) camera.panFollow(target, speed);
    }

    @Inject(method = "act", at = @At("HEAD"), cancellable = true)
    private void spdBridge$resolvePushAtActorTurn(CallbackInfoReturnable<Boolean> cir) {
        if (!Authority.active()) return;
        Actor.remove((Pushing) (Object) this);
        if (callback != null) callback.call();
        if (ch.pos == to && from != to) RoomEffects.move(ch, from, to);
        cir.setReturnValue(true);
    }
}

@Mixin(value = WandOfWarding.Ward.class, remap = false)
abstract class AuthorityCastWardMixin {
    @Shadow private void zap() { throw new AssertionError(); }

    // The room binds a plain CharSprite. Skip only the display branch, not tier or FOV changes.
    @Redirect(method = "upgrade", at = @At(value = "FIELD", ordinal = 0,
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/items/wands/WandOfWarding$Ward;sprite:Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;"))
    private CharSprite spdBridge$skipWardTierSprite(WandOfWarding.Ward ward) {
        return Authority.active() ? null : ward.sprite;
    }

    @Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
    private void spdBridge$finishWardAttack(Char enemy, CallbackInfoReturnable<Boolean> cir) {
        if (!Authority.active()) return;
        RoomEffects.zap((Char) (Object) this, enemy.pos);
        zap();
        cir.setReturnValue(true);
    }
}

@Mixin(value = Eye.class, remap = false)
abstract class AuthorityEyeMixin extends Mob {
    @Shadow private Ballistica beam;
    @Shadow public boolean beamCharged;
    @Shadow public abstract void deathGaze();

    // Stop before CHECKCAST EyeSprite; the authority binds a plain CharSprite.
    @Inject(method = "doAttack", at = @At(value = "FIELD", ordinal = 0,
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/Eye;sprite:Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;"),
            cancellable = true)
    private void spdBridge$chargeInRoom(Char target, CallbackInfoReturnable<Boolean> cir) {
        if (!Authority.active()) return;
        Eye eye = (Eye) (Object) this;
        RoomEffects.sample(eye, Assets.Sounds.CHARGEUP, 1f, 1f);
        spend(attackDelay() * 2f);
        beamCharged = true;
        cir.setReturnValue(true);
    }

    // Vanilla spends the attack turn before this call. Resolve without a graphics callback.
    @Inject(method = "doAttack", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/CharSprite;zap(I)V"), cancellable = true)
    private void spdBridge$fireInRoom(Char target, CallbackInfoReturnable<Boolean> cir) {
        if (!Authority.active()) return;
        Eye eye = (Eye) (Object) this;
        RoomEffects.wandBeam(eye, eye.pos, beam.collisionPos, RoomEffects.BeamStyle.DEATH);
        RoomEffects.sample(eye, Assets.Sounds.RAY, 1f, 1f);
        deathGaze();
        cir.setReturnValue(true);
    }
}

@Mixin(value = SentryRoom.Sentry.class, remap = false)
abstract class AuthoritySentryMixin extends NPC {
    @Shadow private float initialChargeDelay;
    @Shadow private float curChargeDelay;
    @Shadow private EmptyRoom room;
    @Shadow public abstract void onZapComplete();

    @Unique private Authority.Member spdBridge$chargeTarget;

    // Authority binds a plain CharSprite. Bypass the vanilla CHECKCAST and keep the
    // original single-player act (including its sprite callbacks) outside authority.
    @Inject(method = "act", at = @At("HEAD"), cancellable = true)
    private void spdBridge$actInRoom(CallbackInfoReturnable<Boolean> cir) {
        if (!Authority.active()) return;
        Level level = Dungeon.level;
        if (level.heroFOV[pos]) Bestiary.setSeen(getClass());
        if (fieldOfView == null || fieldOfView.length != level.length()) fieldOfView = new boolean[level.length()];
        level.updateFieldOfView(this, fieldOfView);
        if (properties().contains(Property.IMMOVABLE)) throwItems();

        // Lock one eligible seat until it leaves danger. In particular, a newly exposed
        // seat cannot inherit somebody else's nearly completed charge or repeat shot.
        Authority.Member target = null;
        int best = Integer.MAX_VALUE;
        float step = Actor.TICK;
        for (Authority.Member member : Authority.members()) {
            Hero hero = member.hero();
            if (hero == null || !hero.isAlive() || !hero.isActive()) continue;
            float cooldown = hero.cooldown();
            if (cooldown > 0) step = Math.min(step, cooldown);
            if (room == null || hero.pos < 0 || hero.pos >= level.length() || !fieldOfView[hero.pos]
                    || level.map[hero.pos] != Terrain.EMPTY_SP || !room.inside(level.cellToPoint(hero.pos))
                    || hero.belongings.lostInventory()) continue;
            int distance = member == spdBridge$chargeTarget ? -1 : level.distance(pos, hero.pos);
            if (distance < best) {
                best = distance;
                target = member;
            }
        }

        if (target == null) {
            curChargeDelay = initialChargeDelay;
            spdBridge$chargeTarget = null;
            spend(Math.max(.01f, step));
        } else {
            if (target != spdBridge$chargeTarget) {
                curChargeDelay = initialChargeDelay;
                spdBridge$chargeTarget = target;
                RoomEffects.sample(this, Assets.Sounds.CHARGEUP, 1f, 1f);
            }
            try (Authority.Scope routed = Authority.routeMember(target)) {
                Hero hero = target.hero();
                if (curChargeDelay <= .001f) {
                    curChargeDelay = Actor.TICK;
                    RoomEffects.wandBeam(this, pos, hero.pos, RoomEffects.BeamStyle.DEATH);
                    RoomEffects.sample(this, Assets.Sounds.RAY, 1f, 1f);
                    onZapComplete(); // Native hit, damage, miss and death logic, routed to the locked seat.
                    RoomEffects.sample(this, Assets.Sounds.CHARGEUP, 1f, 1f);
                } else if (hero.cooldown() >= .34f) {
                    hero.interrupt();
                }
            }
            // Consume charge in floor time even when the selected player is idle.
            // Actor scheduling rounds near whole turns; never schedule a zero-length act.
            spend(Math.max(.01f, Math.min(step, curChargeDelay)));
            curChargeDelay = Math.max(0, curChargeDelay - cooldown());
        }
        cir.setReturnValue(true);
    }
}
