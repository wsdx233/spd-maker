package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.effects.Identification;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.InventoryStone;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfIntuition;
import com.shatteredpixel.shatteredpixeldungeon.journal.Catalog;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RegisteredIntuition;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = StoneOfIntuition.class, remap = false)
abstract class RegisteredIntuitionMixin extends InventoryStone {
    @Inject(method = "usableOnItem", at = @At("HEAD"), cancellable = true)
    private void spdBridge$registeredCandidate(Item item, CallbackInfoReturnable<Boolean> cir) {
        if (RegisteredIntuition.registered(item)) cir.setReturnValue(RegisteredIntuition.selectable(item));
    }

    @Inject(method = "onItemSelected", at = @At("HEAD"), cancellable = true)
    private void spdBridge$guessRegistered(Item item, CallbackInfo ci) {
        if (!RegisteredIntuition.registered(item)) return;
        ci.cancel();
        Hero hero = curUser;
        if (hero == null || hero.buff(MagicImmune.class) != null) return;
        RegisteredIntuition.guess(hero, (StoneOfIntuition) (Object) this, item, anonymous, correct -> {
            if (hero.buff(MagicImmune.class) != null) return;
            setCurrent(hero);
            useAnimation();
            if (correct) {
                item.identify();
                GLog.p(Messages.get(StoneOfIntuition.WndGuess.class, "correct"));
                if (Authority.active()) RoomEffects.identify(hero);
                else hero.sprite.parent.add(new Identification(hero.sprite.center().offset(0, -16)));
            } else GLog.w(Messages.get(StoneOfIntuition.WndGuess.class, "incorrect"));
            if (!anonymous) {
                Catalog.countUse(StoneOfIntuition.class);
                StoneOfIntuition.IntuitionUseTracker tracker = hero.buff(StoneOfIntuition.IntuitionUseTracker.class);
                if (tracker == null) Buff.affect(hero, StoneOfIntuition.IntuitionUseTracker.class);
                else {
                    detach(hero.belongings.backpack);
                    tracker.detach();
                }
                Talent.onRunestoneUsed(hero, hero.pos, StoneOfIntuition.class);
            }
        });
    }
}
