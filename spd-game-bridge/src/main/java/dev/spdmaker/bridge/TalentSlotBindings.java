package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;

import java.util.LinkedHashMap;
import java.util.Map;

/** Maps the otherwise identity-less enum slots for one hero or one preview. */
public final class TalentSlotBindings {
    private static final String PREFIX = "SPD_MOD_TALENT_";
    private static final class Pool {
        static final Talent[] VALUES = create();
        private static Talent[] create() {
            Talent[] values = new Talent[64];
            for (int i = 0; i < values.length; i++) values[i] = Talent.valueOf(PREFIX + i);
            return values;
        }
    }

    private final Map<Talent, String> ids = new LinkedHashMap<>();
    private final Map<String, Talent> slots = new LinkedHashMap<>();
    final Map<String, Integer> unboundRanks = new LinkedHashMap<>();
    final Map<String, String> inactiveReplacements = new LinkedHashMap<>();

    public static boolean isSlot(Talent talent) {
        return talent != null && talent.name().startsWith(PREFIX);
    }

    public String id(Talent slot) { return ids.get(slot); }
    public Talent slot(String id) { return slots.get(id); }

    Talent bind(String id) {
        Talent existing = slots.get(id);
        if (existing != null) return existing;
        for (Talent slot : Pool.VALUES) {
            if (!ids.containsKey(slot)) {
                ids.put(slot, id);
                slots.put(id, slot);
                return slot;
            }
        }
        return null;
    }

    void retain(java.util.Set<Talent> live) {
        ids.entrySet().removeIf(entry -> {
            if (live.contains(entry.getKey())) return false;
            slots.remove(entry.getValue());
            return true;
        });
    }
}
