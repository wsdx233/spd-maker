package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import dev.spdmaker.bridge.GamePools;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Generator.class, remap = false)
abstract class GeneratorMixin {
    @Inject(method = "random(Lcom/shatteredpixel/shatteredpixeldungeon/items/Generator$Category;)Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;",
            at = @At("HEAD"), cancellable = true)
    private static void spdBridge$addDeckEntry(Generator.Category category, CallbackInfoReturnable<Item> cir) {
        if (!spdBridge$delegates(category)) spdBridge$added(category, cir);
    }

    @Inject(method = "randomUsingDefaults(Lcom/shatteredpixel/shatteredpixeldungeon/items/Generator$Category;)Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;",
            at = @At("HEAD"), cancellable = true)
    private static void spdBridge$addDefaultEntry(Generator.Category category, CallbackInfoReturnable<Item> cir) {
        if (!spdBridge$delegates(category) && category.defaultProbs != null) spdBridge$added(category, cir);
    }

    @Inject(method = "random(Lcom/shatteredpixel/shatteredpixeldungeon/items/Generator$Category;)Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;",
            at = @At("RETURN"), cancellable = true)
    private static void spdBridge$deckResult(Generator.Category category, CallbackInfoReturnable<Item> cir) {
        if (!spdBridge$delegates(category)) spdBridge$result(category, cir);
    }

    @Inject(method = "randomUsingDefaults(Lcom/shatteredpixel/shatteredpixeldungeon/items/Generator$Category;)Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;",
            at = @At("RETURN"), cancellable = true)
    private static void spdBridge$defaultResult(Generator.Category category, CallbackInfoReturnable<Item> cir) {
        if (!spdBridge$delegates(category) && category.defaultProbs != null) spdBridge$result(category, cir);
    }

    private static boolean spdBridge$delegates(Generator.Category category) {
        return category == Generator.Category.ARMOR || category == Generator.Category.WEAPON
                || category == Generator.Category.MISSILE || category == Generator.Category.ARTIFACT;
    }

    private static void spdBridge$added(Generator.Category category, CallbackInfoReturnable<Item> cir) {
        Item item = GamePools.added(category);
        if (item != null) cir.setReturnValue(GamePools.generated(item, category));
    }

    private static void spdBridge$result(Generator.Category category, CallbackInfoReturnable<Item> cir) {
        Item original = cir.getReturnValue();
        Item item = GamePools.weaponTier(category) == 0 ? original : GamePools.legacyWeapon(original, category);
        Item result = GamePools.generated(item, category);
        if (result != original) cir.setReturnValue(result);
    }

    @Inject(method = "randomArmor(I)Lcom/shatteredpixel/shatteredpixeldungeon/items/armor/Armor;", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$addArmor(int depthBand, CallbackInfoReturnable<Armor> cir) {
        Item item = GamePools.added(Generator.Category.ARMOR);
        if (item != null) cir.setReturnValue((Armor) GamePools.generated(item, Generator.Category.ARMOR));
    }

    @Inject(method = "randomArmor(I)Lcom/shatteredpixel/shatteredpixeldungeon/items/armor/Armor;", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$armorResult(int depthBand, CallbackInfoReturnable<Armor> cir) {
        Armor original = cir.getReturnValue();
        Item result = GamePools.generated(original, Generator.Category.ARMOR);
        if (result != original) cir.setReturnValue((Armor) result);
    }

    @Inject(method = "randomArtifact", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$addArtifact(CallbackInfoReturnable<Artifact> cir) {
        Item item = GamePools.added(Generator.Category.ARTIFACT);
        if (item != null) cir.setReturnValue((Artifact) GamePools.generated(item, Generator.Category.ARTIFACT));
    }

    @Inject(method = "randomArtifact", at = @At("RETURN"), cancellable = true)
    private static void spdBridge$artifactResult(CallbackInfoReturnable<Artifact> cir) {
        Artifact original = cir.getReturnValue();
        Item result = GamePools.generated(original, Generator.Category.ARTIFACT);
        if (result != original) cir.setReturnValue((Artifact) result);
    }
}
