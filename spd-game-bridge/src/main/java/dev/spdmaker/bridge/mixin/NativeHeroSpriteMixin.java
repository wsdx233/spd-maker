package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Visual;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RoomEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = HeroSprite.class, remap = false)
abstract class NativeHeroSpriteMixin extends CharSprite implements RoomEffects.HeroPresentation {
    @Shadow private Animation read;

    @Override public void spdBridge$roomRead() {
        ((RoomEffects.SpritePresentation) this).spdBridge$roomRead(read);
    }

    @Redirect(method = {"<init>()V", "updateArmor()V"}, at = @At(value = "FIELD", target = "Lcom/shatteredpixel/shatteredpixeldungeon/Dungeon;hero:Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;"))
    private Hero spdBridge$appearanceHero() {
        return ch instanceof Hero && NativePlay.active() ? (Hero) ch : NativePlay.spriteHero();
    }

    @Redirect(method = "updateArmor()V", at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;tier()I"))
    private int spdBridge$equipmentTier(Hero hero) { return NativePlay.spriteTier(hero); }

    @Redirect(method = {"<init>()V", "disguise"}, at = @At(value = "INVOKE",
            target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/HeroClass;spritesheet()Ljava/lang/String;"))
    private String spdBridge$roomHeroSheet(HeroClass type) { return NativePlay.heroSpriteSheet(type); }

    @Redirect(method = {"move(II)V", "place(I)V", "jump(IIFFLcom/watabou/utils/Callback;)V"}, at = @At(value = "INVOKE", target = "Lcom/watabou/noosa/Camera;panFollow(Lcom/watabou/noosa/Visual;F)V"))
    private void spdBridge$keepLocalCamera(Camera camera, Visual target, float intensity) {
        if (!NativePlay.active()) camera.panFollow(target, intensity);
        else if (ch == Dungeon.hero) camera.panFollow(target, 20f);
    }
}
