package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.QuickSlot;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.Spell;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.Runestone;
import com.shatteredpixel.shatteredpixeldungeon.items.trinkets.Trinket;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.watabou.utils.Reflection;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.world.ItemHandle;
import dev.spdmaker.api.world.ItemOptions;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

final class GameItem implements ItemHandle {
    // Vanilla Item uses reference equality. A weak key does not retain discarded items.
    private static final Map<Item, Integer> IDS = new WeakHashMap<>();
    private static int nextId;
    private final GameWorld world;
    private final Item item;

    GameItem(GameWorld world, Item item) {
        this.world = world;
        this.item = item;
    }

    static Item unwrap(ItemHandle handle) {
        if (!(handle instanceof GameItem)) throw new IllegalArgumentException("Expected an authoritative item handle");
        return ((GameItem) handle).item();
    }

    private Item item() { world.check(); return item; }

    static Item create(GameWorld world, String id, ItemOptions options) {
        world.check();
        Objects.requireNonNull(options, "options");
        if (options.quickslot >= QuickSlot.SIZE) throw new IllegalArgumentException("Invalid quickslot: " + options.quickslot);
        Item item = ContentBundles.newItem(world.resolve(id));
        if (item != null) StartingInventory.configure(item, options);
        return item;
    }

    @Override public int id() {
        Item item = item();
        synchronized (IDS) { return IDS.computeIfAbsent(item, ignored -> ++nextId); }
    }
    @Override public String contentId() { return GameWorld.id(item()); }
    @Override public Kind kind() {
        Item item = item();
        if (item instanceof MissileWeapon) return Kind.MISSILE;
        if (item instanceof Weapon) return Kind.WEAPON;
        if (item instanceof Armor) return Kind.ARMOR;
        if (item instanceof Potion) return Kind.POTION;
        if (item instanceof Scroll) return Kind.SCROLL;
        if (item instanceof Artifact) return Kind.ARTIFACT;
        if (item instanceof Wand) return Kind.WAND;
        if (item instanceof Ring) return Kind.RING;
        if (item instanceof Food) return Kind.FOOD;
        if (item instanceof Runestone) return Kind.RUNESTONE;
        if (item instanceof Spell) return Kind.SPELL;
        if (item instanceof Trinket) return Kind.TRINKET;
        return Kind.ITEM;
    }
    @Override public String name() { return item().name(); }
    @Override public int quantity() { return item().quantity(); }
    @Override public void setQuantity(int quantity) {
        Item item = item();
        if (quantity < 1) throw new IllegalArgumentException("Quantity must be positive; remove the item instead");
        item.quantity(quantity);
        Item.updateQuickslot();
    }
    @Override public int level() { return item().level(); }
    @Override public int buffedLevel() { return item().buffedLvl(); }
    @Override public void upgrade(int amount) { item().upgrade(GameWorld.nonnegative(amount, "Upgrade")); }
    @Override public void degrade(int amount) { item().degrade(GameWorld.nonnegative(amount, "Degrade")); }
    @Override public boolean isIdentified() { return item().isIdentified(); }
    @Override public void identify() { item().identify(); }
    @Override public boolean isCursed() { return item().cursed; }
    @Override public void setCursed(boolean cursed) { item().cursed = cursed; Item.updateQuickslot(); }
    @Override public boolean isEquipped() {
        Item equipped = item();
        return world.hero != null && equipped.isEquipped(world.hero);
    }
    @Override public String enchantmentId() { return item() instanceof Weapon ? GameWorld.id(((Weapon) item).enchantment) : null; }
    @Override public boolean setEnchantment(String id) {
        if (!(item() instanceof Weapon)) return false;
        Weapon.Enchantment enchantment = null;
        if (id != null) {
            String qualified = world.resolve(id);
            if (qualified.startsWith("vanilla:")) {
                Class<? extends Weapon.Enchantment> type = VanillaIds.type(qualified, Weapon.Enchantment.class);
                if (type != null) enchantment = Reflection.newInstance(type);
            } else enchantment = RegisteredEnchantment.create(qualified);
            if (enchantment == null) return false;
        }
        ((Weapon) item).enchant(enchantment);
        return true;
    }
    @Override public String glyphId() { return item() instanceof Armor ? GameWorld.id(((Armor) item).glyph) : null; }
    @Override public boolean setGlyph(String id) {
        if (!(item() instanceof Armor)) return false;
        Armor.Glyph glyph = null;
        if (id != null) {
            String qualified = world.resolve(id);
            if (qualified.startsWith("vanilla:")) {
                Class<? extends Armor.Glyph> type = VanillaIds.type(qualified, Armor.Glyph.class);
                if (type != null) glyph = Reflection.newInstance(type);
            } else glyph = RegisteredGlyph.create(qualified);
            if (glyph == null) return false;
        }
        ((Armor) item).inscribe(glyph);
        return true;
    }
    @Override public int charge() {
        if (item() instanceof Wand) return ((Wand) item).curCharges;
        return item instanceof Artifact ? ArtifactFields.get(ArtifactFields.CHARGE, item) : 0;
    }
    @Override public int maxCharge() {
        if (item() instanceof Wand) return ((Wand) item).maxCharges;
        return item instanceof Artifact ? ArtifactFields.get(ArtifactFields.CAP, item) : 0;
    }
    @Override public boolean setCharge(int charge) {
        Item item = item();
        GameWorld.nonnegative(charge, "Charge");
        if (item instanceof Wand) ((Wand) item).curCharges = Math.min(charge, ((Wand) item).maxCharges);
        else if (item instanceof Artifact) {
            int cap = maxCharge();
            ArtifactFields.set(ArtifactFields.CHARGE, item, cap > 0 ? Math.min(charge, cap) : charge);
        } else return false;
        Item.updateQuickslot();
        return true;
    }
    @Override public float cooldown() { return item() instanceof Artifact ? ArtifactFields.get(ArtifactFields.COOLDOWN, item) : 0; }
    @Override public boolean setCooldown(float duration) {
        Item item = item();
        GameWorld.nonnegative(duration, "Cooldown");
        if (!(item instanceof Artifact)) return false;
        ArtifactFields.set(ArtifactFields.COOLDOWN, item, (int) Math.ceil(duration));
        Item.updateQuickslot();
        return true;
    }
    @Override public ModState state() { return world.state(item()); }

    /** Artifact has no public setters. Explicit fields retain this data on the native object. */
    private static final class ArtifactFields {
        static final Field CHARGE = field("charge"), CAP = field("chargeCap"), COOLDOWN = field("cooldown");
        static Field field(String name) {
            try {
                Field field = Artifact.class.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException e) { throw new IllegalStateException("Missing Artifact field: " + name, e); }
        }
        static int get(Field field, Item item) {
            try { return field.getInt(item); }
            catch (IllegalAccessException e) { throw new IllegalStateException(e); }
        }
        static void set(Field field, Item item, int value) {
            try { field.setInt(item, value); }
            catch (IllegalAccessException e) { throw new IllegalStateException(e); }
        }
    }
}
