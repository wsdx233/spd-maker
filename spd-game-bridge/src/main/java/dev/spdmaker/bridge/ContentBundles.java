package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.watabou.utils.Bundle;
import com.watabou.utils.Reflection;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.item.ItemSpec;
import dev.spdmaker.lua.LuaProxyRuntime;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/** Type-safe factory routing. Missing registered types still satisfy vanilla's Item/Mob/Buff casts. */
public final class ContentBundles {
    public static final String ID = "spd_bridge.content_id";
    public static final String KIND = "spd_bridge.kind";
    public static final String ROOM_NAME = "spd_bridge.room_name";
    public static final String ROOM_DESCRIPTION = "spd_bridge.room_description";
    public static final String ROOM_TIER = "spd_bridge.room_tier";
    public static final int MAX_ROOM_NAME = 128, MAX_ROOM_DESCRIPTION = 1024;
    private static final String CLASS_NAME = "__className";
    private static final Map<String, Class<?>> PROXY_TYPES = new LinkedHashMap<>();
    private static final Map<String, Class<?>> PROXY_NAMES = new LinkedHashMap<>();

    static {
        PROXY_TYPES.put("weapon", RegisteredWeapon.class);
        PROXY_TYPES.put("missile", RegisteredMissile.class);
        PROXY_TYPES.put("armor", RegisteredArmor.class);
        PROXY_TYPES.put("potion", RegisteredPotion.class);
        PROXY_TYPES.put("scroll", RegisteredScroll.class);
        PROXY_TYPES.put("artifact", RegisteredArtifact.class);
        PROXY_TYPES.put("wand", RegisteredWand.class);
        PROXY_TYPES.put("ring", RegisteredRing.class);
        PROXY_TYPES.put("food", RegisteredFood.class);
        PROXY_TYPES.put("runestone", RegisteredRunestone.class);
        PROXY_TYPES.put("spell", RegisteredSpell.class);
        PROXY_TYPES.put("trinket", RegisteredTrinket.class);
        PROXY_TYPES.put("item", RegisteredItem.class);
        PROXY_TYPES.put("enchantment", RegisteredEnchantment.class);
        PROXY_TYPES.put("glyph", RegisteredGlyph.class);
        PROXY_TYPES.put("mob", RegisteredMob.class);
        PROXY_TYPES.put("npc", RegisteredNpc.class);
        PROXY_TYPES.put("buff", RegisteredBuff.class);
        PROXY_TYPES.put("floor", RegisteredLevel.class);
        PROXY_TYPES.put("room_standard", RegisteredStandardRoom.class);
        PROXY_TYPES.put("room_special", RegisteredSpecialRoom.class);
        PROXY_TYPES.put("room_secret", RegisteredSecretRoom.class);
        PROXY_TYPES.put("trap", RegisteredTrap.class);
        PROXY_TYPES.put("plant", RegisteredPlant.class);
        PROXY_TYPES.put("seed", RegisteredSeed.class);
        PROXY_TYPES.put("blob", RegisteredBlob.class);
        for (Class<?> type : PROXY_TYPES.values()) PROXY_NAMES.put(type.getName(), type);
    }

    private ContentBundles() { }

    public interface Content {
        String contentId();

        default dev.spdmaker.api.ModState state() { return null; }
    }

    public static String id(Object object) {
        return object instanceof Content ? ((Content) object).contentId() : LuaProxyRuntime.classId(object);
    }

    /** Creates a fresh item by ID; unknown or non-item IDs return null. */
    public static Item newItem(String id) {
        if (!Names.isQualifiedId(id)) return null;
        if (id.startsWith("vanilla:")) return VanillaIds.newItem(id);
        Object proxy = LuaProxyRuntime.newItem(id);
        if (proxy instanceof Item) return (Item) proxy;
        ItemSpec spec = ModRuntime.itemSpec(id);
        if (spec == null) {
            if (ModRuntime.plant(id) != null) return LevelFeatures.newSeed(id);
            return ModRuntime.isRegisteredItem(id) ? new RegisteredWeapon(id) : null;
        }
        switch (spec.kind) {
            case WEAPON: return new RegisteredWeapon(id);
            case MISSILE: return new RegisteredMissile(id);
            case ARMOR: return new RegisteredArmor(id);
            case POTION: return new RegisteredPotion(id);
            case SCROLL: return new RegisteredScroll(id);
            case ARTIFACT: return new RegisteredArtifact(id);
            case WAND: return new RegisteredWand(id);
            case RING: return new RegisteredRing(id);
            case FOOD: return new RegisteredFood(id);
            case RUNESTONE: return new RegisteredRunestone(id);
            case SPELL: return new RegisteredSpell(id);
            case TRINKET: return new RegisteredTrinket(id);
            case ITEM: return new RegisteredItem(id);
            default: throw new AssertionError(spec.kind);
        }
    }

    public static Class<?> resolve(Bundle bundle, String vanillaName) {
        if (bundle.contains(ID) && Names.isQualifiedId(bundle.getString(ID))) {
            Class<?> proxy = proxyType(bundle.getString(KIND));
            if (proxy != null) return proxy;
        }
        return vanillaName.isEmpty() ? null : Reflection.forName(vanillaName);
    }

    /** Fixed local proxy types; no network class name participates in selecting a factory. */
    public static Class<?> proxyType(String kind) {
        return PROXY_TYPES.get(kind);
    }

    /** Resolves only built-in proxies for native class-reference fields in validated snapshots. */
    public static Class<?> proxyReference(String name) { return PROXY_NAMES.get(name); }

    static void roomPresentation(Bundle bundle, String name, String description) {
        bundle.put(ROOM_NAME, limit(name, MAX_ROOM_NAME));
        bundle.put(ROOM_DESCRIPTION, limit(description, MAX_ROOM_DESCRIPTION));
    }

    private static String limit(String text, int limit) {
        if (text.length() <= limit) return text;
        return text.substring(0, Character.isHighSurrogate(text.charAt(limit - 1)) ? limit - 1 : limit);
    }

    public static Object create(Class<?> type) {
        // Proxies bind by content ID during restore, never by an archive class name or transient sprite ID.
        if (type == RegisteredWeapon.class) return new RegisteredWeapon();
        if (type == RegisteredMissile.class) return new RegisteredMissile();
        if (type == RegisteredArmor.class) return new RegisteredArmor();
        if (type == RegisteredPotion.class) return new RegisteredPotion();
        if (type == RegisteredScroll.class) return new RegisteredScroll();
        if (type == RegisteredArtifact.class) return new RegisteredArtifact();
        if (type == RegisteredWand.class) return new RegisteredWand();
        if (type == RegisteredRing.class) return new RegisteredRing();
        if (type == RegisteredFood.class) return new RegisteredFood();
        if (type == RegisteredRunestone.class) return new RegisteredRunestone();
        if (type == RegisteredSpell.class) return new RegisteredSpell();
        if (type == RegisteredTrinket.class) return new RegisteredTrinket();
        if (type == RegisteredItem.class) return new RegisteredItem();
        if (type == RegisteredEnchantment.class) return new RegisteredEnchantment();
        if (type == RegisteredGlyph.class) return new RegisteredGlyph();
        if (type == RegisteredMob.class) return new RegisteredMob();
        if (type == RegisteredNpc.class) return new RegisteredNpc();
        if (type == RegisteredBuff.class) return new RegisteredBuff();
        if (type == RegisteredLevel.class) return new RegisteredLevel();
        if (type == FloorTransition.class) return new FloorTransition();
        if (type == FloorEntryRoom.class) return new FloorEntryRoom();
        if (type == RegisteredStandardRoom.class) return new RegisteredStandardRoom();
        if (type == RegisteredSpecialRoom.class) return new RegisteredSpecialRoom();
        if (type == RegisteredSecretRoom.class) return new RegisteredSecretRoom();
        if (type == RegisteredTrap.class) return new RegisteredTrap();
        if (type == RegisteredPlant.class) return new RegisteredPlant();
        if (type == RegisteredSeed.class) return new RegisteredSeed();
        if (type == RegisteredBlob.class) return new RegisteredBlob();
        return Reflection.newInstance(type);
    }

    static String readId(Bundle bundle) {
        return bundle.contains(ID) ? bundle.getString(ID) : null;
    }

    static void store(Bundle bundle, String kind, String id, Bundle unbound) {
        if (id == null) return;
        bundle.put(KIND, kind);
        bundle.put(ID, id);
        if (unbound == null || MirrorBundles.capturing()) return;
        // Retain unknown keys across uninstall and re-save, without nesting snapshots.
        // Live vanilla fields win: an item/mob may move while its mod is absent.
        JSONObject target = ((BundlePayload) bundle).spdBridge$payload();
        JSONObject original = ((BundlePayload) unbound).spdBridge$payload();
        try {
            for (Iterator<String> keys = original.keys(); keys.hasNext();) {
                String key = keys.next();
                if (!CLASS_NAME.equals(key) && !target.has(key)) target.put(key, original.opt(key));
            }
        } catch (JSONException e) {
            throw new IllegalStateException("Cannot preserve saved content " + id, e);
        }
    }
}
