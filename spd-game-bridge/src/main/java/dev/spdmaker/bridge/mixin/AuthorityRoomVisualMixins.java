package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.effects.EmoIcon;
import com.shatteredpixel.shatteredpixeldungeon.effects.Flare;
import com.shatteredpixel.shatteredpixeldungeon.effects.Ripple;
import com.shatteredpixel.shatteredpixeldungeon.effects.SpellSprite;
import com.shatteredpixel.shatteredpixeldungeon.effects.Splash;
import com.shatteredpixel.shatteredpixeldungeon.effects.Surprise;
import com.shatteredpixel.shatteredpixeldungeon.effects.Wound;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.watabou.gltextures.SmartTexture;
import com.watabou.gltextures.TextureCache;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.Group;
import com.watabou.noosa.Visual;
import com.watabou.utils.PointF;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.bridge.RoomEffects.Kind;
import dev.spdmaker.bridge.RoomVisuals;
import dev.spdmaker.bridge.RoomVisuals.Emotion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Surprise.class, remap = false)
abstract class AuthorityRoomSurpriseMixin {
    // The one-argument forms delegate here. Capture each call at only one layer.
    @Inject(method = "hit(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;F)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$surpriseActor(Char actor, float angle, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomVisuals.hit(Kind.SURPRISE, actor, angle);
        ci.cancel();
    }

    @Inject(method = "hit(IF)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$surpriseCell(int cell, float angle, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomVisuals.hit(Kind.SURPRISE, cell, angle);
        ci.cancel();
    }
}

@Mixin(value = Wound.class, remap = false)
abstract class AuthorityRoomWoundMixin {
    @Inject(method = "hit(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;F)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$woundActor(Char actor, float angle, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomVisuals.hit(Kind.WOUND, actor, angle);
        ci.cancel();
    }

    @Inject(method = "hit(IF)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$woundCell(int cell, float angle, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomVisuals.hit(Kind.WOUND, cell, angle);
        ci.cancel();
    }
}

@Mixin(value = SpellSprite.class, remap = false)
abstract class AuthorityRoomSpellSpriteMixin {
    @Shadow private Char target;
    @Shadow public abstract void kill();

    @Inject(method = "show(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;IFFF)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$spellIcon(Char actor, int frame, float r, float g, float b, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomVisuals.spell(actor, frame, r, g, b);
        ci.cancel();
    }

    @Inject(method = "update()V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$hideUnseenSpellIcon(CallbackInfo ci) {
        if (NativePlay.active() && target != null && (target.sprite == null || target.sprite.parent == null
                || Dungeon.level == null || target != Dungeon.hero && target.invisible > 0
                || !target.sprite.isVisible() || !RoomEffects.areaVisible(Kind.SPELL_ICON, Dungeon.level.heroFOV,
                        Dungeon.level, target.pos, target.pos))) {
            kill();
            ci.cancel();
        }
    }
}

@Mixin(value = CharSprite.class, remap = false)
abstract class AuthorityRoomEmoMixin {
    @Shadow public Char ch;
    @Shadow protected EmoIcon emo;
    @Shadow public abstract void hideAlert();
    @Unique private Emotion spdBridge$simulatedEmotion;
    @Unique private static final float spdBridge$MIN_ALERT_TIME = .15f;
    @Unique private float spdBridge$alertUntil;
    @Unique private boolean spdBridge$hideAlertPending;

    @Inject(method = "showAlert()V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$alert(CallbackInfo ci) {
        if (ch instanceof Mob && NativePlay.active()) {
            spdBridge$alertUntil = Game.timeTotal + spdBridge$MIN_ALERT_TIME;
            spdBridge$hideAlertPending = false;
        }
        spdBridge$showEmotion(Emotion.ALERT, ci);
    }

    @Inject(method = "showSleep()V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$sleep(CallbackInfo ci) {
        // The MobSprite still reads the pre-notice AI state until the visual frame commits.
        if (emo instanceof EmoIcon.Alert && ch instanceof Mob && NativePlay.active()) ci.cancel();
        else spdBridge$showEmotion(Emotion.SLEEP, ci);
    }

    @Inject(method = "showLost()V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$lost(CallbackInfo ci) { spdBridge$showEmotion(Emotion.LOST, ci); }

    @Inject(method = "showInvestigate()V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$investigate(CallbackInfo ci) { spdBridge$showEmotion(Emotion.INVESTIGATE, ci); }

    @Inject(method = "hideAlert()V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$hideAlert(CallbackInfo ci) {
        // Several authority turns can replay in one update. Let the alert reach the screen
        // without making it a barrier for movement, attacks or the next decision.
        if (emo instanceof EmoIcon.Alert && Game.timeTotal < spdBridge$alertUntil
                && ch instanceof Mob && NativePlay.active()) {
            spdBridge$hideAlertPending = true;
            ci.cancel();
        } else spdBridge$hideEmotion(Emotion.ALERT, Emotion.HIDE_ALERT, ci);
    }

    @Inject(method = "update()V", at = @At("HEAD"))
    private void spdBridge$finishAlert(CallbackInfo ci) {
        if (spdBridge$hideAlertPending && Game.timeTotal >= spdBridge$alertUntil) {
            spdBridge$hideAlertPending = false;
            hideAlert();
        }
    }

    @Inject(method = "hideSleep()V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$hideSleep(CallbackInfo ci) { spdBridge$hideEmotion(Emotion.SLEEP, Emotion.HIDE_SLEEP, ci); }

    @Inject(method = "hideLost()V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$hideLost(CallbackInfo ci) { spdBridge$hideEmotion(Emotion.LOST, Emotion.HIDE_LOST, ci); }

    @Inject(method = "hideInvestigate()V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$hideInvestigate(CallbackInfo ci) {
        spdBridge$hideEmotion(Emotion.INVESTIGATE, Emotion.HIDE_INVESTIGATE, ci);
    }

    @Inject(method = "hideEmo()V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$hideAnyEmotion(CallbackInfo ci) {
        if (!Authority.active()) return;
        if (spdBridge$simulatedEmotion == Emotion.ALERT) RoomVisuals.emotion(ch, Emotion.HIDE_ALERT);
        else if (spdBridge$simulatedEmotion == Emotion.SLEEP) RoomVisuals.emotion(ch, Emotion.HIDE_SLEEP);
        else if (spdBridge$simulatedEmotion == Emotion.LOST) RoomVisuals.emotion(ch, Emotion.HIDE_LOST);
        else if (spdBridge$simulatedEmotion == Emotion.INVESTIGATE) RoomVisuals.emotion(ch, Emotion.HIDE_INVESTIGATE);
        spdBridge$simulatedEmotion = null;
        ci.cancel();
    }

    @Unique private void spdBridge$showEmotion(Emotion emotion, CallbackInfo ci) {
        if (!Authority.active()) return;
        if (spdBridge$simulatedEmotion != emotion) {
            spdBridge$simulatedEmotion = emotion;
            RoomVisuals.emotion(ch, emotion);
        }
        ci.cancel();
    }

    @Unique private void spdBridge$hideEmotion(Emotion emotion, Emotion hide, CallbackInfo ci) {
        if (!Authority.active()) return;
        if (spdBridge$simulatedEmotion == emotion) {
            spdBridge$simulatedEmotion = null;
            RoomVisuals.emotion(ch, hide);
        }
        ci.cancel();
    }
}

@Mixin(value = GameScene.class, remap = false)
abstract class AuthorityRoomSceneVisualMixin {
    @Inject(method = "ripple(I)Lcom/shatteredpixel/shatteredpixeldungeon/effects/Ripple;", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$ripple(int cell, CallbackInfoReturnable<Ripple> cir) {
        if (!Authority.active()) return;
        RoomVisuals.ripple(cell);
        cir.setReturnValue(null);
    }

    @Inject(method = "flash(IZ)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$flash(int color, boolean lightMode, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomVisuals.flash(color, lightMode);
        ci.cancel();
    }
}

@Mixin(value = Flare.class, remap = false)
abstract class AuthorityRoomFlareMixin extends Visual {
    @Shadow private int nRays;
    @Shadow private boolean lightMode;
    @Unique private float spdBridge$radius;

    AuthorityRoomFlareMixin() { super(0, 0, 0, 0); }

    @Redirect(method = "<init>(IF)V", at = @At(value = "INVOKE", target =
            "Lcom/watabou/gltextures/TextureCache;createGradient([I)Lcom/watabou/gltextures/SmartTexture;"))
    private SmartTexture spdBridge$skipGradient(int[] colors) {
        return Authority.active() ? null : TextureCache.createGradient(colors);
    }

    @Inject(method = "<init>(IF)V", at = @At("RETURN"))
    private void spdBridge$rememberRadius(int rays, float radius, CallbackInfo ci) {
        spdBridge$radius = radius;
    }

    @Inject(method = "show(Lcom/watabou/noosa/Visual;F)Lcom/shatteredpixel/shatteredpixeldungeon/effects/Flare;",
            at = @At("HEAD"), cancellable = true)
    private void spdBridge$attachedFlare(Visual visual, float duration, CallbackInfoReturnable<Flare> cir) {
        if (!Authority.active()) return;
        if (visual instanceof CharSprite) {
            RoomVisuals.flare(((CharSprite) visual).ch, nRays, spdBridge$radius, duration, angularSpeed, lightMode, rm, gm, bm);
        } else if (visual instanceof ItemSprite) {
            ItemSprite item = (ItemSprite) visual;
            if (item.heap != null && !item.heap.hidden && Dungeon.level != null
                    && Dungeon.level.heaps.get(item.heap.pos) == item.heap) {
                RoomVisuals.flare(item.heap.pos, nRays, spdBridge$radius, duration, angularSpeed, lightMode, rm, gm, bm);
            }
        }
        cir.setReturnValue((Flare) (Object) this);
    }

    @Inject(method = "show(Lcom/watabou/noosa/Group;Lcom/watabou/utils/PointF;F)Lcom/shatteredpixel/shatteredpixeldungeon/effects/Flare;",
            at = @At("HEAD"), cancellable = true)
    private void spdBridge$cellFlare(Group parent, PointF point, float duration, CallbackInfoReturnable<Flare> cir) {
        if (!Authority.active()) return;
        RoomVisuals.flare(RoomVisuals.worldCell(point), nRays, spdBridge$radius, duration, angularSpeed, lightMode, rm, gm, bm);
        cir.setReturnValue((Flare) (Object) this);
    }
}

@Mixin(value = PixelScene.class, remap = false)
abstract class AuthorityRoomShakeMixin {
    @Inject(method = "shake(FF)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$shake(float magnitude, float duration, CallbackInfo ci) {
        if (!Authority.active()) return;
        // Capture pre-settings magnitude; the client's PixelScene applies its own preference.
        RoomVisuals.shake(magnitude, duration);
        ci.cancel();
    }
}

@Mixin(value = Camera.class, remap = false)
abstract class AuthorityRoomCameraMixin {
    @Inject(method = "shake(FF)V", at = @At("HEAD"), cancellable = true)
    private void spdBridge$directShake(float magnitude, float duration, CallbackInfo ci) {
        if (!Authority.active()) return;
        if ((Object) this == Camera.main) RoomVisuals.shake(magnitude, duration);
        ci.cancel();
    }
}

@Mixin(value = Splash.class, remap = false)
abstract class AuthorityRoomSplashMixin {
    @Inject(method = "at(III)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$splashCell(int cell, int color, int n, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomEffects.splash(cell, color, n);
        ci.cancel();
    }

    @Inject(method = "at(Lcom/watabou/utils/PointF;II)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$splashPoint(PointF p, int color, int n, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomEffects.splash(RoomVisuals.worldCell(p), color, n);
        ci.cancel();
    }

    @Inject(method = "at(Lcom/watabou/utils/PointF;FFII)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$splashCone(PointF p, float dir, float cone, int color, int n, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomEffects.splash(RoomVisuals.worldCell(p), color, n);
        ci.cancel();
    }

    @Inject(method = "at(Lcom/watabou/utils/PointF;FFIIF)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$splashInterval(PointF p, float dir, float cone, int color, int n, float interval, CallbackInfo ci) {
        if (!Authority.active()) return;
        RoomEffects.splash(RoomVisuals.worldCell(p), color, n);
        ci.cancel();
    }

    @Inject(method = "around(Lcom/watabou/noosa/Visual;II)V", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$splashAround(Visual v, int color, int n, CallbackInfo ci) {
        if (!Authority.active()) return;
        if (v instanceof CharSprite && ((CharSprite) v).ch != null) {
            RoomEffects.splash(((CharSprite) v).ch, color, n);
        } else if (v != null) {
            RoomEffects.splash(RoomVisuals.worldCell(v.center()), color, n);
        }
        ci.cancel();
    }
}
