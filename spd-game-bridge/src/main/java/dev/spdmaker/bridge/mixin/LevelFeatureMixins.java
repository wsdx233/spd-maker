package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.Recipe;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.painters.RegularPainter;
import com.shatteredpixel.shatteredpixeldungeon.plants.Plant;
import com.watabou.utils.Reflection;
import dev.spdmaker.bridge.LevelFeatures;
import dev.spdmaker.bridge.RegisteredPlant;
import dev.spdmaker.bridge.RegisteredTrap;
import dev.spdmaker.bridge.SeedPotionRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.HashMap;

@Mixin(value = Level.class, remap = false)
abstract class LevelFeatureBlobMixin {
    @Redirect(method = "restoreFromBundle", at = @At(value = "INVOKE", target = "Ljava/util/HashMap;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", ordinal = 0))
    private Object spdBridge$restoreBlob(HashMap<?, ?> map, Object key, Object value) {
        LevelFeatures.restoreBlob((Level) (Object) this, (Blob) value);
        return null;
    }
}

@Mixin(value = RegularPainter.class, remap = false)
abstract class LevelFeatureTrapSelectionMixin {
    @Shadow private float[] trapChances;

    @Redirect(method = "paintTraps", at = @At(value = "INVOKE", target = "Lcom/watabou/utils/Reflection;newInstance(Ljava/lang/Class;)Ljava/lang/Object;"))
    private Object spdBridge$selectTrap(Class<?> vanilla) {
        RegisteredTrap trap = LevelFeatures.chooseTrap(trapChances);
        return trap == null ? Reflection.newInstance(vanilla) : trap;
    }
}

@Mixin(value = Generator.class, remap = false)
abstract class LevelFeatureSeedSelectionMixin {
    @Inject(method = {"random(Lcom/shatteredpixel/shatteredpixeldungeon/items/Generator$Category;)Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;",
                      "randomUsingDefaults(Lcom/shatteredpixel/shatteredpixeldungeon/items/Generator$Category;)Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;"},
            at = @At("HEAD"), cancellable = true)
    private static void spdBridge$selectSeed(Generator.Category category, CallbackInfoReturnable<Item> cir) {
        if (category != Generator.Category.SEED) return;
        Item seed = LevelFeatures.chooseSeed(category.defaultProbs);
        if (seed != null) cir.setReturnValue(seed);
    }
}

@Mixin(value = Plant.class, remap = false)
abstract class LevelFeatureSeedPreservationMixin {
    @Redirect(method = "wither", at = @At(value = "INVOKE", target = "Lcom/watabou/utils/Reflection;newInstance(Ljava/lang/Class;)Ljava/lang/Object;"))
    private Object spdBridge$preserveSeed(Class<?> vanilla) {
        Object plant = this;
        return plant instanceof RegisteredPlant ? LevelFeatures.newSeed(((RegisteredPlant) plant).contentId())
                : Reflection.newInstance(vanilla);
    }
}

@Mixin(value = Recipe.class, remap = false)
abstract class LevelFeatureSeedRecipeMixin {
    @Inject(method = "findRecipes", at = @At("RETURN"))
    private static void spdBridge$addSeedRecipe(ArrayList<Item> ingredients, CallbackInfoReturnable<ArrayList<Recipe>> cir) {
        SeedPotionRecipe recipe = SeedPotionRecipe.INSTANCE;
        if (recipe.testIngredients(ingredients)) cir.getReturnValue().add(recipe);
    }
}
