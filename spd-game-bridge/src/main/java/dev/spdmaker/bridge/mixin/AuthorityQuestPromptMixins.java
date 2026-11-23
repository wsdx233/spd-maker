package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Blacksmith;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Ghost;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Imp;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.VaultMirror;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.VaultTokenDoor;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Wandmaker;
import dev.spdmaker.bridge.QuestRoomPrompts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Ghost.class, remap = false)
abstract class AuthorityGhostPromptMixin {
    @Inject(method = "interact", at = @At("HEAD"), cancellable = true)
    private void spdBridge$questPrompt(Char customer, CallbackInfoReturnable<Boolean> cir) {
        if (QuestRoomPrompts.ghost((Ghost) (Object) this, customer)) cir.setReturnValue(true);
    }
}

@Mixin(value = Wandmaker.class, remap = false)
abstract class AuthorityWandmakerPromptMixin {
    @Inject(method = "interact", at = @At("HEAD"), cancellable = true)
    private void spdBridge$questPrompt(Char customer, CallbackInfoReturnable<Boolean> cir) {
        if (QuestRoomPrompts.wandmaker((Wandmaker) (Object) this, customer)) cir.setReturnValue(true);
    }
}

@Mixin(value = Blacksmith.class, remap = false)
abstract class AuthorityBlacksmithPromptMixin {
    @Inject(method = "interact", at = @At("HEAD"), cancellable = true)
    private void spdBridge$questPrompt(Char customer, CallbackInfoReturnable<Boolean> cir) {
        if (QuestRoomPrompts.blacksmith((Blacksmith) (Object) this, customer)) cir.setReturnValue(true);
    }
}

@Mixin(value = Imp.class, remap = false)
abstract class AuthorityImpPromptMixin {
    @Inject(method = "interact", at = @At("HEAD"), cancellable = true)
    private void spdBridge$questPrompt(Char customer, CallbackInfoReturnable<Boolean> cir) {
        if (QuestRoomPrompts.imp((Imp) (Object) this, customer)) cir.setReturnValue(true);
    }
}

@Mixin(value = VaultTokenDoor.class, remap = false)
abstract class AuthorityVaultTokenDoorPromptMixin {
    @Inject(method = "interact", at = @At("HEAD"), cancellable = true)
    private void spdBridge$questPrompt(Char customer, CallbackInfoReturnable<Boolean> cir) {
        if (QuestRoomPrompts.vaultDoor((VaultTokenDoor) (Object) this, customer)) cir.setReturnValue(false);
    }
}

@Mixin(value = VaultMirror.class, remap = false)
abstract class AuthorityVaultMirrorPromptMixin {
    @Inject(method = "interact", at = @At("HEAD"), cancellable = true)
    private void spdBridge$questPrompt(Char customer, CallbackInfoReturnable<Boolean> cir) {
        if (QuestRoomPrompts.vaultMirror((VaultMirror) (Object) this, customer)) cir.setReturnValue(false);
    }
}
