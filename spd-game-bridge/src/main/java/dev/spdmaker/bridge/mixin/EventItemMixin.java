package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Shopkeeper;
import com.shatteredpixel.shatteredpixeldungeon.items.EquipableItem;
import com.shatteredpixel.shatteredpixeldungeon.items.Gold;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.KindOfWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.KindofMisc;
import com.shatteredpixel.shatteredpixeldungeon.items.Recipe;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.journal.Catalog;
import com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTradeItem;
import dev.spdmaker.api.Events;
import dev.spdmaker.bridge.GameEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;

@Mixin(value = Item.class, remap = false)
abstract class EventItemMixin {
    @Redirect(method = "doDrop", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/levels/Level;drop(Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;I)Lcom/shatteredpixel/shatteredpixeldungeon/items/Heap;"))
    private Heap spdBridge$dropped(com.shatteredpixel.shatteredpixeldungeon.levels.Level level, Item item, int cell, Hero hero) {
        Heap heap = level.drop(item, cell);
        if (item != null) GameEvents.dropped(item, hero, cell);
        return heap;
    }

    @Inject(method = "upgrade()Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;", at = @At("RETURN"))
    private void spdBridge$upgraded(CallbackInfoReturnable<Item> cir) {
        GameEvents.upgrade((Item) (Object) this);
    }

    @Inject(method = "identify(Z)Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;", at = @At("RETURN"))
    private void spdBridge$identified(boolean byHero, CallbackInfoReturnable<Item> cir) {
        if (byHero) GameEvents.identify((Item) (Object) this);
    }
}

@Mixin(value = {KindOfWeapon.class, KindofMisc.class, Armor.class}, remap = false)
abstract class EventEquipMixin {
    @Inject(method = "doEquip", at = @At("HEAD"), cancellable = true)
    private void spdBridge$equip(Hero hero, CallbackInfoReturnable<Boolean> cir) {
        if (!GameEvents.equip((Item) (Object) this, hero)) cir.setReturnValue(false);
    }
}

@Mixin(value = EquipableItem.class, remap = false)
abstract class EventUnequipMixin {
    @Inject(method = "doUnequip(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;ZZ)Z", at = @At("HEAD"), cancellable = true)
    private void spdBridge$unequip(Hero hero, boolean collect, boolean single, CallbackInfoReturnable<Boolean> cir) {
        if (!GameEvents.unequip((Item) (Object) this, hero)) cir.setReturnValue(false);
    }
}

@Mixin(value = WndTradeItem.class, remap = false)
abstract class EventShopMixin {
    @Inject(method = "buy", at = @At("HEAD"), cancellable = true)
    private void spdBridge$buy(Heap heap, CallbackInfo ci) {
        if (!GameEvents.listening(Events.ShopBuy.class)) return;
        ci.cancel();
        if (heap.size() == 0) return;
        Item stock = heap.peek();
        Hero hero = Dungeon.hero;
        int price = GameEvents.buy(hero, stock, Shopkeeper.sellPrice(stock));
        if (price < 0 || price > Dungeon.gold || heap.size() == 0 || heap.peek() != stock) return;
        Item item = heap.pickUp();
        Dungeon.gold -= price;
        Catalog.countUses(Gold.class, price);
        if (!item.doPickUp(hero)) Dungeon.level.drop(item, heap.pos).sprite.drop();
    }
}

@Mixin(value = AlchemyScene.class, remap = false)
abstract class EventCraftMixin {
    @Redirect(method = "combine", at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/items/Recipe;brew(Ljava/util/ArrayList;)Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;"))
    private Item spdBridge$brew(Recipe recipe, ArrayList<Item> ingredients) {
        return GameEvents.brew(Dungeon.hero, recipe, ingredients);
    }
}
