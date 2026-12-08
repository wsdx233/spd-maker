package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Belongings;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.Recipe;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.AlchemistsToolkit;
import com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.QuickRecipe;
import dev.spdmaker.bridge.ModJournal;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RegisteredRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;

@Mixin(value = Recipe.class, remap = false)
abstract class RecipeMixin {
    @Inject(method = "findRecipes", at = @At("RETURN"))
    private static void spdBridge$registeredRecipes(ArrayList<Item> ingredients, CallbackInfoReturnable<ArrayList<Recipe>> cir) {
        RegisteredRecipe.prependMatches(ingredients, cir.getReturnValue());
    }

    @Inject(method = "usableInRecipe", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$additionalIngredients(Item item, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue() && RegisteredRecipe.acceptsIngredient(item)) cir.setReturnValue(true);
    }
}

@Mixin(value = QuickRecipe.class, remap = false)
abstract class QuickRecipeMixin {
    @Inject(method = "getRecipes", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$undiscoveredGuide(int page, CallbackInfoReturnable<ArrayList<QuickRecipe>> cir) {
        if (!ModJournal.recipeOnlyPage(page)) return;
        ArrayList<QuickRecipe> recipes = new ArrayList<>();
        ModJournal.appendRecipes(recipes, page);
        cir.setReturnValue(recipes);
    }

    @Inject(method = "getRecipes", at = @At("RETURN"))
    private static void spdBridge$guide(int page, CallbackInfoReturnable<ArrayList<QuickRecipe>> cir) {
        ModJournal.appendRecipes(cir.getReturnValue(), page);
    }

    @Redirect(method = "<init>(Lcom/shatteredpixel/shatteredpixeldungeon/items/Recipe;Ljava/util/ArrayList;Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;)V",
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Belongings;getAllSimilar(Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;)Ljava/util/ArrayList;"))
    private ArrayList<Item> spdBridge$guideItems(Belongings inventory, Item ingredient) {
        return RegisteredRecipe.similarItems(inventory, ingredient);
    }
}

@Mixin(value = AlchemyScene.class, remap = false)
abstract class AlchemyRecipePopulationMixin {
    @Shadow private static AlchemistsToolkit toolkit;

    @Redirect(method = "combine", at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/items/Recipe;findRecipes(Ljava/util/ArrayList;)Ljava/util/ArrayList;"))
    private ArrayList<Recipe> spdBridge$prepareCraft(ArrayList<Item> ingredients, int slot) {
        ArrayList<Recipe> recipes = Recipe.findRecipes(ingredients);
        if (slot < 0 || slot >= recipes.size() || !(recipes.get(slot) instanceof RegisteredRecipe)) return recipes;
        RegisteredRecipe recipe = (RegisteredRecipe) recipes.get(slot);
        int cost = recipe.cost(ingredients);
        long available = (long) Dungeon.energy + (toolkit == null ? 0 : toolkit.availableEnergy());
        recipes.set(slot, cost <= available ? recipe.prepare(ingredients, cost) : null);
        return recipes;
    }

    @Inject(method = "populate", at = @At("HEAD"), cancellable = true)
    private void spdBridge$limitGuideSlots(ArrayList<Item> ingredients, Belongings inventory, CallbackInfo ci) {
        if (!NativePlay.alchemyActive() && !RegisteredRecipe.guideFits(inventory, ingredients)) ci.cancel();
    }

    @Redirect(method = "populate", at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Belongings;getAllSimilar(Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;)Ljava/util/ArrayList;"))
    private ArrayList<Item> spdBridge$exactIngredients(Belongings inventory, Item ingredient) {
        return RegisteredRecipe.similarItems(inventory, ingredient);
    }

    @Redirect(method = "populate", at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;detach(Lcom/shatteredpixel/shatteredpixeldungeon/items/bags/Bag;)Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;"))
    private Item spdBridge$guideStack(Item item, Bag bag) {
        return RegisteredRecipe.wholeStack(item) ? item.detachAll(bag) : item.detach(bag);
    }
}

@Mixin(targets = {
        "com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene$7",
        "com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene$2$1$1"
}, remap = false)
abstract class AlchemyRecipeSelectionMixin {
    @Redirect(method = "onSelect", at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;detach(Lcom/shatteredpixel/shatteredpixeldungeon/items/bags/Bag;)Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;"))
    private Item spdBridge$ingredientStack(Item item, Bag bag) {
        return RegisteredRecipe.wholeStack(item) ? item.detachAll(bag) : item.detach(bag);
    }
}
