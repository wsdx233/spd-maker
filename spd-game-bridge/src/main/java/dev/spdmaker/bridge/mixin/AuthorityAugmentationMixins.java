package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.InventoryStone;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfAugmentation;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.ItemRoomConfirmations;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RoomPrompts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = StoneOfAugmentation.class, remap = false)
abstract class AuthorityAugmentationMixin extends InventoryStone {
    @Inject(method = "onItemSelected", at = @At("HEAD"), cancellable = true)
    private void spdBridge$offerAugment(Item target, CallbackInfo ci) {
        if (!Authority.active()) return;
        ci.cancel();
        StoneOfAugmentation stone = (StoneOfAugmentation) (Object) this;
        Hero hero = curUser;
        if (!(ItemRoomConfirmations.owned(hero, stone) || RoomPrompts.usingGeneratedInscription(hero, stone))
                || !ItemRoomConfirmations.owned(hero, target)) {
            ItemRoomConfirmations.unavailable();
            return;
        }
        boolean opened;
        if (target instanceof Weapon) {
            Weapon weapon = (Weapon) target;
            Weapon.Augment original = weapon.augment;
            Weapon.Augment[] choices = Weapon.Augment.values();
            opened = RoomPrompts.augmentation(hero, stone, target, spdBridge$otherChoices(choices.length, original.ordinal()),
                    () -> weapon.augment == original, choice -> {
                        if (choice == null) stone.directActivate();
                        else stone.apply(weapon, choices[choice]);
                    });
        } else if (target instanceof Armor) {
            Armor armor = (Armor) target;
            Armor.Augment original = armor.augment;
            Armor.Augment[] choices = Armor.Augment.values();
            opened = RoomPrompts.augmentation(hero, stone, target, spdBridge$otherChoices(choices.length, original.ordinal()),
                    () -> armor.augment == original, choice -> {
                        if (choice == null) stone.directActivate();
                        else stone.apply(armor, choices[choice]);
                    });
        } else {
            opened = false;
        }
        if (!opened) ItemRoomConfirmations.unavailable();
    }

    private static int spdBridge$otherChoices(int count, int current) {
        return ((1 << count) - 1) & ~(1 << current);
    }
}

@Mixin(value = StoneOfAugmentation.WndAugment.class, remap = false)
abstract class NativeAugmentationBackMixin {
    @Redirect(method = "onBackPressed", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;pos:I"))
    private int spdBridge$backCell(Hero user) {
        return NativePlay.active() ? Dungeon.hero.pos : user.pos;
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfAugmentation$WndAugment$3", remap = false)
abstract class NativeAugmentationCancelMixin {
    @Redirect(method = "onClick", at = @At(value = "FIELD", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;pos:I"))
    private int spdBridge$cancelCell(Hero user) {
        return NativePlay.active() ? Dungeon.hero.pos : user.pos;
    }
}
