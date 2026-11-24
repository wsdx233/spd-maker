package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.HeroDisguise;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndGameInProgress;
import com.watabou.noosa.Image;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.bridge.NativePlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.scenes.StartScene$SaveSlotButton", remap = false)
abstract class SavedHeroSlotMixin {
    @Redirect(method = "set(I)V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroClass;title()Ljava/lang/String;"))
    private String spdBridge$title(HeroClass cls, int slot) { return HeroArchetypes.previewTitle(cls, slot); }

    @Redirect(method = "set(I)V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroClass;spritesheet()Ljava/lang/String;"))
    private String spdBridge$sheet(HeroClass cls, int slot) {
        String id = HeroArchetypes.previewId(slot);
        return ModRuntime.hero(id) == null ? cls.spritesheet() : HeroArchetypes.spritesheet(id);
    }
}

@Mixin(value = WndGameInProgress.class, remap = false)
abstract class SavedHeroWindowMixin {
    @Redirect(method = "<init>(I)V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroClass;title()Ljava/lang/String;"))
    private String spdBridge$title(HeroClass cls, int slot) { return HeroArchetypes.previewTitle(cls, slot); }

    @Redirect(method = "<init>(I)V", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/sprites/HeroSprite;avatar(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroClass;I)Lcom/watabou/noosa/Image;"))
    private Image spdBridge$avatar(HeroClass cls, int tier, int slot) {
        String id = HeroArchetypes.previewId(slot);
        Image portrait = HeroArchetypes.avatar(id);
        if (portrait != null) return portrait;
        try (HeroArchetypes.Scope ignored = HeroArchetypes.preview(id)) { return HeroSprite.avatar(cls, tier); }
    }
}

@Mixin(value = HeroSprite.class, remap = false)
abstract class HeroPortraitMixin {
    @Inject(method = "avatar(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;)Lcom/watabou/noosa/Image;",
            at = @At("HEAD"), cancellable = true)
    private static void spdBridge$avatar(Hero hero, CallbackInfoReturnable<Image> cir) {
        if (hero.buff(HeroDisguise.class) != null) return;
        if (NativePlay.active()) {
            Image portrait = NativePlay.localHeroPortrait(hero);
            if (portrait != null) cir.setReturnValue(portrait);
            return;
        }
        Image portrait = HeroArchetypes.avatar(HeroArchetypes.id(hero));
        if (portrait != null) cir.setReturnValue(portrait);
    }
}
