package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.item.EnchantmentSpec;

/** Fixed, ID-backed native affix. Missing definitions never invoke gameplay callbacks. */
public final class RegisteredEnchantment extends Weapon.Enchantment implements ContentBundles.Content {
    private final GameAffixes.Binding binding = new GameAffixes.Binding();

    public RegisteredEnchantment() { }

    public static RegisteredEnchantment create(String id) {
        if (id == null || ModRuntime.enchantments().get(id) == null) return null;
        RegisteredEnchantment value = new RegisteredEnchantment();
        value.binding.id = id;
        return value;
    }

    private EnchantmentSpec spec() {
        return binding.id == null || binding.mirror ? null : ModRuntime.enchantments().get(binding.id);
    }

    @Override public String contentId() { return binding.id; }
    @Override public String name() { return binding.name(spec()); }
    @Override public String name(String itemName) { return name() + " " + itemName; }
    @Override public String desc() { return binding.description(spec()); }
    @Override public boolean curse() { return binding.curse(spec()); }
    @Override public ItemSprite.Glowing glowing() { return binding.glowing(spec()); }

    @Override public int proc(Weapon item, Char attacker, Char defender, int damage) {
        return binding.proc(spec(), item, attacker, defender, attacker, damage);
    }

    @Override public void restoreFromBundle(Bundle bundle) { binding.restore(bundle); }
    @Override public void storeInBundle(Bundle bundle) { binding.store(bundle, "enchantment", spec()); }
}
