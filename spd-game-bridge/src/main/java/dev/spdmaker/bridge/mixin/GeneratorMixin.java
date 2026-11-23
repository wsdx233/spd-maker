package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import dev.spdmaker.bridge.GamePools;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Generator.class, remap = false)
abstract class GeneratorMixin {
    @Redirect(method = "randomWeapon(IZ)Lcom/shatteredpixel/shatteredpixeldungeon/items/weapon/melee/MeleeWeapon;",
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/items/Generator;random(Lcom/shatteredpixel/shatteredpixeldungeon/items/Generator$Category;)Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;"))
    private static Item spdBridge$deckWeapon(Generator.Category category) {
        return GamePools.weapon(category, false);
    }

    @Redirect(method = "randomWeapon(IZ)Lcom/shatteredpixel/shatteredpixeldungeon/items/weapon/melee/MeleeWeapon;",
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/items/Generator;randomUsingDefaults(Lcom/shatteredpixel/shatteredpixeldungeon/items/Generator$Category;)Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;"))
    private static Item spdBridge$defaultWeapon(Generator.Category category) {
        return GamePools.weapon(category, true);
    }
}
