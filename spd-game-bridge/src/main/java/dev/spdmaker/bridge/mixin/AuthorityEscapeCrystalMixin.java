package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.EscapeCrystal;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.MirrorBundles;
import dev.spdmaker.bridge.RoomVault;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;
import com.watabou.utils.Bundle;

@Mixin(value = EscapeCrystal.class, remap = false)
abstract class AuthorityEscapeCrystalMixin implements RoomVault.CrystalAccess {
    @Override @Invoker("leaveVault")
    public abstract void authorityLeaveVault(Item reward, int score);

    @Inject(method = "execute", at = @At(value = "NEW", target =
            "com/shatteredpixel/shatteredpixeldungeon/windows/WndTitledMessage"), cancellable = true)
    private void spdBridge$tooEarly(Hero hero, String action, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomVault.cannotLeaveYet(hero, (EscapeCrystal) (Object) this);
        ci.cancel();
    }

    @Inject(method = "execute", at = @At(value = "NEW", target =
            "com/shatteredpixel/shatteredpixeldungeon/items/quest/EscapeCrystal$1"), cancellable = true,
            locals = LocalCapture.CAPTURE_FAILHARD)
    private void spdBridge$escapePrompt(Hero hero, String action, CallbackInfo ci, int score, String text) {
        if (!Authority.active()) return;
        RoomVault.confirmEscape(hero, (EscapeCrystal) (Object) this, score, text);
        ci.cancel();
    }

    @Inject(method = "execute", at = @At(value = "NEW", target =
            "com/shatteredpixel/shatteredpixeldungeon/windows/WndError"), cancellable = true)
    private void spdBridge$invalidCrystal(Hero hero, String action, CallbackInfo ci) {
        if (!Authority.active()) return;
        EscapeCrystal crystal = (EscapeCrystal) (Object) this;
        String error = Messages.get(crystal, "error_start") + " "
                + Messages.get(crystal, RoomVault.hasStash(crystal) ? "error_with_items" : "error_no_items");
        Authority.requirePresentation(error);
        GLog.w(error);
        ci.cancel();
    }

    @Inject(method = "leaveVault", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/npcs/Imp$Quest;isOld()Z"), cancellable = true)
    private void spdBridge$leaveTransitionToRoom(Item reward, int score, CallbackInfo ci) {
        // Healing, reward conversion and stash restoration ran in vanilla. Complete the shared quest once.
        if (Authority.active()) ci.cancel();
    }

    @Inject(method = "storeInBundle", at = @At("RETURN"))
    private void spdBridge$hideStash(Bundle bundle, CallbackInfo ci) {
        MirrorBundles.omitPrivateField(bundle, EscapeCrystal.STORED_ITEMS);
    }
}
