package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.item.AffixSpec;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Keeps vanilla rarity selection and adds weighted entries within each selected rarity. */
public final class GameAffixes {
    private static final ThreadLocal<String> EXCLUDED_ID = new ThreadLocal<>();

    private GameAffixes() { }

    public static <T> T reroll(Object existing, Supplier<T> roll) {
        String excluded = ContentBundles.id(existing);
        if (excluded == null) return roll.get();
        String previous = EXCLUDED_ID.get();
        EXCLUDED_ID.set(excluded);
        try { return roll.get(); }
        finally {
            if (previous == null) EXCLUDED_ID.remove();
            else EXCLUDED_ID.set(previous);
        }
    }

    public static String roll(Map<String, ? extends AffixSpec> specs, AffixSpec.Rarity rarity,
                              Class<?>[] nativeTypes, Class<?> proxy, Class<?>[] excluded) {
        if (specs.isEmpty() || !GamePools.moddedRolls()) return null;
        List<Class<?>> exclusions = Arrays.asList(excluded);
        String excludedId = EXCLUDED_ID.get();
        if (excludedId == null && exclusions.contains(proxy)) return null;
        long weight = 0;
        for (Map.Entry<String, ? extends AffixSpec> entry : specs.entrySet()) {
            if (entry.getValue().rarity == rarity && !entry.getKey().equals(excludedId)) weight += entry.getValue().weight;
        }
        if (weight == 0) return null;
        int baseline = 0;
        for (Class<?> type : nativeTypes) if (!exclusions.contains(type)) baseline++;
        double roll = Random.Float() * (baseline + (double) weight) - baseline;
        if (roll < 0) return null;
        for (Map.Entry<String, ? extends AffixSpec> entry : specs.entrySet()) {
            if (entry.getValue().rarity != rarity || entry.getKey().equals(excludedId)) continue;
            roll -= entry.getValue().weight;
            if (roll < 0) return entry.getKey();
        }
        return null;
    }

    static final class Binding {
        private static final String CURSE = "spd_bridge.affix_curse", GLOW = "spd_bridge.affix_glow";
        private final ContentScriptState state = new ContentScriptState();
        String id;
        boolean mirror;
        private boolean savedCurse;
        private int savedColor = -1;
        private String remoteName, remoteDescription;
        private Bundle original;

        void restore(Bundle bundle) {
            String candidate = ContentBundles.readId(bundle);
            id = Names.isQualifiedId(candidate) && !candidate.startsWith("vanilla:") ? candidate : null;
            savedCurse = bundle.getBoolean(CURSE);
            savedColor = bundle.contains(GLOW) ? bundle.getInt(GLOW) : -1;
            mirror = MirrorBundles.active() != null;
            if (mirror) {
                remoteName = bundle.getString(ContentBundles.ROOM_NAME);
                remoteDescription = bundle.getString(ContentBundles.ROOM_DESCRIPTION);
            } else {
                original = bundle;
                state.restore(bundle);
            }
        }

        void store(Bundle bundle, String kind, AffixSpec spec) {
            if (id == null) return;
            bundle.put(CURSE, curse(spec));
            bundle.put(GLOW, spec == null ? savedColor : spec.glowColor);
            state.store(bundle);
            ContentBundles.store(bundle, kind, id, original);
            if (MirrorBundles.capturing()) ContentBundles.roomPresentation(bundle, name(spec), description(spec));
        }

        boolean curse(AffixSpec spec) { return spec == null ? savedCurse : spec.rarity == AffixSpec.Rarity.CURSE; }

        String name(AffixSpec spec) {
            if (mirror && remoteName != null && !remoteName.isEmpty()) return remoteName;
            if (spec != null && spec.name != null) return spec.name;
            return id == null ? "Unknown affix" : id;
        }

        String description(AffixSpec spec) {
            if (mirror && remoteDescription != null) return remoteDescription;
            if (spec == null) return "This affix is unavailable.";
            return spec.description == null ? "" : spec.description;
        }

        ItemSprite.Glowing glowing(AffixSpec spec) {
            int color = spec == null ? savedColor : spec.glowColor;
            return color < 0 || color > 0xffffff ? null : new ItemSprite.Glowing(color);
        }

        int proc(AffixSpec spec, Item equipment, Char attacker, Char defender, Char owner, int damage) {
            if (spec == null || spec.onProc == null || mirror || Dungeon.level == null || !GamePools.authoritative()) return damage;
            float chance = spec.procBase + spec.procPerLevel * equipment.buffedLvl();
            if (chance <= 0 || chance < 1 && Random.Float() >= chance) return damage;
            try {
                return Math.max(0, spec.onProc.apply(GameWorld.context(id.substring(0, id.indexOf(':')), owner, state),
                        GameWorld.actor(attacker), GameWorld.actor(defender), GameWorld.item(equipment), damage));
            } catch (RuntimeException ex) {
                ShatteredPixelDungeon.reportException(ex);
                return damage;
            }
        }
    }
}
