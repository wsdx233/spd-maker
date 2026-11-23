package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Ghost;
import com.shatteredpixel.shatteredpixeldungeon.items.EquipableItem;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MeleeWeapon;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.VaultLevel;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.DriedRoseOutfitRoom;
import dev.spdmaker.bridge.ItemRoomConfirmations;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RoomPrompts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = DriedRose.class, remap = false)
abstract class AuthorityDriedRoseMixin {
    @Shadow private MeleeWeapon weapon;
    @Shadow private Armor armor;
    @Shadow private int ghostID;

    @Redirect(method = {"actions", "desc"}, at = @At(value = "INVOKE", target =
            "Lcom/shatteredpixel/shatteredpixeldungeon/actors/mobs/npcs/Ghost$Quest;completed()Z"),
            require = 2, allow = 2)
    private boolean spdBridge$questAvailable() {
        return NativePlay.active() ? NativePlay.ghostQuestCompleted() : Ghost.Quest.completed();
    }

    @Inject(method = "defaultAction", at = @At("HEAD"), cancellable = true)
    private void spdBridge$directMirroredGhost(CallbackInfoReturnable<String> cir) {
        if (NativePlay.active() && ghostID != 0) cir.setReturnValue(DriedRose.AC_DIRECT);
    }

    @Inject(method = "execute", at = @At(value = "NEW", target =
            "com/shatteredpixel/shatteredpixeldungeon/items/artifacts/DriedRose$WndGhostHero"),
            cancellable = true, require = 1, allow = 1)
    private void spdBridge$outfit(Hero hero, String action, CallbackInfo ci) {
        if (!Authority.active()) return;
        ci.cancel();
        spdBridge$showOutfit(hero, (DriedRose) (Object) this, Dungeon.level);
    }

    @Unique
    private static boolean spdBridge$canOutfit(Hero hero, DriedRose rose, Level level) {
        return Authority.active() && level != null && Dungeon.level == level && !(level instanceof VaultLevel)
                && ItemRoomConfirmations.owned(hero, rose) && Ghost.Quest.completed() && rose.isIdentified() && !rose.cursed;
    }

    @Unique
    private void spdBridge$showOutfit(Hero hero, DriedRose rose, Level level) {
        if (!spdBridge$canOutfit(hero, rose, level)) {
            ItemRoomConfirmations.unavailable();
            return;
        }
        MeleeWeapon expectedWeapon = weapon;
        Armor expectedArmor = armor;
        if (!RoomPrompts.ghostOutfit(hero, rose, () -> spdBridge$canOutfit(hero, rose, level)
                && weapon == expectedWeapon && armor == expectedArmor, choice -> {
                    if (choice == null || (choice != 0 && choice != 1)) return;
                    boolean weaponSlot = choice == 0;
                    EquipableItem expected = weaponSlot ? expectedWeapon : expectedArmor;
                    if (!spdBridge$canOutfit(hero, rose, level) || spdBridge$outfitItem(weaponSlot) != expected) {
                        ItemRoomConfirmations.unavailable();
                    } else if (expected == null) {
                        spdBridge$chooseOutfitItem(hero, rose, level, weaponSlot);
                    } else {
                        if (!expected.doPickUp(hero)) level.drop(expected, hero.pos);
                        spdBridge$setOutfitItem(weaponSlot, null);
                        spdBridge$showOutfit(hero, rose, level);
                    }
                })) ItemRoomConfirmations.unavailable();
    }

    @Unique
    private void spdBridge$chooseOutfitItem(Hero hero, DriedRose rose, Level level, boolean weaponSlot) {
        if (!DriedRoseOutfitRoom.select(hero, rose, weaponSlot, item -> {
            if (!spdBridge$canOutfit(hero, rose, level) || spdBridge$outfitItem(weaponSlot) != null) {
                ItemRoomConfirmations.unavailable();
                return;
            }
            if (item == null) {
                spdBridge$showOutfit(hero, rose, level);
                return;
            }
            String rejection = DriedRoseOutfitRoom.rejection(rose, item);
            if (rejection != null) {
                GLog.w(rejection);
                return;
            }
            EquipableItem transferred;
            if (item.isEquipped(hero)) {
                if (!item.doUnequip(hero, false, false) || item.isEquipped(hero)) return;
                transferred = item;
            } else {
                if (!hero.belongings.backpack.contains(item)) {
                    ItemRoomConfirmations.unavailable();
                    return;
                }
                transferred = (EquipableItem) item.detach(hero.belongings.backpack);
                if (transferred == null) {
                    ItemRoomConfirmations.unavailable();
                    return;
                }
            }
            spdBridge$setOutfitItem(weaponSlot, transferred);
            spdBridge$showOutfit(hero, rose, level);
        })) ItemRoomConfirmations.unavailable();
    }

    @Unique
    private EquipableItem spdBridge$outfitItem(boolean weaponSlot) {
        return weaponSlot ? weapon : armor;
    }

    @Unique
    private void spdBridge$setOutfitItem(boolean weaponSlot, EquipableItem item) {
        if (weaponSlot) weapon = (MeleeWeapon) item;
        else armor = (Armor) item;
    }
}
