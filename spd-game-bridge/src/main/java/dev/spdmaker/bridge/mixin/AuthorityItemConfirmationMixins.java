package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Invisibility;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.EquipableItem;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.KindOfWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.KindofMisc;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.ChaliceOfBlood;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.TimekeepersHourglass;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.MagicalInfusion;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.watabou.noosa.audio.Sample;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.ItemRoomConfirmations;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

import java.util.ArrayList;
import java.util.List;

@Mixin(value = KindofMisc.class, remap = false)
abstract class AuthorityMiscSwapPromptMixin extends EquipableItem {
    @Inject(method = "doEquip", at = @At(value = "NEW", target = "com/shatteredpixel/shatteredpixeldungeon/items/KindofMisc$1"),
            cancellable = true, locals = LocalCapture.CAPTURE_FAILHARD)
    private void spdBridge$chooseSwap(Hero hero, CallbackInfoReturnable<Boolean> cir,
                                      boolean equipFull, KindofMisc[] equipped, boolean[] enabled) {
        if (!Authority.active()) return;
        KindofMisc incoming = (KindofMisc) (Object) this;
        List<String> labels = new ArrayList<>(3);
        List<Integer> slots = new ArrayList<>(3);
        for (int i = 0; i < equipped.length; i++) {
            if (enabled[i]) {
                slots.add(i);
                labels.add(Messages.titleCase(equipped[i].title()));
            }
        }
        ItemRoomConfirmations.options(hero, incoming, Messages.get(KindofMisc.class, "unequip_title"),
                Messages.get(KindofMisc.class, "unequip_message"), labels.toArray(new String[0]), choice -> {
                    if (choice == null) return;
                    if (!ItemRoomConfirmations.owned(hero, incoming) || incoming.isEquipped(hero)
                            || hero.belongings.artifact != equipped[0] || hero.belongings.misc != equipped[1]
                            || hero.belongings.ring != equipped[2]) {
                        ItemRoomConfirmations.unavailable();
                        return;
                    }
                    spdBridge$swap(hero, incoming, equipped, slots.get(choice));
                });
        cir.setReturnValue(false);
    }

    private void spdBridge$swap(Hero hero, KindofMisc incoming, KindofMisc[] equipped, int index) {
        int slot = Dungeon.quickslot.getSlot(incoming);
        slotOfUnequipped = -1;
        // Make room for the outgoing item without triggering detach or changing stack state.
        boolean removed = hero.belongings.backpack.items.remove(incoming);
        boolean swapped;
        try {
            swapped = equipped[index].doUnequip(hero, true, false);
        } finally {
            if (removed) hero.belongings.backpack.items.add(incoming);
        }
        if (swapped) {
            if (index == 0 && incoming instanceof Ring) {
                hero.belongings.artifact = (Artifact) hero.belongings.misc;
                hero.belongings.misc = null;
            } else if (index == 2 && incoming instanceof Artifact) {
                hero.belongings.ring = (Ring) hero.belongings.misc;
                hero.belongings.misc = null;
            }
            incoming.doEquip(hero);
        }
        if (slot != -1) Dungeon.quickslot.setSlot(slot, incoming);
        else if (slotOfUnequipped != -1 && incoming.defaultAction() != null) {
            Dungeon.quickslot.setSlot(slotOfUnequipped, incoming);
        }
        updateQuickslot();
    }
}

@Mixin(value = KindOfWeapon.class, remap = false)
abstract class AuthorityChampionEquipPromptMixin extends EquipableItem {
    @Inject(method = "execute", at = @At(value = "NEW", target = "com/shatteredpixel/shatteredpixeldungeon/items/KindOfWeapon$1"),
            cancellable = true, locals = LocalCapture.CAPTURE_FAILHARD)
    private void spdBridge$chooseWeaponSlot(Hero hero, String action, CallbackInfo ci, String primaryName, String secondaryName) {
        if (!Authority.active()) return;
        KindOfWeapon weapon = (KindOfWeapon) (Object) this;
        KindOfWeapon primary = hero.belongings.weapon;
        KindOfWeapon secondary = hero.belongings.secondWep;
        ItemRoomConfirmations.options(hero, weapon, Messages.titleCase(weapon.name()),
                Messages.get(KindOfWeapon.class, "which_equip_msg"), new String[]{
                        Messages.get(KindOfWeapon.class, "which_equip_primary", primaryName),
                        Messages.get(KindOfWeapon.class, "which_equip_secondary", secondaryName)}, choice -> {
                    if (choice == null) return;
                    if (!ItemRoomConfirmations.owned(hero, weapon) || weapon.isEquipped(hero)
                            || hero.subClass != HeroSubClass.CHAMPION || hero.belongings.weapon != primary
                            || hero.belongings.secondWep != secondary) {
                        ItemRoomConfirmations.unavailable();
                        return;
                    }
                    int slot = Dungeon.quickslot.getSlot(weapon);
                    slotOfUnequipped = -1;
                    if (choice == 0) weapon.doEquip(hero);
                    else weapon.equipSecondary(hero);
                    if (slot != -1) {
                        Dungeon.quickslot.setSlot(slot, weapon);
                        updateQuickslot();
                    } else if (slotOfUnequipped != -1 && weapon.defaultAction() != null) {
                        Dungeon.quickslot.setSlot(slotOfUnequipped, weapon);
                        updateQuickslot();
                    }
                });
        ci.cancel();
    }
}

@Mixin(value = Potion.class, remap = false)
abstract class AuthorityPotionPromptMixin extends Item {
    @Shadow protected abstract void drink(Hero hero);

    @Inject(method = "execute", at = @At(value = "NEW", target = "com/shatteredpixel/shatteredpixeldungeon/windows/WndUseItem"),
            cancellable = true)
    private void spdBridge$chooseUse(Hero hero, String action, CallbackInfo ci) {
        if (!Authority.active()) return;
        Potion potion = (Potion) (Object) this;
        ItemRoomConfirmations.options(hero, potion, Messages.titleCase(potion.title()), "", new String[]{
                potion.actionName(Potion.AC_DRINK, hero), potion.actionName(AC_THROW, hero)}, choice -> {
                    if (choice == null) return;
                    if (!ItemRoomConfirmations.owned(hero, potion) || !hero.belongings.backpack.contains(potion)) {
                        ItemRoomConfirmations.unavailable();
                        return;
                    }
                    potion.execute(hero, choice == 0 ? Potion.AC_DRINK : AC_THROW);
                }, choice -> choice == 1);
        ci.cancel();
    }

    @Inject(method = "execute", at = @At(value = "NEW", target = "com/shatteredpixel/shatteredpixeldungeon/items/potions/Potion$2"),
            cancellable = true)
    private void spdBridge$warnBeforeDrinking(Hero hero, String action, CallbackInfo ci) {
        if (!Authority.active()) return;
        spdBridge$warn(hero, "harmful", "sure_drink", () -> drink(hero), false);
        ci.cancel();
    }

    @Inject(method = "doThrow", at = @At(value = "NEW", target = "com/shatteredpixel/shatteredpixeldungeon/items/potions/Potion$3"),
            cancellable = true)
    private void spdBridge$warnBeforeThrowing(Hero hero, CallbackInfo ci) {
        if (!Authority.active()) return;
        spdBridge$warn(hero, "beneficial", "sure_throw", () -> super.doThrow(hero), true);
        ci.cancel();
    }

    private void spdBridge$warn(Hero hero, String title, String body, Runnable confirm, boolean confirmInstant) {
        ItemRoomConfirmations.options(hero, this, Messages.get(Potion.class, title), Messages.get(Potion.class, body),
                new String[]{Messages.get(Potion.class, "yes"), Messages.get(Potion.class, "no")}, choice -> {
                    if (choice == null || choice != 0) return;
                    if (ItemRoomConfirmations.owned(hero, this) && hero.belongings.backpack.contains(this)) confirm.run();
                    else ItemRoomConfirmations.unavailable();
                }, choice -> choice == 1 || (confirmInstant && choice == 0));
    }
}

@Mixin(value = MissileWeapon.class, remap = false)
abstract class AuthorityMissileBreakPromptMixin extends Weapon {
    @Inject(method = "doThrow", at = @At(value = "NEW", target =
            "com/shatteredpixel/shatteredpixeldungeon/items/weapon/missiles/MissileWeapon$1"),
            cancellable = true, require = 1, allow = 1)
    private void spdBridge$confirmLastThrow(Hero hero, CallbackInfo ci) {
        if (!Authority.active()) return;
        MissileWeapon missile = (MissileWeapon) (Object) this;
        float durability = missile.durabilityLeft();
        int upgrade = level();
        ItemRoomConfirmations.options(hero, missile, Messages.titleCase(title()),
                Messages.get(MissileWeapon.class, "break_upgraded_warn_desc"), new String[]{
                        Messages.get(MissileWeapon.class, "break_upgraded_warn_yes"),
                        Messages.get(MissileWeapon.class, "break_upgraded_warn_no")}, choice -> {
                    if (choice == null || choice != 0) return;
                    if (!ItemRoomConfirmations.owned(hero, missile) || missile.quantity() != 1
                            || missile.durabilityLeft() != durability || level() != upgrade) {
                        ItemRoomConfirmations.unavailable();
                        return;
                    }
                    // Match the stock confirmation: bypass the warning, not the native throw selector.
                    super.doThrow(hero);
                }, choice -> choice == 0 || choice == 1);
        ci.cancel();
    }
}

@Mixin(value = TimekeepersHourglass.class, remap = false)
abstract class AuthorityHourglassPromptMixin extends Artifact {
    @Inject(method = "execute", at = @At(value = "NEW", target = "com/shatteredpixel/shatteredpixeldungeon/items/artifacts/TimekeepersHourglass$1"),
            cancellable = true)
    private void spdBridge$chooseHourglassMode(Hero hero, String action, CallbackInfo ci) {
        if (!Authority.active()) return;
        TimekeepersHourglass hourglass = (TimekeepersHourglass) (Object) this;
        ItemRoomConfirmations.options(hero, hourglass, Messages.titleCase(name()), Messages.get(this, "prompt"),
                new String[]{Messages.get(this, "stasis"), Messages.get(this, "freeze")}, choice -> {
                    if (choice == null) return;
                    if (!ItemRoomConfirmations.owned(hero, hourglass) || !isEquipped(hero)
                            || cursed || activeBuff != null || charge <= 0 || hero.buff(MagicImmune.class) != null) {
                        ItemRoomConfirmations.unavailable();
                        return;
                    }
                    if (choice == 0) {
                        GLog.i(Messages.get(TimekeepersHourglass.class, "onstasis"));
                        Sample.INSTANCE.play(Assets.Sounds.TELEPORT);
                        activeBuff = hourglass.new timeStasis();
                        Talent.onArtifactUsed(hero);
                        activeBuff.attachTo(hero);
                    } else {
                        for (Mob mob : Dungeon.level.mobs.toArray(new Mob[0])) {
                            if (hero.fieldOfView[mob.pos]) artifactProc(mob, visiblyUpgraded(), 1);
                        }
                        GLog.i(Messages.get(TimekeepersHourglass.class, "onfreeze"));
                        Sample.INSTANCE.play(Assets.Sounds.TELEPORT);
                        Invisibility.dispel(hero);
                        TimekeepersHourglass.timeFreeze freeze = hourglass.new timeFreeze();
                        activeBuff = freeze;
                        Talent.onArtifactUsed(hero);
                        freeze.attachTo(hero);
                        charge--;
                        freeze.processTime(0f);
                    }
                });
        ci.cancel();
    }
}

@Mixin(value = ChaliceOfBlood.class, remap = false)
abstract class AuthorityChalicePromptMixin extends Artifact {
    @Shadow private void prick(Hero hero) { throw new AssertionError(); }

    @Inject(method = "execute", at = @At(value = "NEW", target = "com/shatteredpixel/shatteredpixeldungeon/items/artifacts/ChaliceOfBlood$1"),
            cancellable = true, locals = LocalCapture.CAPTURE_FAILHARD)
    private void spdBridge$confirmPrick(Hero hero, String action, CallbackInfo ci,
                                        int minDmg, int maxDmg, int totalHeroHP, float deathChance) {
        if (!Authority.active()) return;
        int warnedLevel = level();
        ItemRoomConfirmations.options(hero, this, Messages.titleCase(name()),
                Messages.get(this, "prick_warn", minDmg, maxDmg, Messages.decimalFormat("#.##", 100 * deathChance)),
                new String[]{Messages.get(this, "yes"), Messages.get(this, "no")}, choice -> {
                    if (choice == null || choice != 0) return;
                    if (ItemRoomConfirmations.owned(hero, this) && actions(hero).contains(ChaliceOfBlood.AC_PRICK)
                            && level() == warnedLevel && hero.HP + hero.shielding() == totalHeroHP) prick(hero);
                    else ItemRoomConfirmations.unavailable();
                });
        ci.cancel();
    }
}

@Mixin(value = MagicalInfusion.class, remap = false)
abstract class AuthorityMagicalInfusionPromptMixin {
    @Inject(method = "onItemSelected", at = @At("HEAD"), cancellable = true)
    private void spdBridge$confirmInfusion(Item target, CallbackInfo ci) {
        if (!Authority.active()) return;
        ItemRoomConfirmations.infusion(Dungeon.hero, (MagicalInfusion) (Object) this, target);
        ci.cancel();
    }
}
