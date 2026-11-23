package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.Dart;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.TippedDart;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.plants.Plant;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.ItemRoomConfirmations;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

// GameScene.selectItem already captures this vanilla selector as a room item prompt.
@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.Dart$2", remap = false)
abstract class AuthorityDartTipPromptMixin {
    @Shadow @Final private Dart this$0;

    @Inject(method = "itemSelectable(Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;)Z",
            at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
    private void spdBridge$filterSeeds(Item item, CallbackInfoReturnable<Boolean> cir) {
        if (Authority.active() && !spdBridge$canTipWith(item)) cir.setReturnValue(false);
    }

    @Inject(method = "onSelect(Lcom/shatteredpixel/shatteredpixeldungeon/items/Item;)V",
            at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
    private void spdBridge$chooseTipAmount(Item item, CallbackInfo ci) {
        if (!Authority.active()) return;
        ci.cancel();
        if (item == null) return;

        Hero hero = Dungeon.hero;
        Dart darts = this$0;
        if (!spdBridge$canTipWith(item) || !ItemRoomConfirmations.owned(hero, darts)
                || !ItemRoomConfirmations.owned(hero, item)) {
            ItemRoomConfirmations.unavailable();
            return;
        }
        Bag pack = hero.belongings.backpack;
        if (!pack.contains(darts) || !pack.contains(item)) {
            ItemRoomConfirmations.unavailable();
            return;
        }

        Plant.Seed seed = (Plant.Seed) item;
        int dartQuantity = darts.quantity(), seedQuantity = seed.quantity();
        int maxDarts = (int) Math.min(dartQuantity, 2L * seedQuantity);
        int maxSeeds = maxDarts / 2 + maxDarts % 2;
        int singleSeedDarts = Math.min(2, dartQuantity);
        boolean offerBulk = maxDarts > 2;
        String single = Messages.get(Dart.class, singleSeedDarts == 1 ? "tip_one" : "tip_two");
        String cancel = Messages.get(Dart.class, "tip_cancel");
        String[] options = offerBulk
                ? new String[]{Messages.get(Dart.class, "tip_all", maxDarts, maxSeeds), single, cancel}
                : new String[]{single, cancel};
        TippedDart result = TippedDart.getTipped(seed, 1);
        ItemRoomConfirmations.options(hero, darts, Messages.titleCase(seed.name()),
                Messages.get(Dart.class, "tip_desc", result.name()) + "\n\n" + result.desc(), options, choice -> {
                    if (choice == null || choice == options.length - 1) return;
                    if (!ItemRoomConfirmations.owned(hero, darts) || !ItemRoomConfirmations.owned(hero, seed)
                            || !pack.contains(darts) || !pack.contains(seed)
                            || darts.quantity() != dartQuantity || seed.quantity() != seedQuantity) {
                        ItemRoomConfirmations.unavailable();
                        return;
                    }
                    boolean bulk = offerBulk && choice == 0;
                    int dartCount = bulk ? maxDarts : singleSeedDarts;
                    if (bulk) {
                        if (maxSeeds == seedQuantity) seed.detachAll(pack);
                        else seed.quantity(seedQuantity - maxSeeds);
                    } else if (seed.detach(pack) == null) {
                        ItemRoomConfirmations.unavailable();
                        return;
                    }

                    if (dartCount == dartQuantity) darts.detachAll(pack);
                    else darts.quantity(dartQuantity - dartCount);
                    result.quantity(dartCount);
                    if (!result.collect(pack)) Dungeon.level.drop(result, hero.pos).sprite.drop();
                    hero.spend(1f);
                    hero.busy();
                    hero.sprite.operate(hero.pos);
                });
    }

    @Unique
    private static boolean spdBridge$canTipWith(Item item) {
        return item instanceof Plant.Seed && TippedDart.types.containsKey(item.getClass());
    }
}

@Mixin(value = TippedDart.class, remap = false)
abstract class AuthorityTippedDartCleanPromptMixin extends Dart {
    @Inject(method = "execute(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;Ljava/lang/String;)V",
            at = @At(value = "NEW", target = "com/shatteredpixel/shatteredpixeldungeon/items/weapon/missiles/darts/TippedDart$1"),
            cancellable = true, locals = LocalCapture.CAPTURE_FAILHARD, require = 1, allow = 1)
    private void spdBridge$chooseCleanAmount(Hero hero, String action, CallbackInfo ci, String[] options) {
        if (!Authority.active()) return;
        ci.cancel();
        if (!ItemRoomConfirmations.owned(hero, this) || !hero.belongings.backpack.contains(this)) {
            ItemRoomConfirmations.unavailable();
            return;
        }

        Bag pack = hero.belongings.backpack;
        int originalQuantity = quantity();
        ItemRoomConfirmations.options(hero, this, Messages.titleCase(name()), Messages.get(this, "clean_desc"),
                options, choice -> {
                    if (choice == null || choice == options.length - 1) return;
                    if (!ItemRoomConfirmations.owned(hero, this) || !pack.contains(this)
                            || quantity() != originalQuantity) {
                        ItemRoomConfirmations.unavailable();
                        return;
                    }
                    int cleaned;
                    if (choice == 0) {
                        detachAll(pack);
                        cleaned = originalQuantity;
                    } else {
                        if (detach(pack) == null) {
                            ItemRoomConfirmations.unavailable();
                            return;
                        }
                        durability = MAX_DURABILITY;
                        cleaned = 1;
                    }
                    Item result = new Dart().quantity(cleaned);
                    if (!result.collect(pack)) Dungeon.level.drop(result, hero.pos).sprite.drop();
                    hero.spend(1f);
                    hero.busy();
                    hero.sprite.operate(hero.pos);
                });
    }
}
