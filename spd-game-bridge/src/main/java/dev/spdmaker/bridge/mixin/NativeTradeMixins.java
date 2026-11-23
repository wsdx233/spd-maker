package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Shopkeeper;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTradeItem;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.watabou.noosa.Gizmo;
import dev.spdmaker.bridge.NativeTradePrompt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.IntConsumer;

@Mixin(value = WndTradeItem.class, remap = false)
abstract class NativeTradeWindowMixin implements NativeTradePrompt {
    @Shadow public abstract void hide();
    @Unique private IntConsumer spdBridge$tradeAnswer;
    @Unique private boolean spdBridge$remoteTrade;

    @Override public void roomTradeAnswer(IntConsumer answer) {
        spdBridge$remoteTrade = true;
        spdBridge$tradeAnswer = answer;
    }

    @Override public boolean roomTradeChoose(int target) {
        if (!spdBridge$remoteTrade) return false;
        spdBridge$answerTrade(target);
        hide();
        return true;
    }

    @Unique private void spdBridge$answerTrade(int target) {
        IntConsumer answer = spdBridge$tradeAnswer;
        spdBridge$tradeAnswer = null;
        if (answer != null) answer.accept(target);
    }

    @Inject(method = "hide()V", at = @At("HEAD"), allow = 1)
    private void spdBridge$cancelTrade(CallbackInfo ci) {
        spdBridge$answerTrade(0);
    }

    @Redirect(method = "hide()V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/npcs/Shopkeeper;sell()Lcom/shatteredpixel/shatteredpixeldungeon/windows/WndBag;"), allow = 1)
    private WndBag spdBridge$reopenSoloSellBag() {
        // The authority sends the next WndBag prompt after the trade closes.
        return spdBridge$remoteTrade ? null : Shopkeeper.sell();
    }
}

/** Sell one and buy. */
@Mixin(targets = {
        "com.shatteredpixel.shatteredpixeldungeon.windows.WndTradeItem$2",
        "com.shatteredpixel.shatteredpixeldungeon.windows.WndTradeItem$4"
}, remap = false)
abstract class NativeTradePrimaryButtonMixin {
    @Inject(method = "onClick()V", at = @At("HEAD"), cancellable = true, allow = 1)
    private void spdBridge$primary(CallbackInfo ci) {
        if (((Gizmo) (Object) this).parent instanceof NativeTradePrompt
                && ((NativeTradePrompt) ((Gizmo) (Object) this).parent).roomTradeChoose(1)) ci.cancel();
    }
}

/** Sell a single item, sell the entire stack, or steal. */
@Mixin(targets = {
        "com.shatteredpixel.shatteredpixeldungeon.windows.WndTradeItem$1",
        "com.shatteredpixel.shatteredpixeldungeon.windows.WndTradeItem$3",
        "com.shatteredpixel.shatteredpixeldungeon.windows.WndTradeItem$5"
}, remap = false)
abstract class NativeTradeSecondaryButtonMixin {
    @Inject(method = "onClick()V", at = @At("HEAD"), cancellable = true, allow = 1)
    private void spdBridge$secondary(CallbackInfo ci) {
        if (((Gizmo) (Object) this).parent instanceof NativeTradePrompt
                && ((NativeTradePrompt) ((Gizmo) (Object) this).parent).roomTradeChoose(2)) ci.cancel();
    }
}
