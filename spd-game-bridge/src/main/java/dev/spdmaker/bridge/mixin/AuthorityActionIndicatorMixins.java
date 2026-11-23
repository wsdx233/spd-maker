package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Combo;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MonkEnergy;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Preparation;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HolyTome;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.ActionIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.QuickSlotButton;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RoomActionIndicator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ActionIndicator.class, remap = false)
abstract class AuthorityActionIndicatorMixin {
    @Inject(method = "setAction", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$set(ActionIndicator.Action action, CallbackInfo ci) {
        if (Authority.indicatorChanged(action, true)) ci.cancel();
    }

    @Inject(method = "clearAction(Lcom/shatteredpixel/shatteredpixeldungeon/ui/ActionIndicator$Action;)V",
            at = @At("HEAD"), cancellable = true)
    private static void spdBridge$clear(ActionIndicator.Action action, CallbackInfo ci) {
        if (Authority.indicatorChanged(action, false)) ci.cancel();
    }

    @Redirect(method = "onClick", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/ui/ActionIndicator$Action;doAction()V"))
    private void spdBridge$activate(ActionIndicator.Action action) {
        NativePlay.Controller room = NativePlay.controller();
        if (room == null) action.doAction();
        else if (action instanceof Buff) {
            room.activateSkill(((Buff) action).id());
        }
    }
}

@Mixin(value = Combo.class, remap = false)
abstract class AuthorityComboActionMixin implements RoomActionIndicator.ComboSelection {
    @Shadow private static Combo.ComboMove moveBeingUsed;

    @Override public Combo.ComboMove authorityComboMove() { return moveBeingUsed; }
    @Override public void authorityComboMove(Combo.ComboMove move) { moveBeingUsed = move; }

    @Inject(method = "doAction", at = @At("HEAD"), cancellable = true)
    private void spdBridge$chooseMove(CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomActionIndicator.combo((Combo) (Object) this);
        ci.cancel();
    }

    @Redirect(method = "useMove", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/scenes/GameScene;selectCell(Lcom/shatteredpixel/shatteredpixeldungeon/scenes/CellSelector$Listener;)V"))
    private void spdBridge$targetMove(CellSelector.Listener listener, Combo.ComboMove move) {
        if (!Authority.active()) {
            GameScene.selectCell(listener);
            return;
        }
        RoomActionIndicator.selectCombo((Combo) (Object) this, this, move, listener);
    }
}

@Mixin(value = MonkEnergy.class, remap = false)
abstract class AuthorityMonkActionMixin {
    @Inject(method = "doAction", at = @At("HEAD"), cancellable = true)
    private void spdBridge$chooseAbility(CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomActionIndicator.monk((MonkEnergy) (Object) this);
        ci.cancel();
    }
}

@Mixin(value = Preparation.class, remap = false)
abstract class AuthorityPreparationActionMixin {
    @Redirect(method = "doAction", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/scenes/GameScene;selectCell(Lcom/shatteredpixel/shatteredpixeldungeon/scenes/CellSelector$Listener;)V"))
    private void spdBridge$targetAttack(CellSelector.Listener listener) {
        if (!Authority.active()) {
            GameScene.selectCell(listener);
            return;
        }
        RoomActionIndicator.selectPreparation((Preparation) (Object) this, listener);
    }
}

@Mixin(value = HolyTome.TomeRecharge.class, remap = false)
abstract class AuthorityTomeRechargeActionMixin {
    @Redirect(method = "doAction", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/ui/QuickSlotButton;useTargeting(I)V"))
    private void spdBridge$noQuickslotWidget(int slot) {
        if (!Authority.active()) QuickSlotButton.useTargeting(slot);
    }
}
