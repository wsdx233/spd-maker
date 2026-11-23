package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Badges;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Shopkeeper;
import com.shatteredpixel.shatteredpixeldungeon.effects.Speck;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.KingsCrown;
import com.shatteredpixel.shatteredpixeldungeon.items.TengusMask;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.ClassArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.InventoryScroll;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfUpgrade;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.watabou.noosa.audio.Sample;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.ClassRoomPrompts;
import dev.spdmaker.bridge.RoomPrompts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ScrollOfUpgrade.class, remap = false)
abstract class AuthorityUpgradePromptMixin extends InventoryScroll {
    @Inject(method = "onItemSelected", at = @At("HEAD"), cancellable = true)
    private void spdBridge$openUpgradeConfirm(Item target, CallbackInfo ci) {
        if (RoomPrompts.upgrade((ScrollOfUpgrade) (Object) this, target, identifiedByUse)) ci.cancel();
    }
}

@Mixin(value = InventoryScroll.class, remap = false)
abstract class AuthorityInventoryScrollPromptMixin extends Scroll {
    @Shadow protected static boolean identifiedByUse;
    @Shadow protected WndBag.ItemSelector itemSelector;

    @Inject(method = "confirmCancelation", at = @At("HEAD"), cancellable = true)
    private void spdBridge$warnBeforeDiscardingUnknownScroll(CallbackInfo ci) {
        if (RoomPrompts.discardInventoryScroll((InventoryScroll) (Object) this, () -> {
            curUser.spendAndNext(TIME_TO_READ);
            identifiedByUse = false;
        }, () -> GameScene.selectItem(itemSelector))) ci.cancel();
    }
}

@Mixin(targets = "com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfMastery$1", remap = false)
abstract class AuthorityMasteryPotionPromptMixin extends WndBag.ItemSelector {
    @Inject(method = "onSelect", at = @At(value = "NEW", target =
            "com/shatteredpixel/shatteredpixeldungeon/items/potions/exotic/PotionOfMastery$1$1"),
            cancellable = true, require = 1, allow = 1)
    private void spdBridge$warnBeforeDiscardingUnknownPotion(Item selected, CallbackInfo ci) {
        if (!Authority.active()) return;
        if (RoomPrompts.discardMasteryPotion(this)) ci.cancel();
        else Authority.requirePresentation("This mastery potion choice is no longer available");
    }
}

@Mixin(value = Shopkeeper.class, remap = false)
abstract class AuthorityShopPromptMixin {
    @Inject(method = "interact", at = @At("HEAD"), cancellable = true)
    private void spdBridge$openShop(Char customer, CallbackInfoReturnable<Boolean> cir) {
        if (customer instanceof Hero && RoomPrompts.shop((Shopkeeper) (Object) this, (Hero) customer)) {
            cir.setReturnValue(true);
        }
    }
}

@Mixin(value = WndBag.class, remap = false)
abstract class NativePromptBagMixin implements RoomPrompts.BagAccess {
    @Shadow private WndBag.ItemSelector selector;

    @Override public WndBag.ItemSelector roomSelector() { return selector; }
}

@Mixin(value = TengusMask.class, remap = false)
abstract class AuthoritySubclassPromptMixin {
    @Inject(method = "execute", at = @At(value = "NEW", target = "com/shatteredpixel/shatteredpixeldungeon/windows/WndChooseSubclass"), cancellable = true)
    private void spdBridge$chooseSubclass(Hero hero, String action, CallbackInfo ci) {
        if (Authority.active() && ClassRoomPrompts.subclass((TengusMask) (Object) this, hero)) ci.cancel();
    }
}

@Mixin(value = KingsCrown.class, remap = false)
abstract class AuthorityCrownPromptMixin {
    @Inject(method = "execute", at = @At(value = "NEW", target = "com/shatteredpixel/shatteredpixeldungeon/windows/WndChooseAbility"), cancellable = true)
    private void spdBridge$chooseCrownAbility(Hero hero, String action, CallbackInfo ci) {
        if (Authority.active() && ClassRoomPrompts.ability((KingsCrown) (Object) this, hero.belongings.armor(), hero)) ci.cancel();
    }
}

@Mixin(value = ClassArmor.class, remap = false)
abstract class AuthorityClassArmorPromptMixin extends Armor {
    protected AuthorityClassArmorPromptMixin(int tier) { super(tier); }
    @Inject(method = "execute", at = @At(value = "NEW", target = "com/shatteredpixel/shatteredpixeldungeon/windows/WndChooseAbility"), cancellable = true)
    private void spdBridge$chooseArmorAbility(Hero hero, String action, CallbackInfo ci) {
        if (Authority.active() && ClassRoomPrompts.ability(null, (ClassArmor) (Object) this, hero)) ci.cancel();
    }

    @Inject(method = "execute", at = @At(value = "NEW", target = "com/shatteredpixel/shatteredpixeldungeon/items/armor/ClassArmor$1"),
            cancellable = true)
    private void spdBridge$chooseArmorTransfer(Hero hero, String action, CallbackInfo ci) {
        if (!Authority.active()) return;
        ClassRoomPrompts.transfer((ClassArmor) (Object) this, hero, donor -> spdBridge$transferArmor(hero, donor));
        ci.cancel();
    }

    /** v4.0.2 ClassArmor's item-selector callback, without touching the foreground HeroSprite. */
    @Unique
    private void spdBridge$transferArmor(Hero hero, Armor armor) {
        armor.detach(hero.belongings.backpack);
        if (hero.belongings.armor == armor) hero.belongings.armor = null;
        level(armor.trueLevel());
        tier = armor.tier;
        augment = armor.augment;
        cursed = armor.cursed;
        curseInfusionBonus = armor.curseInfusionBonus;
        masteryPotionBonus = armor.masteryPotionBonus;
        if (armor.checkSeal() != null) {
            inscribe(armor.glyph);
            seal = armor.checkSeal();
        } else if (checkSeal() != null) {
            if (seal.level() > 0) {
                level(trueLevel() + 1);
                Badges.validateItemLevelAquired(this);
            }
            if (armor.glyph != null || !seal.canTransferGlyph()) {
                inscribe(armor.glyph);
                seal.setGlyph(null);
            }
        } else {
            inscribe(armor.glyph);
        }
        if (armor.levelKnown && armor.cursedKnown) identify();
        else {
            levelKnown = armor.levelKnown;
            cursedKnown = true;
        }
        GLog.p(Messages.get(ClassArmor.class, "transfer_complete"));
        hero.sprite.operate(hero.pos);
        hero.sprite.emitter().burst(Speck.factory(Speck.CROWN), 12);
        Sample.INSTANCE.play(Assets.Sounds.EVOKE);
        hero.spend(Actor.TICK);
        hero.busy();
    }
}
