package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.ui.BossHealthBar;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;
import com.watabou.noosa.ui.Component;
import com.watabou.utils.Callback;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.MirrorBundles;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BossHealthBar.class, remap = false)
abstract class AuthorityBossBarMixin extends Component {
    @Shadow private static BossHealthBar instance;
    @Shadow private static Mob boss;
    @Shadow private static boolean bleeding;
    @Shadow private BuffIndicator buffs;

    @Unique private void spdBridge$hideRoomBoss() {
        visible = active = false;
        if (buffs != null) {
            BuffIndicator.setBossInstance(null);
            remove(buffs);
            buffs.destroy();
            buffs = null;
        }
    }

    @Inject(method = "assignBoss(Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/Mob;Z)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$routeBoss(Mob mob, boolean refresh, CallbackInfo ci) {
        if (Authority.active()) {
            Authority.boss(mob);
            ci.cancel();
        } else if (MirrorBundles.active() != null) {
            ci.cancel(); // A visible mob restore is not a boss assignment event.
        } else if (NativePlay.active() && mob == null) {
            boss = null;
            bleeding = false;
            if (instance != null) ((AuthorityBossBarMixin) (Object) instance).spdBridge$hideRoomBoss();
            ci.cancel();
        }
    }

    @Redirect(method = "assignBoss(Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/Mob;Z)V",
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/ShatteredPixelDungeon;runOnRenderThread(Lcom/watabou/utils/Callback;)V"))
    private static void spdBridge$refreshRoomBarNow(Callback callback) {
        if (NativePlay.active()) callback.call();
        else ShatteredPixelDungeon.runOnRenderThread(callback);
    }

    @Inject(method = "isAssigned", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$hasHeadlessBoss(CallbackInfoReturnable<Boolean> cir) {
        if (Authority.active()) cir.setReturnValue(Authority.bossAssigned());
    }

    @Inject(method = "bleed", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$routeBleeding(boolean value, CallbackInfo ci) {
        if (Authority.active()) {
            Authority.bossBleeding(value);
            ci.cancel();
        } else if (MirrorBundles.active() != null) ci.cancel();
    }

    @Inject(method = "isBleeding", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$headlessBleeding(CallbackInfoReturnable<Boolean> cir) {
        if (Authority.active()) cir.setReturnValue(Authority.bossBleeding());
    }
}
