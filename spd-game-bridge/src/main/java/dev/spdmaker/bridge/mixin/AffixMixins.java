package dev.spdmaker.bridge.mixin;

import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.item.AffixSpec.Rarity;
import dev.spdmaker.bridge.GameAffixes;
import dev.spdmaker.bridge.ModJournal;
import dev.spdmaker.bridge.RegisteredEnchantment;
import dev.spdmaker.bridge.RegisteredGlyph;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Weapon.Enchantment.class, remap = false)
abstract class RandomEnchantmentMixin {
    @Inject(method = "randomCommon", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$common(Class<?>[] excluded, CallbackInfoReturnable<Weapon.Enchantment> cir) {
        String id = GameAffixes.roll(ModRuntime.enchantments(), Rarity.COMMON,
                Weapon.Enchantment.common, RegisteredEnchantment.class, excluded);
        if (id != null) cir.setReturnValue(RegisteredEnchantment.create(id));
    }
    @Inject(method = "randomUncommon", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$uncommon(Class<?>[] excluded, CallbackInfoReturnable<Weapon.Enchantment> cir) {
        String id = GameAffixes.roll(ModRuntime.enchantments(), Rarity.UNCOMMON,
                Weapon.Enchantment.uncommon, RegisteredEnchantment.class, excluded);
        if (id != null) cir.setReturnValue(RegisteredEnchantment.create(id));
    }
    @Inject(method = "randomRare", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$rare(Class<?>[] excluded, CallbackInfoReturnable<Weapon.Enchantment> cir) {
        String id = GameAffixes.roll(ModRuntime.enchantments(), Rarity.RARE,
                Weapon.Enchantment.rare, RegisteredEnchantment.class, excluded);
        if (id != null) cir.setReturnValue(RegisteredEnchantment.create(id));
    }
    @Inject(method = "randomCurse", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$curse(Class<?>[] excluded, CallbackInfoReturnable<Weapon.Enchantment> cir) {
        String id = GameAffixes.roll(ModRuntime.enchantments(), Rarity.CURSE,
                Weapon.Enchantment.curses, RegisteredEnchantment.class, excluded);
        if (id != null) cir.setReturnValue(RegisteredEnchantment.create(id));
    }
}

@Mixin(value = Weapon.class, remap = false)
abstract class WeaponAffixMixin {
    @Inject(method = "enchant(Lcom/shatteredpixel/shatteredpixeldungeon/items/weapon/Weapon$Enchantment;)Lcom/shatteredpixel/shatteredpixeldungeon/items/weapon/Weapon;", at = @At("RETURN"))
    private void spdBridge$discover(Weapon.Enchantment affix, CallbackInfoReturnable<Weapon> cir) {
        if (affix instanceof RegisteredEnchantment) ModJournal.observeEquipped((Weapon) (Object) this);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Redirect(method = "enchant()Lcom/shatteredpixel/shatteredpixeldungeon/items/weapon/Weapon;",
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/items/weapon/Weapon$Enchantment;random([Ljava/lang/Class;)Lcom/shatteredpixel/shatteredpixeldungeon/items/weapon/Weapon$Enchantment;"))
    private Weapon.Enchantment spdBridge$reroll(Class[] ignored) {
        return GameAffixes.reroll(((Weapon) (Object) this).enchantment, () -> Weapon.Enchantment.random(ignored));
    }
}

@Mixin(value = Armor.Glyph.class, remap = false)
abstract class RandomGlyphMixin {
    @Inject(method = "randomCommon", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$common(Class<?>[] excluded, CallbackInfoReturnable<Armor.Glyph> cir) {
        String id = GameAffixes.roll(ModRuntime.glyphs(), Rarity.COMMON,
                Armor.Glyph.common, RegisteredGlyph.class, excluded);
        if (id != null) cir.setReturnValue(RegisteredGlyph.create(id));
    }
    @Inject(method = "randomUncommon", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$uncommon(Class<?>[] excluded, CallbackInfoReturnable<Armor.Glyph> cir) {
        String id = GameAffixes.roll(ModRuntime.glyphs(), Rarity.UNCOMMON,
                Armor.Glyph.uncommon, RegisteredGlyph.class, excluded);
        if (id != null) cir.setReturnValue(RegisteredGlyph.create(id));
    }
    @Inject(method = "randomRare", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$rare(Class<?>[] excluded, CallbackInfoReturnable<Armor.Glyph> cir) {
        String id = GameAffixes.roll(ModRuntime.glyphs(), Rarity.RARE,
                Armor.Glyph.rare, RegisteredGlyph.class, excluded);
        if (id != null) cir.setReturnValue(RegisteredGlyph.create(id));
    }
    @Inject(method = "randomCurse", at = @At("HEAD"), cancellable = true)
    private static void spdBridge$curse(Class<?>[] excluded, CallbackInfoReturnable<Armor.Glyph> cir) {
        String id = GameAffixes.roll(ModRuntime.glyphs(), Rarity.CURSE,
                Armor.Glyph.curses, RegisteredGlyph.class, excluded);
        if (id != null) cir.setReturnValue(RegisteredGlyph.create(id));
    }
}

@Mixin(value = Armor.class, remap = false)
abstract class ArmorAffixMixin {
    @Inject(method = "inscribe(Lcom/shatteredpixel/shatteredpixeldungeon/items/armor/Armor$Glyph;)Lcom/shatteredpixel/shatteredpixeldungeon/items/armor/Armor;", at = @At("RETURN"))
    private void spdBridge$discover(Armor.Glyph affix, CallbackInfoReturnable<Armor> cir) {
        if (affix instanceof RegisteredGlyph) ModJournal.observeEquipped((Armor) (Object) this);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Redirect(method = "inscribe()Lcom/shatteredpixel/shatteredpixeldungeon/items/armor/Armor;",
            at = @At(value = "INVOKE", target = "Lcom/shatteredpixel/shatteredpixeldungeon/items/armor/Armor$Glyph;random([Ljava/lang/Class;)Lcom/shatteredpixel/shatteredpixeldungeon/items/armor/Armor$Glyph;"))
    private Armor.Glyph spdBridge$reroll(Class[] ignored) {
        return GameAffixes.reroll(((Armor) (Object) this).glyph, () -> Armor.Glyph.random(ignored));
    }
}
