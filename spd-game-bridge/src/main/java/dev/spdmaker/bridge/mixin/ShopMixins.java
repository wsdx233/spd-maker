package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Shopkeeper;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.ShopRoom;
import com.watabou.utils.Bundle;
import dev.spdmaker.bridge.GamePools;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;

@Mixin(value = ShopRoom.class, remap = false)
abstract class ShopStockMixin {
    @Inject(method = "generateItems", at = @At("RETURN"))
    private static void spdBridge$appendStock(CallbackInfoReturnable<ArrayList<Item>> cir) {
        GamePools.shopStock(cir.getReturnValue());
    }
}

@Mixin(value = Shopkeeper.class, remap = false)
abstract class ShopPricingMixin {
    @Inject(method = "sellPrice", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$price(Item item, CallbackInfoReturnable<Integer> cir) {
        int price = ((GamePools.ShopPrice) item).spdBridge$shopPrice();
        if (price >= 0) cir.setReturnValue(price);
    }
}

@Mixin(value = Item.class, remap = false)
abstract class ShopPriceItemMixin implements GamePools.ShopPrice {
    @Unique private static final String SPD_SHOP_PRICE = "spd_bridge.shop_price";
    @Unique private int spdBridge$price = -1;

    @Override public int spdBridge$shopPrice() { return spdBridge$price; }
    @Override public void spdBridge$setShopPrice(int price) { spdBridge$price = price; }

    @Inject(method = "storeInBundle", at = @At("RETURN"))
    private void spdBridge$storePrice(Bundle bundle, CallbackInfo ci) {
        if (spdBridge$price >= 0) bundle.put(SPD_SHOP_PRICE, spdBridge$price);
    }

    @Inject(method = "restoreFromBundle", at = @At("RETURN"))
    private void spdBridge$restorePrice(Bundle bundle, CallbackInfo ci) {
        spdBridge$price = bundle.contains(SPD_SHOP_PRICE) ? bundle.getInt(SPD_SHOP_PRICE) : -1;
    }
}
