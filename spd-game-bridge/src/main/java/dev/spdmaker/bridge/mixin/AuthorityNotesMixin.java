package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import dev.spdmaker.bridge.Authority;
import java.util.ArrayList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Notes.class, remap = false)
abstract class AuthorityNotesMixin {
    @Shadow private static ArrayList<Notes.Record> records;
    @Shadow protected static int nextCustomID;

    @Inject(method = "reset()V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$swapNotes(CallbackInfo ci) {
        Authority.NotesState state = Authority.notesExchange();
        if (state == null) return;
        ArrayList<Notes.Record> previous = records;
        int previousId = nextCustomID;
        records = state.records;
        nextCustomID = state.nextCustomId;
        state.records = previous;
        state.nextCustomId = previousId;
        ci.cancel();
    }
}
