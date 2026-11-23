package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroAction;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.AttackIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.QuickSlotButton;
import com.watabou.utils.Random;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.Collection;

@Mixin(value = AttackIndicator.class, remap = false)
abstract class NativeAttackIndicatorMixin {
    @Shadow private static AttackIndicator instance;
    @Shadow private Mob lastTarget;
    @Shadow private boolean enabled;

    @Inject(method = "updateState()V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$guardMissingHud(CallbackInfo ci) {
        if (NativePlay.roomRender() && instance == null) ci.cancel();
    }

    @Redirect(method = "checkEnemies()V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;canAttack(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;)Z"))
    private boolean spdBridge$canAttackVisible(Hero hero, Char target) {
        return (!NativePlay.roomRender() || hero.isAlive() && NativePlay.validTarget(target)) && hero.canAttack(target);
    }

    @Redirect(method = "checkEnemies()V", at = @At(value = "INVOKE", target =
            "Ljava/util/ArrayList;contains(Ljava/lang/Object;)Z"))
    private boolean spdBridge$keepPreferredAttack(ArrayList<Mob> options, Object previous) {
        Char preferred = QuickSlotButton.lastTarget;
        if (NativePlay.roomRender() && preferred != previous && options.contains(preferred)) return false;
        return options.contains(previous);
    }

    @Inject(method = "target", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$rememberRoomTarget(Char target, CallbackInfo ci) {
        if (!NativePlay.roomRender()) return;
        NativePlay.rememberTarget(target);
        ci.cancel();
    }

    @Redirect(method = "checkEnemies()V", at = @At(value = "INVOKE", target =
            "Lcom/watabou/utils/Random;element(Ljava/util/Collection;)Ljava/lang/Object;"))
    private Object spdBridge$preferCurrentTarget(Collection<Mob> options) {
        if (!NativePlay.roomRender()) return Random.element(options);
        Mob selected = null;
        int lowestId = Integer.MAX_VALUE;
        for (Mob mob : options) {
            if (mob == QuickSlotButton.lastTarget) return mob;
            int id = NativePlay.projectedActorId(mob);
            if (selected == null || id < lowestId) {
                selected = mob;
                lowestId = id;
            }
        }
        return selected;
    }

    @Inject(method = "onClick()V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/ui/Tag;onClick()V", shift = At.Shift.AFTER), cancellable = true)
    private void spdBridge$attackActorNotCell(CallbackInfo ci) {
        ci.cancel(); // The attack button never submits a map click.
        Hero hero = Dungeon.hero;
        Mob target = lastTarget;
        if (!enabled || hero == null || !hero.ready || !hero.isAlive() || target == null || !target.isActive()
                || target.invisible != 0 || target.alignment != Char.Alignment.ENEMY) return;
        if (NativePlay.active()) {
            if (NativePlay.validTarget(target) && !GameScene.interfaceBlockingHero()) {
                NativePlay.controller().attack(NativePlay.projectedActorId(target));
            }
            return; // The room, not the local actor thread, resolves this attack.
        }
        if (Actor.findChar(target.pos) != target || !hero.canAttack(target)) return;
        if (target.heroShouldInteract()) {
            if (!target.canInteract(hero)) return;
            hero.curAction = new HeroAction.Interact(target);
        } else {
            hero.curAction = new HeroAction.Attack(target);
        }
        hero.next();
    }
}
