package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.item.GlyphSpec;

/** Fixed, ID-backed native affix. Missing definitions never invoke gameplay callbacks. */
public final class RegisteredGlyph extends Armor.Glyph implements ContentBundles.Content {
    private final GameAffixes.Binding binding = new GameAffixes.Binding();

    public RegisteredGlyph() { }

    public static RegisteredGlyph create(String id) {
        if (id == null || ModRuntime.glyphs().get(id) == null) return null;
        RegisteredGlyph value = new RegisteredGlyph();
        value.binding.id = id;
        return value;
    }

    private GlyphSpec spec() {
        return binding.id == null || binding.mirror ? null : ModRuntime.glyphs().get(binding.id);
    }

    @Override public String contentId() { return binding.id; }
    @Override public String name() { return binding.name(spec()); }
    @Override public String name(String itemName) { return name() + " " + itemName; }
    @Override public String desc() { return binding.description(spec()); }
    @Override public boolean curse() { return binding.curse(spec()); }
    @Override public ItemSprite.Glowing glowing() { return binding.glowing(spec()); }

    @Override public int proc(Armor item, Char attacker, Char defender, int damage) {
        return binding.proc(spec(), item, attacker, defender, defender, damage);
    }

    @Override public void restoreFromBundle(Bundle bundle) { binding.restore(bundle); }
    @Override public void storeInBundle(Bundle bundle) { binding.store(bundle, "glyph", spec()); }
}
