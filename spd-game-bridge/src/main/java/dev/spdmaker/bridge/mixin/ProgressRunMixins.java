package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.GamesInProgress;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndChallenges;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndGame;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndGameInProgress;
import com.watabou.utils.Bundle;
import dev.spdmaker.bridge.ModProgress;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Dungeon.class)
abstract class ProgressDungeonPreviewMixin {
    @Inject(method = "preview", at = @At("RETURN"))
    private static void spdBridge$remember(GamesInProgress.Info info, Bundle bundle, CallbackInfo ci) {
        ModProgress.rememberPreview(info, bundle);
    }
}

@Mixin(GamesInProgress.class)
abstract class ProgressGamesInProgressMixin {
    @Inject(method = "set(I)V", at = @At("RETURN"))
    private static void spdBridge$remember(int slot, CallbackInfo ci) {
        ModProgress.rememberPreview(GamesInProgress.check(slot), null);
    }
}

@Mixin(WndGameInProgress.class)
abstract class ProgressSavedRunMixin {
    @Redirect(method = "<init>(I)V", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/GamesInProgress$Info;challenges:I"))
    private int spdBridge$showChallengeButton(GamesInProgress.Info info) {
        return info.challenges != 0 || ModProgress.previewChallenges(info).isEmpty() ? info.challenges : 1;
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.windows.WndGameInProgress$1", remap = false)
abstract class ProgressSavedRunButtonMixin {
    @Shadow @Final private GamesInProgress.Info val$info;

    @Redirect(method = "onClick()V", at = @At(value = "NEW", target =
            "(IZ)Lcom/shatteredpixel/shatteredpixeldungeon/windows/WndChallenges;"))
    private WndChallenges spdBridge$savedChallengeList(int mask, boolean editable) {
        return ModProgress.previewWindow(mask, val$info);
    }
}

@Mixin(WndGame.class)
abstract class ProgressGameMenuMixin {
    @Redirect(method = "<init>()V", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/Dungeon;challenges:I"))
    private int spdBridge$showChallengeButton() {
        return Dungeon.challenges != 0 || ModProgress.runChallenges().isEmpty() ? Dungeon.challenges : 1;
    }
}
