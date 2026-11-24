package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Belongings;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroAction;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.Ankh;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.HolyDart;
import com.watabou.noosa.Game;
import com.watabou.utils.Callback;
import com.watabou.utils.PathFinder;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomPrompts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;

@Mixin(value = Hero.class, remap = false)
abstract class AuthorityHeroMixin extends Char implements Authority.HeroAccess {
    @Shadow private Char attackTarget;
    @Shadow private ArrayList<Mob> visibleEnemies;
    @Shadow public ArrayList<Mob> mindVisionEnemies;
    @Unique private int spdBridge$interrupts;
    @Unique private boolean spdBridge$continuing;

    @Override public int authorityInterrupts() { return spdBridge$interrupts; }

    @Override public PathFinder.Path authorityPath() { return path; }

    @Override public void authorityContinueAction() {
        spdBridge$continuing = true;
        try {
            ((Hero) (Object) this).act();
        } finally {
            spdBridge$continuing = false;
        }
    }

    @Inject(method = "interrupt()V", at = @At("HEAD"))
    private void spdBridge$trackInterrupt(CallbackInfo ci) {
        if (Authority.active()) spdBridge$interrupts++;
    }

    @Override public void authorityClearFloorState() {
        path = null;
        attackTarget = null;
        visibleEnemies.clear();
        mindVisionEnemies.clear();
    }

    @Redirect(method = "act()Z", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;checkVisibleMobs()V"))
    private void spdBridge$preserveExplicitAction(Hero hero) {
        HeroAction action = hero.curAction;
        hero.checkVisibleMobs();
        if (Authority.active() && !spdBridge$continuing && hero.isAlive()) hero.curAction = action;
    }

    @Redirect(method = "actBuy", at = @At(value = "INVOKE",
            target = "Lcom/watabou/noosa/Game;runOnRenderThread(Lcom/watabou/utils/Callback;)V"))
    private void spdBridge$openShopPurchase(Callback nativeWindow) {
        if (!RoomPrompts.buy((Hero) (Object) this)) Game.runOnRenderThread(nativeWindow);
    }

    @Inject(method = "shoot", at = @At("HEAD"), cancellable = true, require = 1)
    private void spdBridge$protectTeammateFromShot(Char target, MissileWeapon weapon, CallbackInfoReturnable<Boolean> cir) {
        if (!(weapon instanceof HolyDart) && Authority.roomTeammates(this, target)) cir.setReturnValue(false);
    }

    @Inject(method = "attack(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;FFF)Z",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void spdBridge$protectTeammateFromAttack(Char target, float damageMultiplier, float damageBonus,
                                                  float accuracyMultiplier, CallbackInfoReturnable<Boolean> cir) {
        Hero hero = (Hero) (Object) this;
        if (Authority.roomTeammates(hero, target) && !(hero.belongings.attackingWeapon() instanceof HolyDart)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "damage(ILjava/lang/Object;)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$routeVictim(int damage, Object source, CallbackInfo ci) {
        Hero hero = (Hero) (Object) this;
        if (!Authority.active() || hero == Dungeon.hero) return;
        for (Authority.Member member : Authority.members()) {
            if (member.hero() == hero) {
                try (Authority.Scope ignored = Authority.routeMember(member)) {
                    hero.damage(damage, source);
                }
                ci.cancel();
                return;
            }
        }
    }

    @Redirect(method = "die(Ljava/lang/Object;)V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Belongings;getAllItems(Ljava/lang/Class;)Ljava/util/ArrayList;"))
    private ArrayList<Ankh> spdBridge$onlyInstantResurrection(Belongings belongings, Class<Ankh> type) {
        ArrayList<Ankh> ankhs = belongings.getAllItems(type);
        // The unblessed Ankh opens a solo-only window. Leave it in the pack and let the party revive instead.
        if (Authority.active()) ankhs.removeIf(ankh -> !ankh.isBlessed());
        return ankhs;
    }

    @Redirect(method = "die(Ljava/lang/Object;)V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/Actor;fixTime()V"))
    private void spdBridge$preserveClock() {
        if (!Authority.active()) Actor.fixTime();
    }

    @Inject(method = "reallyDie", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$keepPartyAlive(Object cause, CallbackInfo ci) {
        if (Authority.active()) {
            if (cause instanceof Hero.Doom) ((Hero.Doom) cause).onDeath();
            ci.cancel();
        }
    }
}
