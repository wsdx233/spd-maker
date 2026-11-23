package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.journal.Document;
import dev.spdmaker.bridge.Authority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Document.class, remap = false)
abstract class AuthorityDocumentMixin {
    @Inject(method = {"findPage(Ljava/lang/String;)Z", "readPage(Ljava/lang/String;)Z",
            "deletePage(Ljava/lang/String;)Z", "unreadPage(Ljava/lang/String;)Z"},
            at = @At("HEAD"), cancellable = true)
    private void spdBridge$skipDocuments(CallbackInfoReturnable<Boolean> cir) {
        if (Authority.active()) cir.setReturnValue(false);
    }
}
