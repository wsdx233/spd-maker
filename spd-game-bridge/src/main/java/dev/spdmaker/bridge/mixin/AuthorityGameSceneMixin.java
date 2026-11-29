package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.effects.TargetedCell;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.watabou.noosa.particles.Emitter;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.GameEvents;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.bridge.RoomItemArt;
import dev.spdmaker.bridge.RoomPrompts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = GameScene.class, remap = false)
abstract class AuthorityGameSceneMixin {
    @Inject(method = {"ready", "checkKeyHold", "resetKeyHold", "bossSlain", "updateKeyDisplay",
            "add(Lcom/shatteredpixel/shatteredpixeldungeon/effects/EmoIcon;)V"},
            at = @At("HEAD"), cancellable = true)
    private static void spdBridge$skipSceneViews(CallbackInfo ci) {
        if (Authority.active()) ci.cancel();
    }

    @Inject(method = "addSprite", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$bindDetachedMob(Mob mob, CallbackInfo ci) {
        if (!Authority.active()) return;
        Authority.bind(mob);
        ci.cancel();
    }

    @Inject(method = "pickUp", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$pickup(Item item, int cell, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomEffects.pickup(item, cell, false);
        ci.cancel();
    }

    @Inject(method = "pickUpJournal", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$pickupJournal(Item item, int cell, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomEffects.pickup(item, cell, true);
        ci.cancel();
    }

    @Inject(method = {"cancel", "cancelCellSelector"}, at = @At("HEAD"), cancellable = true)
    private static void spdBridge$noCellSelector(CallbackInfoReturnable<Boolean> cir) {
        if (Authority.active()) cir.setReturnValue(false);
    }

    @Inject(method = "selectCell", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$selectCell(CellSelector.Listener listener, CallbackInfo ci) {
        if (RoomPrompts.cell(listener)) ci.cancel();
        else if (Authority.active()) {
            Authority.requirePresentation("Target selection requires a player decision");
            ci.cancel();
        }
    }

    @Inject(method = "selectItem", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$selectItem(WndBag.ItemSelector selector, CallbackInfoReturnable<WndBag> cir) {
        if (RoomPrompts.item(selector)) cir.setReturnValue(null);
        else if (Authority.active()) {
            Authority.requirePresentation("Item selection requires a player decision");
            cir.setReturnValue(null);
        }
    }

    @Inject(method = "show", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$noWindow(CallbackInfo ci) {
        Authority.requirePresentation("This action needs a window that is not available in rooms yet");
        if (Authority.active()) ci.cancel();
    }

    @Inject(method = "targetedCell(IF)Lcom/shatteredpixel/shatteredpixeldungeon/effects/TargetedCell;",
            at = @At("HEAD"), cancellable = true)
    private static void spdBridge$trackTargetedCell(int pos, float delay, CallbackInfoReturnable<TargetedCell> cir) {
        if (!Authority.active()) return;
        TargetedCell marker = TargetedCell.cells.get(pos);
        if (marker == null) {
            marker = new TargetedCell();
            marker.pos = pos;
            TargetedCell.cells.put(pos, marker);
        }
        marker.time = Actor.now() + delay;
        cir.setReturnValue(marker);
    }

    @Inject(method = {"emitter", "floorEmitter"}, at = @At("HEAD"), cancellable = true)
    private static void spdBridge$nullEmitter(CallbackInfoReturnable<Emitter> cir) {
        if (Authority.active()) cir.setReturnValue(Authority.emitter());
    }

    @Inject(method = "add(Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/Mob;F)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$spawnMob(Mob mob, float delay, CallbackInfo ci) {
        if (!Authority.active()) return;
        Dungeon.level.mobs.add(mob);
        Authority.bind(mob);
        Actor.addDelayed(mob, (float) Math.ceil(Actor.now() + delay) - Actor.now());
        mob.spendToWhole();
        GameEvents.spawned(mob);
        ci.cancel();
    }

    @Inject(method = "add(Lcom/shatteredpixel/shatteredpixeldungeon/items/Heap;)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$bindHeap(Heap heap, CallbackInfo ci) {
        if (!Authority.active()) return;
        Authority.bind(heap);
        ci.cancel();
    }

    @Inject(method = "discard", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$bindDiscardedHeap(Heap heap, CallbackInfo ci) {
        if (!Authority.active()) return;
        Authority.bind(heap);
        RoomEffects.itemFall(heap);
        // Vanilla callers sometimes bounce the newly created DiscardedItemSprite after discard().
        ((RoomItemArt.SpritePresentation) heap.sprite).spdBridge$roomDiscarded();
        ci.cancel();
    }
}
