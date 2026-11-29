package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.RecallInscription;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.HolyTome;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.InventoryStone;
import com.watabou.utils.Bundle;
import com.watabou.utils.Bundlable;
import com.watabou.utils.Callback;
import com.watabou.utils.Reflection;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.MirrorBundles;
import dev.spdmaker.bridge.RegisteredInscription;
import dev.spdmaker.bridge.RoomPrompts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = RecallInscription.class, remap = false)
abstract class RecallInscriptionMixin {
    @Inject(method = "onCast", at = @At("HEAD"), cancellable = true)
    private void spdBridge$registeredRecall(HolyTome tome, Hero hero, CallbackInfo ci) {
        if (RegisteredInscription.cast((RecallInscription) (Object) this, tome, hero)) ci.cancel();
    }

    @Redirect(method = "onCast", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/items/scrolls/Scroll;doRead()V"))
    private void spdBridge$readRecalledScroll(Scroll scroll, HolyTome tome, Hero hero) {
        if (Authority.active()) RoomPrompts.useGeneratedInscription(hero, scroll, scroll::doRead);
        else scroll.doRead();
    }

    @Redirect(method = "onCast", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/items/stones/InventoryStone;directActivate()V"))
    private void spdBridge$useRecalledStone(InventoryStone stone, HolyTome tome, Hero hero) {
        if (Authority.active()) RoomPrompts.useGeneratedInscription(hero, stone, stone::directActivate);
        else stone.directActivate();
    }

    @Redirect(method = "onCast", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/ShatteredPixelDungeon;runOnRenderThread(Lcom/watabou/utils/Callback;)V"))
    private void spdBridge$runRecalledThrowInAuthority(Callback callback, HolyTome tome, Hero hero) {
        if (Authority.active()) RoomPrompts.throwRecalledStone(hero, callback::call);
        else ShatteredPixelDungeon.runOnRenderThread(callback);
    }

    @Inject(method = "canCast", at = @At("RETURN"), cancellable = true)
    private void spdBridge$knownInscription(Hero hero, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue()) return;
        Item item = RegisteredInscription.remembered(hero.buff(RecallInscription.UsedItemTracker.class));
        if (item != null && !RegisteredInscription.available(item)) cir.setReturnValue(false);
    }
}

@Mixin(value = RecallInscription.UsedItemTracker.class, remap = false)
abstract class RecallItemTrackerMixin implements RegisteredInscription.Tracker {
    @Unique private static final String SPD_BRIDGE_ITEM = "spd_bridge.inscription_item";
    @Unique private Item spdBridge$inscription;
    @Shadow public Class<? extends Item> item;

    @Override public void spdBridge$remember(Item item) { spdBridge$inscription = item; }
    @Override public Item spdBridge$remembered() {
        // Native uses can replace the class tracker without setting our payload.
        return spdBridge$inscription != null && spdBridge$inscription.getClass() == item ? spdBridge$inscription : null;
    }

    @Inject(method = "storeInBundle", at = @At("RETURN"))
    private void spdBridge$storeInscription(Bundle bundle, CallbackInfo ci) {
        if (!MirrorBundles.capturing()) bundle.put(SPD_BRIDGE_ITEM, spdBridge$remembered());
    }

    @Inject(method = "restoreFromBundle", at = @At("RETURN"))
    private void spdBridge$restoreInscription(Bundle bundle, CallbackInfo ci) {
        Bundlable restored = MirrorBundles.active() == null && bundle.contains(SPD_BRIDGE_ITEM)
                ? bundle.get(SPD_BRIDGE_ITEM) : null;
        spdBridge$inscription = restored instanceof Item ? (Item) restored : null;
    }

    @Redirect(method = "desc", at = @At(value = "INVOKE", target =
            "Lcom/watabou/utils/Reflection;newInstance(Ljava/lang/Class;)Ljava/lang/Object;"))
    private Object spdBridge$inscriptionName(Class<?> type) {
        Item remembered = spdBridge$remembered();
        return remembered == null ? Reflection.newInstance(type) : remembered;
    }
}
