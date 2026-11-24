package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTransmutation;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.item.ItemSpec;
import dev.spdmaker.api.item.PotionSpec;
import dev.spdmaker.api.item.ScrollSpec;
import dev.spdmaker.bridge.ContentBundles;
import dev.spdmaker.bridge.RegisteredPotion;
import dev.spdmaker.bridge.RegisteredScroll;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

@Mixin(value = ScrollOfTransmutation.class, remap = false)
abstract class RegisteredTransmutationMixin {
    @Inject(method = "usableOnItem", at = @At("HEAD"), cancellable = true)
    private void spdBridge$eligible(Item item, CallbackInfoReturnable<Boolean> cir) {
        if (item instanceof RegisteredPotion || item instanceof RegisteredScroll) {
            cir.setReturnValue(spdBridge$convert(item) != null);
        }
    }

    @Inject(method = "changeItem", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$convertRegistered(Item item, CallbackInfoReturnable<Item> cir) {
        if (item instanceof RegisteredPotion || item instanceof RegisteredScroll) cir.setReturnValue(spdBridge$convert(item));
    }

    @Unique private static Item spdBridge$convert(Item input) {
        String id = ContentBundles.id(input);
        ItemSpec spec = id == null ? null : ModRuntime.itemSpec(id);
        if (spec == null) return null;
        if (spec instanceof PotionSpec && (((PotionSpec) spec).style == PotionSpec.Style.BREW
                || ((PotionSpec) spec).style == PotionSpec.Style.ELIXIR)) return null;
        String output = spdBridge$link(spec);
        if (output == null) {
            // Reverse conversion is only unambiguous when exactly one registered base links here.
            for (Map.Entry<String, ItemSpec> pair : ModRuntime.itemSpecs().entrySet()) {
                if (pair.getValue().kind != spec.kind || !id.equals(spdBridge$link(pair.getValue()))) continue;
                if (output != null) return null;
                output = pair.getKey();
            }
        }
        if (output == null || id.equals(output)) return null;
        Item item = ContentBundles.newItem(output);
        return input instanceof Potion && item instanceof Potion || input instanceof Scroll && item instanceof Scroll ? item : null;
    }

    @Unique private static String spdBridge$link(ItemSpec spec) {
        if (spec instanceof PotionSpec) return ((PotionSpec) spec).exoticId;
        if (spec instanceof ScrollSpec) return ((ScrollSpec) spec).exoticId;
        return null;
    }
}
