package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashSet;

/** Native UI queries the visible mirror; the scheduler's own tables remain untouched. */
@Mixin(value = Actor.class, remap = false)
abstract class NativeActorLookupMixin {
    @Inject(method = "findChar(I)Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$visibleOccupant(int cell, CallbackInfoReturnable<Char> cir) {
        NativePlay.ActorProjection view = NativePlay.actorProjection();
        if (view != null) cir.setReturnValue(view.atCell(cell));
    }

    @Inject(method = "findById(I)Lcom/shatteredpixel/shatteredpixeldungeon/actors/Actor;", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$visibleActor(int id, CallbackInfoReturnable<Actor> cir) {
        NativePlay.ActorProjection view = NativePlay.actorProjection();
        if (view != null) cir.setReturnValue(view.byId(id));
    }

    @Inject(method = "chars()Ljava/util/HashSet;", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$visibleChars(CallbackInfoReturnable<HashSet<Char>> cir) {
        NativePlay.ActorProjection view = NativePlay.actorProjection();
        if (view != null) cir.setReturnValue(view.chars());
    }
}
