package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Amulet;
import com.shatteredpixel.shatteredpixeldungeon.items.BrokenSeal;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTeleportation;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.watabou.noosa.Camera;
import com.watabou.noosa.NinePatch;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.RoomPrompts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

@Mixin(value = Chrome.class, remap = false)
abstract class AuthorityChromeMixin {
    @Inject(method = "get", at = @At("HEAD"))
    private static void spdBridge$beforeAllocatingWindowChrome(CallbackInfoReturnable<NinePatch> cir) {
        Authority.requirePresentation("This action needs a window that is not available in rooms yet");
    }
}

@Mixin(value = Window.class, remap = false)
abstract class AuthorityWindowMixin {
    // Some windows supply their own chrome. Stop before consulting the foreground camera or installing listeners.
    @Redirect(method = "<init>(IILcom/watabou/noosa/NinePatch;)V", at = @At(value = "FIELD",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/scenes/PixelScene;uiCamera:Lcom/watabou/noosa/Camera;", ordinal = 0))
    private Camera spdBridge$beforeCreatingWindow() {
        Authority.requirePresentation("This action needs a window that is not available in rooms yet");
        return PixelScene.uiCamera;
    }
}

@Mixin(value = AlchemyScene.class, remap = false)
abstract class AuthorityAlchemyPromptMixin {
    @Inject(method = "assignToolkit", at = @At("HEAD"))
    private static void spdBridge$beforeChangingToolkit(CallbackInfo ci) {
        Authority.requirePresentation("Alchemy is not available from a room action yet");
    }
}

@Mixin(value = Level.class, remap = false)
abstract class AuthorityItemTransitionMixin {
    @Inject(method = "beforeTransition", at = @At("HEAD"))
    private static void spdBridge$beforeItemTransition(CallbackInfo ci) {
        Authority.requirePresentation("This action needs floor travel that is not available in rooms yet");
    }
}

@Mixin(value = Amulet.class, remap = false)
abstract class AuthorityAmuletMixin {
    @Inject(method = "showAmuletScene", at = @At("HEAD"), cancellable = true)
    private void spdBridge$routeAmuletEnding(boolean introduction, CallbackInfo ci) {
        if (!Authority.active()) return;
        if (!introduction) Authority.endExpedition();
        ci.cancel();
    }
}

@Mixin(value = Armor.class, remap = false)
abstract class AuthorityArmorPromptMixin {
    // Let vanilla perform the equip, including curse checks and time cost, before replacing its window.
    @Inject(method = "doEquip", at = @At(value = "NEW", target = "com/shatteredpixel/shatteredpixeldungeon/items/armor/Armor$1"),
            cancellable = true, locals = LocalCapture.CAPTURE_FAILHARD)
    private void spdBridge$chooseSealTransfer(Hero hero, CallbackInfoReturnable<Boolean> cir, Armor oldArmor, BrokenSeal seal) {
        if (RoomPrompts.transferSeal(hero, (Armor) (Object) this, oldArmor, seal)) cir.setReturnValue(true);
    }
}

@Mixin(value = BrokenSeal.class, remap = false)
abstract class AuthoritySealGlyphPromptMixin {
    @Inject(method = "affixToArmor", at = @At(value = "NEW", target = "com/shatteredpixel/shatteredpixeldungeon/items/BrokenSeal$1"),
            cancellable = true)
    private void spdBridge$chooseSealGlyph(Armor armor, Item outgoing, CallbackInfo ci) {
        if (RoomPrompts.sealGlyph(Dungeon.hero, armor, outgoing, (BrokenSeal) (Object) this)) ci.cancel();
    }
}

@Mixin(value = ScrollOfTeleportation.class, remap = false)
abstract class AuthorityTeleportMixin {
    @Inject(method = "appear", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$moveWithoutRendering(Char ch, int pos, CallbackInfo ci) {
        if (!Authority.active()) return;
        ch.move(pos, false);
        ci.cancel();
    }
}
