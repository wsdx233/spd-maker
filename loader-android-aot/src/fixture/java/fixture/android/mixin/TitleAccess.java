package fixture.android.mixin;

import com.shatteredpixel.shatteredpixeldungeon.scenes.TitleScene;
import com.watabou.noosa.Image;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(TitleScene.class)
public interface TitleAccess {
    @Accessor(value = "title", remap = false)
    Image fixture$getTitle();

    @Invoker(value = "updateFade", remap = false)
    void fixture$updateFade();
}
