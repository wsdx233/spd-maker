package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.journal.Document;
import com.shatteredpixel.shatteredpixeldungeon.journal.Journal;
import com.watabou.utils.Bundle;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.ModJournal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.IOException;

@Mixin(value = Journal.class, remap = false)
abstract class JournalMixin {
    @Shadow static boolean saveNeeded;

    @Inject(method = {"loadGlobal()V", "saveGlobal(Z)V"}, at = @At("HEAD"), cancellable = true)
    private static void spdBridge$noAuthorityJournal(CallbackInfo ci) {
        if (Authority.active()) ci.cancel();
    }

    @Redirect(method = "loadGlobal()V", at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/journal/Document;restore(Lcom/watabou/utils/Bundle;)V"))
    private static void spdBridge$restore(Bundle bundle) {
        Document.restore(bundle);
        ModJournal.restore(bundle);
    }

    @Redirect(method = "saveGlobal(Z)V", at = @At(value = "FIELD",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/journal/Journal;saveNeeded:Z", opcode = 178))
    private static boolean spdBridge$saveNeeded() {
        return saveNeeded || ModJournal.dirty();
    }

    @Redirect(method = "saveGlobal(Z)V", at = @At(value = "INVOKE",
            target = "Lcom/watabou/utils/FileUtils;bundleToFile(Ljava/lang/String;Lcom/watabou/utils/Bundle;)V"))
    private static void spdBridge$save(String path, Bundle bundle) throws IOException {
        ModJournal.save(path, bundle);
    }
}
