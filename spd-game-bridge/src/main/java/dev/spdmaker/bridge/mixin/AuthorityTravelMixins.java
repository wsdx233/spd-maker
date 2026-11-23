package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.GreaterHaste;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Levitation;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ExoticScroll;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfPassage;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.Chasm;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.PitfallTrap;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.Trap;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomPrompts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

@Mixin(value = Chasm.class, remap = false)
abstract class AuthorityChasmMixin {
    @Inject(method = "heroJump", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$skipSoloJumpPrompt(CallbackInfo ci) {
        if (Authority.active()) ci.cancel();
    }

    @Inject(method = "heroFall", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$queueFall(int cell, CallbackInfo ci) {
        if (!Authority.active()) return;
        if (Dungeon.hero.isAlive()) {
            String error = Authority.requestTravel(Dungeon.hero, Authority.Travel.FALL, cell);
            if (error != null) GLog.w(error);
        }
        ci.cancel();
    }

    @Inject(method = "mobFall", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$fallWithoutMobSprite(Mob mob, CallbackInfo ci) {
        if (!Authority.active()) return;
        // Room mobs have logical CharSprites, not the MobSprite used by the solo fall animation.
        if (mob.isAlive()) {
            Buff.prolong(mob, Trap.HazardAssistTracker.class, Trap.HazardAssistTracker.DURATION);
            mob.die(Chasm.class);
        }
        ci.cancel();
    }
}

@Mixin(value = Hero.class, remap = false)
abstract class AuthorityChasmMovementMixin {
    @Inject(method = "getCloser", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/levels/features/Chasm;heroJump(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;)V"),
            locals = LocalCapture.CAPTURE_FAILHARD)
    private void spdBridge$confirmJump(int target, CallbackInfoReturnable<Boolean> cir, int step, float delay) {
        if (!Authority.active()) return;
        Hero hero = (Hero) (Object) this;
        Level level = Dungeon.level;
        int origin = hero.pos;
        RoomPrompts.options(hero, null, Messages.get(Chasm.class, "chasm"), Messages.get(Chasm.class, "jump"),
                new String[]{Messages.get(Chasm.class, "yes"), Messages.get(Chasm.class, "no")}, choice -> {
                    if (choice == null || choice != 0) return;
                    Levitation levitation = hero.buff(Levitation.class);
                    float moveDelay = hero.buff(GreaterHaste.class) == null ? 1 : 0;
                    if (Dungeon.level != level || hero.pos != origin || (hero.flying
                            && (levitation == null || !levitation.detachesWithinDelay(moveDelay / hero.speed())))) {
                        Authority.requirePresentation("That jump is no longer available");
                        return;
                    }
                    String error = Authority.requestTravel(hero, Authority.Travel.JUMP, step);
                    if (error != null) {
                        Authority.requirePresentation(error);
                        return;
                    }
                    hero.flying = false;
                    hero.remove(levitation); // As in Hero.getCloser: do not press the old cell on detachment.
                    hero.spendAndNextConstant(Actor.TICK);
                });
    }
}

@Mixin(value = Level.class, remap = false)
abstract class AuthorityChasmOccupancyMixin {
    @Shadow public boolean[] pit;

    @Inject(method = "occupyCell", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/levels/Level;pit:[Z"), cancellable = true)
    private void spdBridge$checkAnyHero(Char character, CallbackInfo ci) {
        // Forced movement may occupy a teammate's cell while a different hero is routed.
        if (!Authority.active() || !(character instanceof Hero) || !pit[character.pos]) return;
        if (character.isAlive()) {
            String error = Authority.requestTravel((Hero) character, Authority.Travel.FALL, character.pos);
            if (error != null) GLog.w(error);
        }
        ci.cancel();
    }
}

@Mixin(value = PitfallTrap.DelayedPit.class, remap = false)
abstract class AuthorityPitfallMixin {
    @Shadow public boolean ignoreAllies;

    @Redirect(method = "act", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/Actor;findChar(I)Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;"))
    private Char spdBridge$checkAllHeroes(int cell) {
        Char character = Actor.findChar(cell);
        if (!Authority.active() || !(character instanceof Hero)) return character;
        // Vanilla assumes every character except Dungeon.hero is a Mob. Continue processing other cells and heaps.
        if (character.isAlive() && !character.flying
                && !(character.alignment == Char.Alignment.NEUTRAL && Char.hasProp(character, Char.Property.IMMOVABLE))
                && !(character.alignment == Char.Alignment.ALLY && ignoreAllies)) {
            String error = Authority.requestTravel((Hero) character, Authority.Travel.FALL, cell);
            if (error != null) GLog.w(error);
        }
        return null;
    }
}

@Mixin(value = ScrollOfPassage.class, remap = false)
abstract class AuthorityPassageMixin extends ExoticScroll {
    @Inject(method = "doRead", at = @At("HEAD"), cancellable = true)
    private void spdBridge$passageWithoutScene(CallbackInfo ci) {
        if (!Authority.active()) return;
        ci.cancel();
        String error = Authority.requestTravel(curUser, Authority.Travel.PASSAGE, -1);
        if (error != null) {
            Authority.requirePresentation(error);
            GLog.w(error);
            return;
        }
        detach(curUser.belongings.backpack);
        identify();
        readAnimation();
    }
}
