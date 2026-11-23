package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Badges;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Electricity;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Paralysis;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Recharging;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.effects.SpellSprite;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfRecharging;
import com.shatteredpixel.shatteredpixeldungeon.items.trinkets.WondrousResin;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.CursedWand;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.ConeAOE;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.watabou.utils.Callback;
import com.watabou.utils.PathFinder;
import com.watabou.utils.Random;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomAudio;
import dev.spdmaker.bridge.WandImpact;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;

@Mixin(value = CursedWand.class, remap = false)
abstract class AuthorityCursedZapMixin {
    @Redirect(method = "cursedZap", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/items/wands/CursedWand$CursedEffect;FX(Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;Lcom/shatteredpixel/shatteredpixeldungeon/mechanics/Ballistica;Lcom/watabou/utils/Callback;)V"))
    private static void spdBridge$resolveCursedZap(CursedWand.CursedEffect effect, Item origin, Char user,
                                                  Ballistica bolt, Callback impact) {
        if (!Authority.active()) {
            effect.FX(origin, user, bolt, impact);
            return;
        }
        // Keep the native selection, positivity roll, effect and completion. Only these two
        // FX overrides prepare gameplay state; the remaining overrides only present the cast.
        try {
            if (effect instanceof CursedWand.RandomWand || effect instanceof CursedWand.ConeOfColors) {
                effect.FX(origin, user, bolt, impact);
            } else if (effect instanceof CursedWand.SelfOoze || effect instanceof CursedWand.LightningBolt
                    || effect instanceof CursedWand.Alarm || effect instanceof CursedWand.InterFloorTeleport
                    || effect instanceof CursedWand.MassInvuln || effect instanceof CursedWand.Petrify
                    || effect instanceof CursedWand.SinkHole || effect instanceof CursedWand.GravityChaos) {
                if (effect instanceof CursedWand.LightningBolt) {
                    RoomAudio.capture(user, Assets.Sounds.LIGHTNING, 1f, 1f, 1f, 0f);
                }
                impact.call();
            } else {
                RoomAudio.capture(user, Assets.Sounds.ZAP, 1f, 1f, 1f, 0f);
                WandImpact.finishMissile(impact);
            }
        } catch (RuntimeException | Error failure) {
            // No asynchronous callback will be left to clear the resin override.
            WondrousResin.forcePositive = false;
            throw failure;
        }
    }
}

@Mixin(value = CursedWand.ConeOfColors.class, remap = false)
abstract class AuthorityCursedConeMixin {
    @Shadow private ConeAOE cone;

    @Inject(method = "FX", at = @At(value = "FIELD", ordinal = 0,
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/mechanics/ConeAOE;outerRays:Ljava/util/ArrayList;"), cancellable = true)
    private void spdBridge$finishCursedCone(Item origin, Char user, Ballistica bolt, Callback impact, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomAudio.capture(user, Assets.Sounds.ZAP, 1f, 1f, 1f, 0f);
        try {
            WandImpact.finishMissile(impact);
        } finally {
            cone = null;
        }
        ci.cancel();
    }
}

@Mixin(value = CursedWand.RandomWand.class, remap = false)
abstract class AuthorityCursedRandomWandMixin {
    @Shadow private Wand wand;

    @Redirect(method = "FX", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/items/wands/Wand;fx(Lcom/shatteredpixel/shatteredpixeldungeon/mechanics/Ballistica;Lcom/watabou/utils/Callback;)V"))
    private void spdBridge$resolvePreparedWand(Wand generated, Ballistica bolt, Callback impact) {
        if (!Authority.active()) {
            generated.fx(bolt, impact);
            return;
        }
        try {
            generated.fx(bolt, impact);
        } finally {
            // Effect instances are shared by the static cursed-wand tables, even across rooms.
            wand = null;
        }
    }
}

@Mixin(value = CursedWand.LightningBolt.class, remap = false)
abstract class AuthorityCursedLightningMixin {
    @Inject(method = "effect", at = @At("HEAD"), cancellable = true)
    private void spdBridge$shockWithoutArcs(Item origin, Char user, Ballistica bolt, boolean positiveOnly,
                                            CallbackInfoReturnable<Boolean> cir) {
        if (!Authority.active()) return;
        // Retain native overlap de-duplication and iteration order for damage rolls.
        ArrayList<Char> affected = new ArrayList<>();
        for (int offset : PathFinder.NEIGHBOURS9) {
            Char target = Actor.findChar(user.pos + offset);
            if (target != null) affected.add(target);
        }
        for (int offset : PathFinder.NEIGHBOURS9) {
            Char target = Actor.findChar(bolt.collisionPos + offset);
            if (target != null && !affected.contains(target)) affected.add(target);
        }
        CursedWand.tryForWandProc(Actor.findChar(bolt.collisionPos), origin);
        for (Char target : affected) {
            if (target instanceof Hero) {
                Buff.prolong(target, Recharging.class, Recharging.DURATION / 3f);
                ScrollOfRecharging.charge(target);
                SpellSprite.show(target, SpellSprite.CHARGE);
            }
            if (positiveOnly && target.alignment == Char.Alignment.ALLY) continue;
            target.damage(Random.NormalIntRange(5 + Dungeon.scalingDepth() / 4,
                    10 + Dungeon.scalingDepth() / 4), new Electricity());
            if (target.isAlive()) {
                Buff.affect(target, Paralysis.class, Paralysis.DURATION / 2f);
            } else if (target == Dungeon.hero) {
                if (user == Dungeon.hero && origin != null) {
                    Badges.validateDeathFromFriendlyMagic();
                    Dungeon.fail(origin);
                    GLog.n(Messages.get(CursedWand.class, "ondeath", origin.name()));
                } else {
                    Badges.validateDeathFromEnemyMagic();
                    Dungeon.fail(user);
                }
            }
        }
        cir.setReturnValue(true);
    }
}

@Mixin(value = CursedWand.AbortRetryFail.class, remap = false)
abstract class AuthorityCursedQuitMixin {
    @Inject(method = "effect", at = @At("HEAD"), cancellable = true)
    private void spdBridge$omitLocalQuitJoke(CallbackInfoReturnable<Boolean> cir) {
        // The upstream effect has no simulation outcome; its window saves and closes the local game.
        if (Authority.active()) cir.setReturnValue(false);
    }
}

@Mixin(value = CursedWand.InterFloorTeleport.class, remap = false)
abstract class AuthorityCursedTravelMixin {
    @Redirect(method = "effect", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/Dungeon;interfloorTeleportAllowed()Z"))
    private boolean spdBridge$allowCursedFloorTravel() {
        // Vanilla falls back to an ordinary same-floor teleport when floor travel is unavailable.
        return !Authority.active() && Dungeon.interfloorTeleportAllowed();
    }
}

@Mixin(value = CursedWand.RandomTransmogrify.class, remap = false)
abstract class AuthorityCursedMetamorphMixin {
    @Inject(method = "valid", at = @At("HEAD"), cancellable = true)
    private void spdBridge$excludeTalentWindow(Item origin, Char user, Ballistica bolt, boolean positiveOnly,
                                               CallbackInfoReturnable<Boolean> cir) {
        // The positive variant opens a local talent window. The native rarity table retries
        // invalid rolls, so Resin and Wild Energy still get a real effect of the same rarity.
        if (Authority.active() && positiveOnly) cir.setReturnValue(false);
    }
}
